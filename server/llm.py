"""멀티모달 LLM 호출부.

OpenAI 호환 Chat Completions API를 사용한다 (OpenAI, Gemini의 OpenAI 호환 엔드포인트,
로컬 LLM 서버 등). 환경변수:
    LLM_API_KEY   : API 키 (없으면 Mock 모드)
    LLM_BASE_URL  : 엔드포인트 (OpenAI 이외의 서비스일 때)
    LLM_MODEL     : 이미지 입력을 지원하는 모델 이름
"""
from __future__ import annotations

import base64
import json
import os
import re
import time

from rag import Chunk

try:  # server/.env 파일에서 키를 읽음 (python-dotenv)
    from dotenv import load_dotenv

    load_dotenv(os.path.join(os.path.dirname(__file__), ".env"))
except ImportError:
    pass

# exp4: 스티로폼을 플라스틱에서 분리 (앱 모델이 7분류여도 서버는 8분류를 받아들임)
LABELS = ["종이", "투명PET", "플라스틱", "비닐", "캔·고철", "유리병", "일반", "스티로폼"]

API_KEY = os.getenv("LLM_API_KEY")
BASE_URL = os.getenv("LLM_BASE_URL") or None
MODEL = os.getenv("LLM_MODEL", "")
# 1회 호출 제한 시간(초). 재판단 + 안내 생성 2회 호출이 앱 대기 한도(60초) 안에 끝나도록 설정
TIMEOUT = float(os.getenv("LLM_TIMEOUT", "20"))
REASONING = os.getenv("LLM_REASONING")  # 예: none / low (Gemini 2.5 Flash는 none 가능 → 더 빠름)
MOCK = not (API_KEY and MODEL)

_client = None


def _get_client():
    global _client
    if _client is None:
        from openai import OpenAI

        # 재시도 없이 제한 시간 안에 실패하면 서버가 대체 경로로 진행
        _client = OpenAI(api_key=API_KEY, base_url=BASE_URL, timeout=TIMEOUT, max_retries=0)
    return _client


def _chat(messages: list) -> str:
    kwargs = {"model": MODEL, "messages": messages, "temperature": 0}
    if REASONING:
        kwargs["reasoning_effort"] = REASONING
    try:
        resp = _get_client().chat.completions.create(**kwargs)
        _rate_limited_since[0] = None  # 성공하면 연속 429 기록 초기화
    except Exception as e:
        # 503(일시 과부하)·연결 오류만 1번 더 시도. 429(한도 초과)·시간 초과는 다시 해도 소용없거나 대기 시간이 너무 길어짐
        if error_kind(e) not in ("busy", "network"):
            raise
        time.sleep(1.5)
        resp = _get_client().chat.completions.create(**kwargs)
        _rate_limited_since[0] = None
    return resp.choices[0].message.content or ""


# 처음 429를 받은 시각. 분당 한도는 1분이면 풀리므로, 90초 넘게 429가 이어지면 하루 한도로 판단
# (OpenAI 호환 주소의 429 메시지에는 'PerDay' 같은 한도 종류가 빠져 있는 경우가 많음)
_rate_limited_since: list[float | None] = [None]
DAILY_GUESS_SEC = 90


def error_kind(e: Exception) -> str:
    """LLM 호출 오류 종류: daily_limit / rate_limit / busy / timeout / network / other"""
    name = type(e).__name__
    status = getattr(e, "status_code", None)
    text = str(e)
    if status == 429 or name == "RateLimitError":
        # Gemini는 하루 한도 초과 시 메시지에 'PerDay'가 들어 있음 (분당 한도는 'PerMinute')
        if "PerDay" in text or "per day" in text.lower():
            return "daily_limit"
        now = time.time()
        if _rate_limited_since[0] is None:
            _rate_limited_since[0] = now
        return "daily_limit" if now - _rate_limited_since[0] >= DAILY_GUESS_SEC else "rate_limit"
    if name == "APITimeoutError":
        return "timeout"
    if name == "APIConnectionError":
        return "network"
    if status in (500, 502, 503, 504):
        return "busy"
    return "other"


