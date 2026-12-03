"""스마트 분리배출 도우미 서버 (FastAPI).

실행:  uvicorn main:app --host 0.0.0.0 --port 8000 --reload
문서:  http://localhost:8000/docs
"""
from __future__ import annotations

import json
import os
import time
import uuid
from datetime import datetime
from pathlib import Path

from fastapi import FastAPI, File, Form, UploadFile
from pydantic import BaseModel

import llm  # .env 를 먼저 읽음
import waste_api
from rag import COMMON_REGION, RuleIndex, similar_match, specific_keys
from routing import Rule, parse_probs

# 하이브리드 분기 규칙 (CONF_THRESHOLD·ALWAYS_VERIFY·RIVAL_*·LABEL_BOOST, routing.py 참고)
#  - 기준값 0.95: 하이브리드 실험(exp3, 940장)으로 0.85 → 0.95 상향
#  - 항상 재확인: '일반'(처음 보는 물체가 몰림), '투명PET'(유색 페트·투명 컵과 미세한 차이)
#  - 경쟁 재질: 플라스틱·비닐·유리병으로 판독했어도 투명PET 확률이 5% 이상이면 재확인 (exp4 혼동 행렬 기준)
ROUTE = Rule()
# 안내문 작성 방식: auto = 경량 모델만으로 판별한 경우 LLM 없이 규정·공식 정보로 작성(빠름),
#                       LLM 재판단을 거친 경우만 LLM이 작성 / llm = 항상 LLM 작성
GUIDE_MODE = os.getenv("GUIDE_MODE", "auto")
BASE = Path(__file__).parent
UPLOAD_DIR = BASE / "data" / "uploads"
LOG_FILE = BASE / "data" / "requests.jsonl"
FEEDBACK_FILE = BASE / "data" / "feedback.jsonl"
CONFIRM_FILE = BASE / "data" / "confirmed.jsonl"  # 사용자가 '결과가 정확하다'고 확인한 사진 → 학습 데이터
UPLOAD_DIR.mkdir(parents=True, exist_ok=True)

# 재질 라벨 → 공식 API 검색어 (모델만으로 판독한 경우 사용)
# 투명PET는 공식 품목사전에서 '무색페트병(물병)'으로 등록되어 있음
LABEL_QUERY = {"비닐": "비닐", "투명PET": "무색페트병(물병)", "플라스틱": "플라스틱", "캔·고철": "캔", "유리병": "유리병", "종이": "종이",
               "스티로폼": "스티로폼"}

# ── 재질 분류(7~8종) 밖의 특수 품목 (품목명으로 판단해 재질과 관계없이 전용 안내) ──
# 보조배터리·건전지: 플라스틱·종량제로 잘못 버리면 화재 위험
BATTERY_WORDS = ("배터리", "건전지", "충전지", "폐전지", "2차전지", "리튬")
# 전기전자제품: 2026년부터 전 품목 생산자책임재활용(EPR) 대상 → 종량제가 아니라 전용수거함·무상방문수거
EWASTE_WORDS = (
    "가전", "전자제품", "전기전자", "마우스", "키보드", "이어폰", "헤드폰", "헤드셋", "충전기", "어댑터", "리모컨",
    "휴대폰", "핸드폰", "스마트폰", "스마트워치", "노트북", "태블릿", "계산기", "드라이기", "드라이어", "고데기",
    "면도기", "선풍기", "청소기", "밥솥", "토스터", "토스트기", "전기", "가습기", "제습기", "멀티탭", "스피커",
    "공유기", "카메라", "게임기", "레이저포인터", "전자담배", "손난로", "믹서기", "블렌더", "커피머신", "전동칫솔",
    "모니터", "프린터", "스캐너", "컴퓨터", "냉장고", "세탁기", "건조기", "에어컨", "정수기", "식기세척기",
    "전자레인지", "텔레비전", "TV",
)
LARGE_EWASTE_WORDS = ("냉장고", "세탁기", "건조기", "에어컨", "정수기", "식기세척기", "텔레비전", "TV", "모니터",
                      "컴퓨터", "프린터", "복사기", "대형가전")
