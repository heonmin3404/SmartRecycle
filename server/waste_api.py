"""기후에너지환경부 분리배출 정보조회 서비스 (공공데이터포털) 연동.

/getItem?itemNm=품목명  →  [{"itemNm": "소주병", "dschgMthd": "유리병 수거함, 보증금 환급"}, ...]

- 인증키: server/.env 의 DATA_GO_KR_KEY
- 같은 품목은 data/waste_cache.json 에 저장해 다시 호출하지 않음 (트래픽 절약·속도 향상)
- 연결 실패·결과 없음이면 None → 서버는 규정 문서(RAG)만으로 안내
"""
from __future__ import annotations

import json
import os
import threading
from concurrent.futures import ThreadPoolExecutor, wait
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

SOURCE_NAME = "기후에너지환경부 분리배출 정보조회 서비스(공공데이터포털)"

BASE = os.getenv("WASTE_API_BASE", "https://apis.data.go.kr/1482000/WasteRecyclingService")
TIMEOUT = float(os.getenv("WASTE_API_TIMEOUT", "5"))          # 1회 호출 제한 시간(초)
TOTAL_BUDGET = float(os.getenv("WASTE_API_BUDGET", "6"))      # 후보 전체 조회 제한 시간(초)
CACHE_FILE = Path(__file__).parent / "data" / "waste_cache.json"

_lock = threading.Lock()
_cache: dict[str, list[dict]] | None = None


def _key() -> str | None:
    return os.getenv("DATA_GO_KR_KEY")


def enabled() -> bool:
    return bool(_key())


def _load_cache() -> dict:
    global _cache
    if _cache is None:
        try:
            _cache = json.loads(CACHE_FILE.read_text(encoding="utf-8"))
        except Exception:
            _cache = {}
    return _cache


def _save_cache():
    CACHE_FILE.parent.mkdir(parents=True, exist_ok=True)
    CACHE_FILE.write_text(json.dumps(_cache, ensure_ascii=False, indent=1), encoding="utf-8")


def _parse(body: dict) -> list[dict]:
    resp = body.get("response", body)
    code = resp.get("header", {}).get("resultCode")
    if code not in (None, "00", "0"):
        raise RuntimeError(f"API 오류 {code}: {resp.get('header', {}).get('resultMsg')}")
    items = (resp.get("body") or {}).get("items") or {}
    item = items.get("item", []) if isinstance(items, dict) else items
    if isinstance(item, dict):
        item = [item]
    return [{"itemNm": str(i.get("itemNm", "")).strip(), "dschgMthd": str(i.get("dschgMthd", "")).strip()}
            for i in item if i.get("itemNm")]


def search(name: str, rows: int = 50) -> list[dict]:
    """품목명으로 조회. 실패 시 빈 리스트."""
    name = (name or "").strip()
    if not name or not enabled():
        return []
    with _lock:
        cache = _load_cache()
        if name in cache:
            return cache[name]
    params = {"serviceKey": _key(), "pageNo": "1", "numOfRows": str(rows),
              "returnType": "json", "type": "json", "itemNm": name}
    url = f"{BASE}/getItem?{urllib.parse.urlencode(params)}"
    try:
        with urllib.request.urlopen(url, timeout=TIMEOUT) as r:
            items = _parse(json.loads(r.read().decode("utf-8")))
    except Exception as e:  # 네트워크·형식 오류는 캐시하지 않음
        print(f"[waste_api] '{name}' 조회 실패: {e}")
        return []
    with _lock:
        _load_cache()[name] = items
        _save_cache()
    return items


def _norm(x: str) -> str:
    return x.replace(" ", "").lower()


def _score(query: str, found: str) -> int:
    """검색어와 API 품목명의 일치 점수.
    - 완전 일치: 100
    - API 품목명이 검색어 안에 포함 (예: 검색 '깨진 맥주병' → '맥주병'): 일반형으로 보고 허용
    - 검색어가 API 품목명 안에 포함 (예: 검색 '페트병' → '소주페트병'): 다른 품목일 수 있어 제외
    """
    q, f = _norm(query), _norm(found)
    if q == f:
        return 100
    if len(f) >= 2 and f in q:
        return 50 + len(f)  # 더 긴(구체적인) 일치를 우선
    return 0