ERROR_MESSAGES = {
    "daily_limit": "AI 확인 한도를 모두 써서 1차 판독 결과만 보여 드려요. 한도는 매일 오후 5시에 초기화돼요.",
    "rate_limit": "AI 요청이 짧은 시간에 몰려 1차 판독 결과만 보여 드려요. 1분 정도 뒤에 'AI로 다시 확인'을 눌러 주세요.",
    "busy": "AI 서버가 붐벼서 1차 판독 결과만 보여 드려요. 잠시 후 'AI로 다시 확인'을 눌러 주세요.",
    "timeout": "AI 응답이 늦어 1차 판독 결과만 보여 드려요. 잠시 후 'AI로 다시 확인'을 눌러 주세요.",
    "network": "AI 서버에 연결하지 못해 1차 판독 결과만 보여 드려요. 서버 PC의 인터넷 연결을 확인해 주세요.",
    "other": "AI가 사진을 다시 확인하지 못해 1차 판독 결과만 보여 드려요. 잠시 후 'AI로 다시 확인'을 눌러 주세요.",
}


def _parse_json(text: str) -> dict:
    m = re.search(r"\{.*\}", text, re.S)
    if not m:
        raise ValueError("JSON 없음")
    return json.loads(m.group(0))


# ───────────── 2단계: 신뢰도 미달 시 이미지 재판단 ─────────────
RECLASSIFY_PROMPT = f"""당신은 한국 분리배출 품목의 '재질' 분류기입니다.
사진 속 주된 폐기물의 재질을 다음 중 하나로 분류하세요: {", ".join(LABELS)}
- label은 오직 재질 기준입니다. 깨졌거나 오염되어 결국 종량제봉투로 버려야 하더라도
  재질이 유리면 "유리병", 종이면 "종이"로 답하세요. 배출 방법은 판단하지 마세요.
- 과자봉지·라면 봉지·사탕 포장지·비닐봉지·랩·에어캡 등 필름류 포장재는 "비닐"입니다.
- 마우스·키보드·이어폰·충전기·리모컨·헤어드라이어 등 전기전자제품은 겉이 플라스틱·금속이어도 label을 "일반"으로 하고,
  item_candidates에 "소형전기전자제품"을 포함하세요 (냉장고·세탁기·TV 등 큰 제품은 "전기전자제품").
- 보조배터리·건전지·충전지 등 전지 자체와 휴대폰·무선이어폰·전자담배 등 배터리가 든 제품은 겉이 플라스틱이어도
  label을 "일반"으로 하고, item_candidates에 "폐건전지", "보조배터리"를 포함하세요 (전용 수거함 대상).
- "일반"은 위 재질 어디에도 속하지 않는 물건(휴지, 영수증, 도자기, 고무, 오염이 심해 재활용할 수 없는 것 등)에만 사용하세요.
- 음료캔·통조림캔·부탄가스 등 캔류와 냄비·프라이팬·공구 등 금속 제품은 모두 "캔·고철"입니다.
  찌그러지거나 구겨진 캔, 라벨·인쇄가 있는 캔도 금속이므로 "캔·고철"입니다.
- 투명PET는 무색 투명한 페트병만 해당합니다. 유색 페트병·기타 플라스틱 용기는 "플라스틱"입니다.
- 작은 알갱이가 뭉친 듯한 가볍고 하얀(또는 유색) 발포 재질은 "스티로폼"입니다: 컵라면 용기, 스티로폼 트레이·도시락,
  택배 아이스박스, 가전·가구 완충재, 과일 포장 그물망(난좌). 매끈하고 단단한 흰 플라스틱 용기는 "플라스틱"입니다.
경량 모델의 1차 판독은 "{{hint}}"(신뢰도 {{conf:.0%}})였지만, 이 사진을 다시 확인하는 이유는 1차 판독이 틀렸을 수 있기 때문입니다.
1차 판독에 맞추지 말고 사진에 보이는 재질만으로 독립적으로 판단하세요.
내용물·음식물·기름이 묻어 있으면 contaminated=true.
유리·용기가 깨져 있으면 broken=true.
item에는 사진 속 물건의 구체적인 일상 품목명을 짧게 쓰세요 (예: 소주병, 생수병, 맥주캔, 택배상자, 컵라면용기).
item_candidates에는 같은 물건을 부르는 다른 이름 2~3개를 쓰되, 분리배출 품목사전에 있을 법한 일반 명칭을 포함하세요
(예: 생수병 → ["투명 페트병", "페트병"], 깨진 맥주병 → ["맥주병", "깨진 유리"]).
부품·일부가 찍혔으면 본체 이름을, 금속·스테인리스 제품이면 재질 일반명도 포함하세요
(예: 냄비뚜껑 → ["냄비", "프라이팬", "고철"], 페트병 뚜껑 → ["병뚜껑", "페트병"]).
확신할 수 없으면 label을 "불확실"로 하세요.
JSON만 출력: {{{{"label": "...", "item": "...", "item_candidates": ["..."], "contaminated": true/false, "broken": true/false, "confidence": 0~1, "reason": "재질 판단 근거 짧게"}}}}"""