# 제품이 아니라 제품의 포장·부속품이면 원래 재질로 안내 (예: 휴대폰 케이스 → 플라스틱, 노트북 상자 → 종이)
NOT_PRODUCT_WORDS = ("케이스", "상자", "박스", "포장", "완충재", "봉투", "비닐", "설명서", "뚜껑", "필름")


# 앱에 표시하는 특수 품목 이름 (앱 Screens.kt의 SPECIAL_LABELS와 같게)
SPECIAL_LABEL = {"battery": "전지", "ewaste": "전자제품", "ewaste_large": "전자제품"}
SPECIAL_LABELS = set(SPECIAL_LABEL.values())


# 품목명이 분명히 스티로폼이면 재질을 스티로폼으로 바로잡음 (7분류 앱 모델은 스티로폼을 '플라스틱'으로 판독)
STYROFOAM_WORDS = ("스티로폼", "아이스박스", "발포")


def fix_styrofoam(label: str | None, item: str | None) -> str | None:
    head = (item or "").replace(" ", "")
    if label == "플라스틱" and any(w in head for w in STYROFOAM_WORDS):
        return "스티로폼"
    return label


def special_kind(item: str | None, candidates: list[str]) -> str | None:
    """품목명으로 특수 품목 판단: 'battery' / 'ewaste_large' / 'ewaste' / None"""
    head = (item or "").replace(" ", "")
    if any(w in head for w in NOT_PRODUCT_WORDS):
        return None
    names = [x.replace(" ", "") for x in (item, *candidates) if x]
    has = lambda words: any(w.lower() in n.lower() for n in names for w in words)
    if has(BATTERY_WORDS):
        return "battery"
    if has(EWASTE_WORDS):
        small = has(("소형", "리모컨", "충전기", "어댑터"))  # 예) 'TV 리모컨'은 소형
        return "ewaste_large" if has(LARGE_EWASTE_WORDS) and not small else "ewaste"
    return None


def special_guide(kind: str, item: str | None, candidates: list[str], contam: bool | None) -> dict:
    """특수 품목 전용 안내 (LLM 없이 규정 문서·공식 정보로 작성: 안전·법정 안내가 바뀌지 않도록)"""
    if kind == "battery":
        material, fallback = waste_api.BATTERY, ["보조배터리", "폐건전지", "건전지"]
        docs = [c for c in index.chunks if c.item.partition("(")[0].strip() == waste_api.BATTERY]
    else:
        material = waste_api.EWASTE
        title = "전기전자제품" if kind == "ewaste_large" else "소형전기전자제품"
        fallback = [title]
        docs = [c for c in index.chunks if c.item.partition("(")[0].strip() == waste_api.EWASTE]
        docs.sort(key=lambda c: c.item != f"{waste_api.EWASTE} ({title})")  # 해당 문서(소형/대형)를 먼저
    official = waste_api.lookup([item, *candidates, *fallback], material=material)
    result = llm.rule_guide(SPECIAL_LABEL[kind], contam, docs, official)
    result["official"] = official
    return result


def doc_similar_names(docs, names: list[str], top: int = 2) -> list[str]:
    """규정 문서의 유사검색어·유사품목(공식 품목사전 이름) 중 사진 품목명과 같은 물건을 가리키는 것.
    예) 품목 '사탕 포장지' → 비닐 문서의 '사탕봉지'.  '플라스틱'·'전자제품' 같은 일반 단어는 비교하지 않음."""
    keys = specific_keys(names)
    scored = []
    for d in docs:
        for sim in d.similar:
            s = max((similar_match(k, sim) for k in keys), default=0.0)
            if s > 0:
                scored.append((s, sim))
    out = []
    for _, sim in sorted(scored, reverse=True):
        if sim not in out:
            out.append(sim)
    return out[:top]


def doc_category_names(docs) -> list[str]:
    """규정 문서 제목에서 종류명 추출. 예) '비닐 (일반, 플라스틱)' → ['비닐'],
    '캔·고철 (고철)' → ['고철'], '종이 (종이팩, 우유팩, 멸균팩)' → ['종이팩', '종이']
    (재질 클래스 이름은 마지막 후보로 따로 조회하므로 제외)"""
    names = []
    for d in docs:
        base, _, rest = d.item.partition("(")
        parts = [base.strip()] + [x.strip() for x in rest.rstrip(")").split(",") if x.strip()]
        for x in parts[1:2] + parts[:1]:  # 세부 종류를 먼저
            if x and x not in LABEL_QUERY and x != "일반" and x not in names:
                names.append(x)
    return names