_pool = ThreadPoolExecutor(max_workers=4)

# 재질별로 공식 배출 방법(dschgMthd)에 나올 수 있는 수거함 키워드
MATERIAL_KEYWORDS = {
    "투명PET": ("페트", "플라스틱"),
    "플라스틱": ("플라스틱", "페트"),
    "스티로폼": ("스티로폼", "발포"),
    "비닐": ("비닐",),
    "유리병": ("유리",),
    "캔·고철": ("캔", "금속", "고철"),
    "종이": ("종이",),
}
ALL_MATERIAL_WORDS = {w for ws in MATERIAL_KEYWORDS.values() for w in ws}

# 보조배터리·건전지 등 (앱의 7분류에는 없지만 안전 때문에 따로 처리하는 품목)
BATTERY = "전지"
BATTERY_METHOD_WORDS = ("전지", "배터리", "가전")
# 전기전자제품 (분리배출.kr: 소형전기전자제품 수거함 / 무상방문수거)
EWASTE = "전자제품"
EWASTE_METHOD_WORDS = ("전기전자", "전자제품", "가전", "무상방문")


def material_ok(material: str | None, method: str) -> bool:
    """판별한 재질과 공식 배출 방법이 서로 맞는지 확인.
    예) 재질 투명PET인데 배출 방법이 '유리병 수거함' → 다른 물건이므로 False
    배출 방법에 재질 키워드가 전혀 없으면(예: '종량제봉투') 판단할 수 없으므로 True."""
    m = method.replace(" ", "")
    if material == BATTERY:
        # 전지·배터리는 전용 수거함 안내만 허용 (플라스틱 수거함·종량제봉투 안내는 화재 위험이 있어 제외)
        return any(w in m for w in BATTERY_METHOD_WORDS)
    if material == EWASTE:
        # 예) '전자제품 완충재(스티로폼): 스티로폼 수거함'처럼 이름만 비슷한 다른 품목은 제외
        return any(w in m for w in EWASTE_METHOD_WORDS) and "스티로폼" not in m
    if material == "일반":
        # 일반(종량제) 물건인데 특정 재활용 수거함으로 안내하는 공식 정보는 다른 물건의 것 (예: 마우스 → 스티로폼 수거함)
        recyclable = ALL_MATERIAL_WORDS | {"스티로폼", "발포", "수거함"}
        return not any(w in m for w in recyclable) or "종량제" in m
    if not material or material not in MATERIAL_KEYWORDS:
        return True
    if any(w in m for w in MATERIAL_KEYWORDS[material]):
        return True
    return not any(w in m for w in ALL_MATERIAL_WORDS)


def lookup(candidates: list[str], material: str | None = None) -> dict | None:
    """후보 품목명을 동시에 조회해 가장 잘 맞는 1건을 반환 (없으면 None).
    후보 순서가 앞일수록 우선 (LLM이 추정한 품목명 > 다른 이름 > 재질명).
    반환: {"query": 검색어, "itemNm": ..., "dschgMthd": ..., "source": SOURCE_NAME}"""
    cands = list(dict.fromkeys(c.strip() for c in candidates if c and c.strip()))
    if not cands or not enabled():
        return None
    futures = {q: _pool.submit(search, q) for q in cands}
    wait(futures.values(), timeout=TOTAL_BUDGET)

    best, best_key = None, (-1, 0)
    for rank, q in enumerate(cands):
        f = futures[q]
        if not f.done():
            continue
        for it in f.result():
            if not it["dschgMthd"]:
                continue  # 배출 방법이 비어 있는 항목은 사용하지 않음
            if not material_ok(material, it["dschgMthd"]):
                continue  # 이름은 맞아도 재질이 다른 품목 (예: 투명PET ↔ '음료수병: 유리병 수거함')
            sc = _score(q, it["itemNm"])
            key = (sc, -rank)  # 점수 우선, 같으면 앞선 후보
            if sc > 0 and key > best_key:
                best, best_key = {"query": q, **it, "source": SOURCE_NAME}, key
    return best