def reclassify(image: bytes, hint: str, conf: float) -> dict:
    if MOCK:
        return {"label": hint, "item": None, "item_candidates": [], "contaminated": False, "broken": False,
                "confidence": 0.7, "reason": "mock"}
    b64 = base64.b64encode(image).decode()
    text = _chat([{
        "role": "user",
        "content": [
            {"type": "text", "text": RECLASSIFY_PROMPT.format(hint=hint, conf=conf)},
            {"type": "image_url", "image_url": {"url": f"data:image/jpeg;base64,{b64}"}},
        ],
    }])
    out = _parse_json(text)
    if out.get("label") not in LABELS:
        out["label"] = "불확실"
    return out


# ───────────── 4단계: 규정 근거 기반 안내 생성 ─────────────
# ───────────── 직접 검색: 품목명 → 분리배출 가이드라인의 대표 품목(규정 문서) 고르기 ─────────────
NAME_PROMPT = """당신은 한국 분리배출 안내원입니다. 사진 없이 품목명만 주어집니다.
품목명: "{name}"

아래는 분리배출 가이드라인의 대표 품목 목록입니다 (번호. 품목 – 해당하는 물건 예시).
{catalog}

이 물건을 버릴 때 따라야 할 항목의 번호를 하나 고르세요.
- 여러 재질이 붙어 있어 분리하기 어려운 물건(칫솔, 볼펜, 고무장갑, 라이터, 우산 등)과
  재활용이 안 되는 물건은 '일반종량제' 항목입니다.
- 깨진 유리·도자기·사기그릇·화분은 '불연성' 항목입니다.
- 전기로 작동하는 제품은 전기전자제품 항목, 건전지·보조배터리는 전지 항목입니다.
- 흔히 여러 재질로 만들어지는 물건이면 가장 흔한 경우를 고르고 confidence를 0.6 미만으로 주세요.
- 무엇인지 알 수 없는 이름이거나 어느 항목에도 맞지 않으면 doc을 0으로 하세요.
JSON만 출력: {{"doc": 번호, "confidence": 0~1, "reason": "한 문장"}}"""


def classify_name(name: str, catalog: list[str]) -> dict:
    """품목명 → {"doc": 1부터 시작하는 catalog 번호 또는 0, "confidence", "reason"} (텍스트만, 호출 1회)"""
    if MOCK:
        return {"doc": 0, "confidence": 0.0, "reason": "mock"}
    listing = "\n".join(f"{i}. {c}" for i, c in enumerate(catalog, 1))
    out = _parse_json(_chat([{"role": "user", "content": NAME_PROMPT.format(name=name, catalog=listing)}]))
    try:
        doc = int(out.get("doc") or 0)
    except (TypeError, ValueError):
        doc = 0
    try:
        conf = float(out.get("confidence") or 0)
    except (TypeError, ValueError):
        conf = 0.0
    return {"doc": doc if 1 <= doc <= len(catalog) else 0, "confidence": conf, "reason": str(out.get("reason") or "")}