app = FastAPI(title="Smart Recycle API")
index = RuleIndex(str(BASE / "rules"))


def _append(path: Path, row: dict):
    with path.open("a", encoding="utf-8") as f:
        f.write(json.dumps(row, ensure_ascii=False) + "\n")


@app.get("/health")
def health():
    return {"ok": True, "llm_mock": llm.MOCK, "llm_model": llm.MODEL or None, "waste_api": waste_api.enabled(),
            "chunks": len(index.chunks), "routing": ROUTE.describe()}


@app.get("/lookup")
def lookup(name: str):
    """공식 분리배출 API 조회 테스트용: /lookup?name=소주병"""
    return {"query": name, "items": waste_api.search(name)}


@app.get("/regions")
def regions():
    return {"regions": index.regions()}


_AUTO = object()  # make_guide에서 공식 정보를 직접 조회하라는 표시


def make_guide(final_label: str, contam: bool | None, broken: bool, item: str | None,
               candidates: list[str], region: str, llm_guide: bool, official_pre=_AUTO, docs_first=None) -> dict:
    """재질·상태·품목명으로 규정 문서(RAG)와 공식 분리배출 API를 검색해 안내를 만든다.
    사진 판독 경로(/guide)와 사용자 직접 입력 경로(/guide_manual)가 함께 사용."""
    # 1) 규정 문서 검색 (품목명·다른 이름 기준)
    query = (item or "") + (" 오염 음식물 기름" if contam else "") + (" 깨진 파손" if broken else "")
    docs = index.search(final_label, region, query=query, k=4, items=[item, *candidates])
    if docs_first:  # 직접 검색에서 LLM이 고른 가이드라인 항목을 맨 앞에
        docs = list(docs_first) + [d for d in docs if d not in docs_first]
    if broken and final_label == "유리병":
        # 깨진 유리는 유리병 수거함이 아니라 불연성 종량제 → 불연성 문서를 맨 앞에 (LLM 없이 안내할 때도 맞게)
        nf = [c for c in index.chunks if "불연성" in c.item and c.region in (region, COMMON_REGION)]
        docs = nf + [d for d in docs if d not in nf]

    # 2) 공식 품목 정보
    if item:
        # 품목명을 아는 경우: 품목명 → 다른 이름 → 규정 문서의 비슷한 공식 품목명(예: 사탕봉지)
        #   → 규정 문서의 종류명(예: 비닐, 고철) → 재질명 순
        extra = ["깨진 유리"] if broken and final_label == "유리병" else []
        # 종류명은 '해당 재질이 주제인 문서'나 '품목명이 실제로 등장하는 문서'에서만 가져옴
        # (예: 플라스틱인데 2순위 스티로폼 문서의 '발포합성수지'로 공식 정보가 잘못 잡히는 것 방지)
        keys = specific_keys([item, *candidates])  # '플라스틱' 같은 일반 재질 단어는 제외
        # 문서 본문 아무 곳에나 단어가 있다는 이유만으로는 고르지 않음
        # (예: 후보 '소형 전자제품'이 스티로폼 문서의 '전자제품 완충재(스티로폼)'에 걸려 스티로폼 안내가 나오던 문제)
        primary = [d for d in docs[:2]
                   if d.item.partition("(")[0].strip() == final_label
                   or any(k in d.item.replace(" ", "") for k in keys)
                   or any(similar_match(k, sim) for k in keys for sim in d.similar)] or docs[:1]
        doc_similar = doc_similar_names(primary, [item, *candidates])
        doc_names = doc_category_names(primary)
        names = [item, *candidates, *extra, *doc_similar, *doc_names, LABEL_QUERY.get(final_label)]
    else:
        # 경량 모델만으로 판별한 경우: 세부 품목을 모르므로 재질명으로만 조회 (예: 종이 → '종이팩'으로 오안내 방지)
        names = [LABEL_QUERY.get(final_label)]
    # 직접 검색에서 이미 조회한 경우 다시 조회하지 않음 (네트워크 장애 시 대기 시간이 두 배가 되는 것 방지)
    official = waste_api.lookup(names, material=final_label) if official_pre is _AUTO else official_pre
    if official and broken and not any(k in official["itemNm"] for k in ("깨진", "파손", "조각")):
        official = None  # 깨진 물건에 일반 품목 안내(예: 유리병 수거함)를 적용하지 않음

    if llm_guide:
        result = llm.generate_guide(final_label, contam, region, docs, broken=broken, item=item, official=official)
    else:  # LLM 없이 공식 정보·규정 문서로 바로 안내 (응답 시간 단축)
        result = llm.rule_guide(final_label, contam, docs, official)
    result["official"] = official
    return result


@app.post("/guide")
async def guide(
    image: UploadFile = File(...),
    label: str = Form(...),
    confidence: float = Form(...),
    contaminated: str = Form("unknown"),
    region: str = Form(COMMON_REGION),
    force_llm: str = Form("false"),
    probs: str = Form(""),  # 앱이 보낸 재질별 확률 JSON (예전 앱은 보내지 않음 → 기존 규칙만 적용)
):
    t0 = time.perf_counter()
    rid = uuid.uuid4().hex[:12]
    img = await image.read()
    (UPLOAD_DIR / f"{rid}.jpg").write_bytes(img)  # 오답 신고 시 재학습 데이터로 활용

    contam = {"true": True, "false": False}.get(contaminated.lower())
    contam_app = contam  # 앱(오염 판별)이 보낸 값. 안전 확인 경로에서는 LLM 값 대신 이 값을 씀
    forced = force_llm.lower() == "true"  # 사용자가 'AI로 다시 판독'을 누른 경우
    local_label = label
    label, confidence, reason = ROUTE.decide(label, confidence, parse_probs(probs))
    used_llm = forced or reason is not None
    route_reason = "forced" if forced else reason
    final_label = label
    broken = False
    item, candidates = None, []
    llm_conf = None
    llm_error = None
    llm_failed = False  # LLM 재확인을 시도했지만 실패(429 한도 초과·503·시간 초과 등)

    # 2단계: 하이브리드 분기
    if used_llm:
        try:
            r = llm.reclassify(img, label, confidence)
            final_label = r.get("label", label)
            if r.get("contaminated") is not None:
                contam = bool(r["contaminated"])
            broken = bool(r.get("broken", False))
            try:
                llm_conf = float(r.get("confidence")) if r.get("confidence") is not None else None
            except (TypeError, ValueError):
                llm_conf = None
            item = (r.get("item") or "").strip() or None
            candidates = [c for c in (r.get("item_candidates") or []) if isinstance(c, str)]
        except Exception as e:  # LLM 실패 시 1차 결과로 진행하되, 실패했다는 사실을 숨기지 않음
            llm_failed = True
            llm_error = llm.error_kind(e)
            print(f"reclassify error [{llm_error}]:", e)

    safety_only = route_reason == "safety"
    if safety_only:
        # 모델이 확신한 판독(예: 일반 95% 이상)은 LLM이 재질을 바꿔도 따르지 않음 (exp4 test: 따르면 정확도 하락)
        # LLM 답은 보조배터리·전자제품인지 판별하는 데만 사용
        special = special_kind(item, candidates) if not llm_failed else None
        if not special:
            # 재질·품목·파손·오염 모두 LLM 이전 값으로 되돌림
            final_label, item, candidates, broken, contam = label, None, [], False, contam_app
    else:
        final_label = fix_styrofoam(final_label, item)
        special = special_kind(item, candidates) if final_label != "불확실" else None
    if special:
        final_label = SPECIAL_LABEL[special]  # 앱에는 '전지'·'전자제품'으로 표시
        result = special_guide(special, item, candidates, contam)
    elif final_label == "불확실":
        result = {
            "status": "uncertain", "material": None, "contaminated": contam,
            "pre_steps": [], "method": None, "sources": [],
            "message": "물체를 정확히 인식하지 못했습니다. 밝은 곳에서 물체 하나만 보이게 다시 촬영해 주세요.",
        }
    else:
        # 3단계: RAG 규정 검색 → 4단계: 안내 생성
        result = make_guide(final_label, contam, broken, item, candidates, region,
                            llm_guide=(used_llm and not safety_only) or GUIDE_MODE == "llm")

    if llm_failed and safety_only:
        # 모델 판독은 확신도가 높으므로 그대로 안내하되, 배터리·전자제품 확인을 못 했다는 주의만 추가
        result["pre_steps"] = ["보조배터리·건전지·전자제품이라면 이 수거함이 아니라 전용 수거함에 버려 주세요",
                               *(result.get("pre_steps") or [])]
    elif llm_failed and result.get("status") != "uncertain":
        # 모델만으로는 믿기 어려워 LLM에 넘긴 사진인데 확인을 못 했으므로 '불확실'로 알림
        result["status"] = "uncertain"
        result["message"] = llm.ERROR_MESSAGES.get(llm_error, llm.ERROR_MESSAGES["other"])
        if final_label in ("플라스틱", "일반", "캔·고철"):
            # 보조배터리·전자제품이 겉모습 때문에 이 재질로 판독되는 경우가 많음 → 화재·오배출 방지 안내
            result["pre_steps"] = ["보조배터리·건전지·전자제품이라면 이 수거함이 아니라 전용 수거함에 버려 주세요",
                                   *(result.get("pre_steps") or [])]

    server_ms = int((time.perf_counter() - t0) * 1000)
    result.update(request_id=rid, used_llm=used_llm, llm_failed=llm_failed, forced=forced, broken=broken, item=item,
                  final_label=final_label if final_label in llm.LABELS or final_label in SPECIAL_LABELS else None, server_ms=server_ms)

    _append(LOG_FILE, {
        "id": rid, "time": datetime.now().isoformat(timespec="seconds"), "region": region,
        "local_label": local_label, "routed_label": label, "confidence": confidence, "route": route_reason,
        "final_label": final_label,
        "used_llm": used_llm, "llm_failed": llm_failed, "llm_error": llm_error, "special": special, "forced": forced, "llm_conf": llm_conf, "broken": broken, "item": item,
        "official": (result.get("official") or {}).get("itemNm"), "status": result.get("status"), "server_ms": server_ms,
    })
    return result