GUIDE_PROMPT = """당신은 분리배출 안내 도우미입니다. 아래 [공식 품목 정보]와 [규정]에 적힌 내용만 근거로 답하세요.
[공식 품목 정보]가 있으면 배출 장소·방법은 반드시 그것을 따르고, [규정]은 사전 조치를 보충하는 데 쓰세요.
둘 다 해당 내용이 없으면 추측하지 말고 status를 "uncertain"으로 하세요.
지역 규정과 전국 공통 규정이 다르면 지역 규정을 따르세요.

재질: {label}
품목: {item}
오염 여부: {contam}
파손 여부: {broken}
거주 지역: {region}

[공식 품목 정보]
{official}

[규정]
{context}

JSON만 출력:
{{"status": "ok" 또는 "uncertain",
 "material": "재질",
 "contaminated": true/false,
 "pre_steps": ["사전 조치", ...],
 "method": "구체적 배출 방법 1~2문장",
 "sources": ["사용한 규정의 출처", ...],
 "message": "uncertain일 때 사용자에게 줄 안내(재촬영/관할 구청 문의)"}}"""


def generate_guide(label: str, contaminated: bool | None, region: str, docs: list[Chunk],
                   broken: bool = False, item: str | None = None, official: dict | None = None) -> dict:
    if not docs and not official:
        return {
            "status": "uncertain", "material": label, "contaminated": contaminated,
            "pre_steps": [], "method": None, "sources": [],
            "message": "해당 품목의 규정을 찾지 못했습니다. 관할 구청에 문의해 주세요.",
        }
    if MOCK:
        return _mock_guide(label, contaminated, docs, official)

    contam = {True: "오염됨", False: "깨끗함", None: "미확인"}[contaminated]
    prompt = GUIDE_PROMPT.format(
        label=label, item=item or label, contam=contam, broken="깨짐" if broken else "정상", region=region,
        official=(f"[출처: {official['source']}] {official['itemNm']}: {official['dschgMthd']}"
                  if official else "(없음)"),
        context="\n\n".join(d.as_context() for d in docs) or "(없음)",
    )
    try:
        out = _parse_json(_chat([{"role": "user", "content": prompt}]))
    except Exception:
        return _mock_guide(label, contaminated, docs, official)
    # 출처는 실제 검색된 문서·공식 API의 것만 허용 (환각 방지)
    allowed = {d.source for d in docs} | ({official["source"]} if official else set())
    out["sources"] = [s for s in out.get("sources", []) if s in allowed] or sorted(allowed)
    return out


def rule_guide(label: str, contaminated: bool | None, docs: list[Chunk], official: dict | None = None) -> dict:
    """LLM 없이 공식 API 결과·검색된 규정으로 안내 작성 (경량 모델 판별 경로·LLM 오류 시 사용)."""
    if not docs and not official:
        return {"status": "uncertain", "material": label, "contaminated": contaminated, "pre_steps": [],
                "method": None, "sources": [], "message": "해당 품목의 규정을 찾지 못했습니다. 관할 구청에 문의해 주세요."}
    return _mock_guide(label, contaminated, docs, official)


def _mock_guide(label: str, contaminated: bool | None, docs: list[Chunk], official: dict | None = None) -> dict:
    """LLM 없이 공식 API 결과·검색된 규정을 그대로 정리."""
    steps, method, sources = [], None, []
    if docs:
        top = docs[0]
        lines = [l.strip() for l in top.text.splitlines() if l.strip() and not l.strip().startswith("- ")]
        how = [l.partition(":")[2].strip() for l in lines if l.startswith("배출방법")]
        method = how[0] if how else " ".join(lines) or top.text
        steps, sources = top.steps, [top.source]
    if official:
        method = f"{official['itemNm']}: {official['dschgMthd']}" + (f" {method}" if method else "")
        sources = [official["source"], *sources]
    return {
        "status": "ok",
        "material": label,
        "contaminated": contaminated,
        "pre_steps": steps,
        "method": method,
        "sources": sources,
        "message": None,
    }