# ───────────── 직접 검색 (사진 없이 품목명·재질명으로 버리는 방법 찾기) ─────────────
class SearchRequest(BaseModel):
    query: str
    region: str = COMMON_REGION


SEARCH_LOW_CONF = float(os.getenv("SEARCH_LOW_CONF", "0.6"))  # 이보다 낮으면 '확실하지 않아요'

# 재질 이름 자체를 검색한 경우 (예: '캔' → 캔·고철)
LABEL_ALIASES = {
    "종이": "종이", "종이류": "종이", "투명페트": "투명PET", "투명페트병": "투명PET", "투명pet": "투명PET",
    "무색페트병": "투명PET", "플라스틱": "플라스틱", "플라스틱류": "플라스틱", "비닐": "비닐", "비닐류": "비닐",
    "캔": "캔·고철", "캔류": "캔·고철", "고철": "캔·고철", "금속": "캔·고철", "캔·고철": "캔·고철", "유리": "유리병",
    "유리병": "유리병", "일반": "일반", "일반쓰레기": "일반", "종량제": "일반", "스티로폼": "스티로폼", "발포합성수지": "스티로폼",
}


def match_doc_label(q: str, region: str):
    """검색어와 같은 물건을 다루는 규정 문서를 찾아 그 문서의 재질(제목 앞부분)을 반환.
    제목·괄호 안 이름과 일치하거나, 유사검색어·유사품목과 엄격 기준(similar_match)으로 일치할 때만 인정."""
    import re
    from difflib import SequenceMatcher
    qn = q.replace(" ", "")

    def head_overlap(parts: list[str]) -> int:
        """같은 점수일 때 제목과 더 많이 겹치는 문서 우선 (예: 두유팩 → '종이팩, 우유팩' 문서)"""
        return max((SequenceMatcher(None, qn, p).find_longest_match().size for p in parts), default=0)

    best, best_doc = 0.0, None
    for c in index.chunks:
        if c.region not in (region, COMMON_REGION):
            continue
        parts = [p.strip().replace(" ", "") for p in re.split(r"[(),·]", c.item) if len(p.strip()) >= 2]
        sc = 1.05 if qn in parts else 0.0  # 제목(괄호 안)에 있으면 유사품목 일치보다 우선 (예: 우유팩 → 종이팩 문서)
        if not sc:
            sc = max([0.9 for p in parts if p in qn and len(p) >= 3] + [similar_match(qn, x) for x in c.similar] + [0.0])
        if sc > best or (sc == best and sc > 0 and best_doc is not None
                         and head_overlap(parts) > head_overlap(
                             [p.strip().replace(" ", "") for p in re.split(r"[(),·]", best_doc.item) if len(p.strip()) >= 2])):
            best, best_doc = sc, c
    return best_doc if best >= 0.6 else None  # 검색어와 같은 물건을 다루는 규정 문서 (없으면 None)


def label_from_method(method: str) -> str | None:
    """공식 정보의 배출 방법 문구로 재질 추정 (예: '종이 수거함' → 종이)"""
    m = method.replace(" ", "")
    for words, label in ((("스티로폼", "발포"), "스티로폼"), (("무색페트", "투명페트"), "투명PET"),
                         (("전지", "배터리"), "전지"), (("가전", "전기전자", "무상방문"), "전자제품"),
                         (("플라스틱", "페트"), "플라스틱"), (("비닐",), "비닐"), (("유리",), "유리병"),
                         (("캔", "금속", "고철"), "캔·고철"), (("종이",), "종이"), (("종량제",), "일반")):
        if any(w in m for w in words):
            return label
    return None


@app.post("/search")
def search(req: SearchRequest):
    """직접 검색: 사진 판독 없이 품목명으로 안내. 순서: 특수 품목(전지·전자제품) → 재질명 → 규정 문서 →
    공식 API → (모두 실패 시) LLM이 품목명으로 재질 추정(호출 1회). 안내 문장은 LLM 없이 규정·공식 정보로 작성."""
    t0 = time.perf_counter()
    rid = uuid.uuid4().hex[:12]
    q = " ".join((req.query or "").split())[:40]
    if not q:
        return {"status": "error", "message": "검색어를 입력해 주세요.", "request_id": rid}
    qn = q.replace(" ", "")
    used_llm, llm_failed, llm_error, how = False, False, None, None
    candidates: list[str] = []
    official = _AUTO
    special = special_kind(q, [])
    label = SPECIAL_LABEL[special] if special else LABEL_ALIASES.get(qn.lower()) or LABEL_ALIASES.get(qn)
    how = "special" if special else ("label" if label else None)
    picked = None       # 검색어에 해당하는 가이드라인 항목 (규정 문서): 규정 문서 일치 또는 LLM이 고름
    llm_conf = None
    if not label:
        picked = match_doc_label(q, req.region)
        label = picked.item.partition("(")[0].strip() if picked is not None else None
        how = "rules" if label else None
    if not label:
        official = waste_api.lookup([q])  # 규정 문서에 없는 품목은 공식 품목사전에서 직접 찾기
        label = label_from_method(official["dschgMthd"]) if official else None
        how = "official" if label else None
    if not label:
        # 가이드라인의 대표 품목 목록을 주고 LLM이 그중 하나를 고르게 함 → 답이 실제 규정 항목으로 제한됨
        catalog_docs = [c for c in index.chunks if c.region in (req.region, COMMON_REGION)]
        catalog = [f"{c.item} – {', '.join(c.similar[:10]) or c.text[:60]}" for c in catalog_docs]
        try:
            r = llm.classify_name(q, catalog)
            used_llm, how, llm_conf = True, "llm", r["confidence"]
            if r["doc"]:
                picked = catalog_docs[r["doc"] - 1]
                label = picked.item.partition("(")[0].strip()
            print(f"[search] '{q}' → {picked.item if picked else '없음'} ({llm_conf:.2f}) {r['reason']}")
        except Exception as e:
            llm_failed, llm_error = True, llm.error_kind(e)
            print(f"search classify error [{llm_error}]:", e)
    if label in SPECIAL_LABELS and not special:
        if label == "전지":
            special = "battery"
        else:  # LLM이 고른 문서가 대형(전기전자제품)인지 소형인지
            special = "ewaste_large" if picked is not None and "(전기전자제품)" in picked.item else (
                special_kind(q, candidates) or "ewaste")

    if special:
        label = SPECIAL_LABEL[special]
        result = special_guide(special, q, candidates, None)
    elif label:
        label = fix_styrofoam(label, q)
        item = None if how == "label" else q  # 재질명 자체를 검색하면 재질 기준 안내
        broken = any(w in qn for w in ("깨진", "깨짐", "파손", "조각"))  # 예) '깨진 유리' → 불연성 안내
        result = make_guide(label, None, broken, item, candidates, req.region, llm_guide=False, official_pre=official,
                            docs_first=[picked] if picked is not None else None)
    else:
        result = {"status": "uncertain", "material": None, "contaminated": None, "pre_steps": [], "method": None,
                  "sources": [], "official": None,
                  "message": (f"'{q}'의 버리는 방법을 찾지 못했어요. 다른 이름으로 검색하거나 사진으로 찍어 주세요."
                              if not llm_failed else "지금은 AI로 품목을 확인할 수 없어요. 재질 이름(예: 플라스틱)으로 검색해 보세요.")}
    # LLM이 애매하다고 답한 경우(여러 재질로 만들어지는 물건 등): 안내는 보여 주되 '확실하지 않아요' 표시
    low_conf = used_llm and label is not None and llm_conf is not None and llm_conf < SEARCH_LOW_CONF
    if low_conf:
        result["message"] = "여러 재질로 만들어지는 물건일 수 있어 확실하지 않아요. 사진으로 확인하면 더 정확해요."
    server_ms = int((time.perf_counter() - t0) * 1000)
    result.update(request_id=rid, used_llm=used_llm, llm_failed=llm_failed, forced=False, manual=False, search=True,
                  low_confidence=low_conf,
                  broken=any(w in qn for w in ("깨진", "깨짐", "파손", "조각")), item=q, final_label=label,
                  material=label, server_ms=server_ms)
    _append(LOG_FILE, {
        "id": rid, "time": datetime.now().isoformat(timespec="seconds"), "region": req.region, "search": q,
        "final_label": label, "how": how, "used_llm": used_llm, "llm_failed": llm_failed, "llm_error": llm_error,
        "special": special, "official": (result.get("official") or {}).get("itemNm"), "status": result.get("status"),
        "picked_doc": picked.item if picked is not None else None, "llm_conf": llm_conf, "low_confidence": low_conf,
        "server_ms": server_ms,
    })
    return result


class ManualInput(BaseModel):
    request_id: str                 # 원래 사진의 요청 ID (같은 사진으로 학습 데이터를 만들기 위해)
    label: str                      # 사용자가 고른 재질 (7분류 또는 전자제품·전지)
    contaminated: bool | None = None
    broken: bool = False
    item: str | None = None         # 사용자가 입력한 품목명 (예: 사탕 포장지)
    region: str = COMMON_REGION


@app.post("/guide_manual")
def guide_manual(m: ManualInput):
    """'아니오 (직접 입력)': 사용자가 입력한 재질·상태·품목명으로 공식 API와 규정 문서를 검색해 안내.
    사진 판독(LLM 이미지 호출)은 하지 않음."""
    t0 = time.perf_counter()
    if m.label not in llm.LABELS and m.label not in SPECIAL_LABELS:
        return {"status": "error", "message": f"알 수 없는 재질: {m.label}"}
    src = UPLOAD_DIR / f"{m.request_id}.jpg"
    rid = uuid.uuid4().hex[:12]
    if src.exists():  # 같은 사진을 새 요청 ID로 복사 → 이 결과를 '예'로 확인하면 학습 데이터가 됨
        (UPLOAD_DIR / f"{rid}.jpg").write_bytes(src.read_bytes())
    item = (m.item or "").strip() or None
    picked = fix_styrofoam(m.label, item)  # 예) '플라스틱' + 품목명 '스티로폼 박스' → 스티로폼
    special = special_kind(item, [])
    if m.label in SPECIAL_LABELS:  # 사용자가 '전자제품'·'전지'를 직접 고른 경우
        big = special_kind(item, []) == "ewaste_large"
        special = "battery" if m.label == "전지" else ("ewaste_large" if big else "ewaste")
    if special:  # 사용자가 '보조배터리', '마우스' 등으로 입력한 경우 재질과 관계없이 전용 안내
        result = special_guide(special, item, [], m.contaminated)
    else:
        result = make_guide(picked, m.contaminated, m.broken, item, [], m.region,
                            llm_guide=bool(item) and GUIDE_MODE != "rule")
    server_ms = int((time.perf_counter() - t0) * 1000)
    label = SPECIAL_LABEL[special] if special else picked  # 예) '플라스틱'을 골랐어도 품목명이 보조배터리면 '전지'
    result.update(request_id=rid, used_llm=False, forced=False, manual=True, broken=m.broken, item=item,
                  contaminated=m.contaminated, material=label, final_label=label, server_ms=server_ms)
    _append(LOG_FILE, {
        "id": rid, "time": datetime.now().isoformat(timespec="seconds"), "region": m.region,
        "local_label": None, "confidence": None, "final_label": m.label, "used_llm": False, "forced": False,
        "manual": True, "source_request_id": m.request_id, "llm_conf": None, "broken": m.broken, "item": item,
        "official": (result.get("official") or {}).get("itemNm"), "status": result.get("status"), "server_ms": server_ms,
    })
    return result


class Feedback(BaseModel):
    request_id: str | None = None
    predicted: str | None = None
    correct: str
    region: str = COMMON_REGION
    comment: str = ""


@app.post("/feedback")
def feedback(fb: Feedback):
    _append(FEEDBACK_FILE, {"time": datetime.now().isoformat(timespec="seconds"), **fb.model_dump()})
    return {"ok": True}


class Confirm(BaseModel):
    request_id: str
    label: str  # 확인된 재질 (6종 중 하나)


@app.post("/confirm")
def confirm(c: Confirm):
    """사용자가 결과를 '정확함'으로 확인 → 해당 사진을 학습 데이터 후보로 기록"""
    if c.label not in llm.LABELS and c.label not in SPECIAL_LABELS:
        return {"ok": False, "error": f"알 수 없는 재질: {c.label}"}
    # 전지·전자제품은 학습 모델의 분류가 아니므로 confirmed.jsonl에 함께 기록하되 재학습 시 collect_feedback이 걸러냄
    if not (UPLOAD_DIR / f"{c.request_id}.jpg").exists():
        return {"ok": False, "error": "사진을 찾을 수 없습니다"}
    _append(CONFIRM_FILE, {"time": datetime.now().isoformat(timespec="seconds"), **c.model_dump()})
    return {"ok": True}


@app.get("/stats")
def stats():
    """보고서 성능 지표용: 평균 응답 시간, LLM 재판단 호출 비율 등"""
    if not LOG_FILE.exists():
        return {"requests": 0}
    rows = [json.loads(l) for l in LOG_FILE.read_text(encoding="utf-8").splitlines() if l.strip()]
    n = len(rows)
    fb = FEEDBACK_FILE.read_text(encoding="utf-8").count("\n") if FEEDBACK_FILE.exists() else 0
    return {
        "requests": n,
        "llm_call_ratio": round(sum(bool(r["used_llm"]) for r in rows) / n, 3) if n else 0,
        "avg_server_ms": round(sum(r["server_ms"] for r in rows) / n, 1) if n else 0,
        "uncertain_ratio": round(sum(r["status"] == "uncertain" for r in rows) / n, 3) if n else 0,
        "forced_reanalysis": sum(bool(r.get("forced")) for r in rows),  # 사용자 재판독 요청 수
        "manual_inputs": sum(bool(r.get("manual")) for r in rows),      # 사용자 직접 입력 수
        "confirmed_samples": CONFIRM_FILE.read_text(encoding="utf-8").count("\n") if CONFIRM_FILE.exists() else 0,
        "feedback_count": fb,
    }
