"""규정 검색(RAG) 엔진.

rules/*.md 파일을 읽어 '## 품목' 단위로 청크를 만든다.
- USE_EMBEDDINGS=1 이고 sentence-transformers, faiss 가 설치돼 있으면 임베딩 + FAISS 검색
- 아니면 키워드 점수 기반 검색(설치 없이 바로 테스트 가능)

규정 파일 형식 (rules/README.md 참고):
    region: 부산광역시 사상구
    source: 사상구 생활폐기물 관리 조례 (2025.03 개정)

    ## 투명PET
    내용 ...
    - 사전 조치 1
"""
from __future__ import annotations

import os
import re
from difflib import SequenceMatcher
from dataclasses import dataclass, field
from pathlib import Path

COMMON_REGION = "전국 공통"
SEPARATE_ITEMS = {"전지", "전자제품"}  # 재질 7분류 밖의 특수 품목 문서 (rules/wg_battery.md, wg_ewaste.md)


@dataclass
class Chunk:
    region: str
    source: str
    item: str
    text: str
    steps: list[str] = field(default_factory=list)
    similar: list[str] = field(default_factory=list)  # 유사검색어·유사품목 (공식 품목사전 이름)

    def as_context(self) -> str:
        return f"[지역: {self.region}] [출처: {self.source}] [품목: {self.item}]\n{self.text}"


def _parse_file(path: Path) -> list[Chunk]:
    raw = path.read_text(encoding="utf-8")
    header, _, body = raw.partition("\n## ")
    meta = dict(
        (k.strip(), v.strip())
        for k, v in (line.split(":", 1) for line in header.splitlines() if ":" in line)
    )
    region = meta.get("region", COMMON_REGION)
    source = meta.get("source", path.name)
    chunks = []
    for sec in ("## " + body).split("\n## "):
        sec = sec.removeprefix("## ").strip()
        if not sec:
            continue
        title, _, text = sec.partition("\n")
        steps = [l.strip()[2:].strip() for l in text.splitlines() if l.strip().startswith("- ")]
        similar = []
        for l in text.splitlines():
            key, _, val = l.partition(":")
            if key.strip() in ("유사검색어", "유사품목"):
                similar += [x.strip() for x in val.split(",") if x.strip()]
        chunks.append(Chunk(region, source, title.strip(), text.strip(), steps, similar))
    return chunks


def _tokens(s: str) -> set[str]:
    return set(re.findall(r"[가-힣A-Za-z0-9]+", s.lower()))


# 재질·분류를 뜻하는 일반 단어. 품목명 후보에 섞여 들어와도 '품목명이 문서에 있음'으로 치지 않음
# (예: 무선 마우스의 후보 '플라스틱'이 스티로폼 문서 제목의 '플라스틱'과 맞아 잘못 1순위가 되는 것 방지)
GENERIC_WORDS = {
    "일반", "일반쓰레기", "종량제", "종량제봉투", "쓰레기", "재활용", "재활용품", "분리수거", "분리배출",
    "플라스틱", "플라스틱류", "합성수지", "비닐", "비닐류", "종이", "종이류", "유리", "유리병", "유리류",
    "캔", "캔류", "고철", "금속", "금속류", "투명PET", "페트", "PET",
    "전자제품", "전기전자제품", "가전", "가전제품",  # 너무 넓어서 특정 문서와 연결하지 않음 (전자제품은 main의 전용 경로)
}


def specific_keys(items) -> list[str]:
    """품목명 후보 중 구체적인 이름만 (공백 제거, 2글자 이상, 일반 재질 단어 제외)"""
    out = []
    for x in items or []:
        k = (x or "").replace(" ", "")
        if len(k) >= 2 and k not in GENERIC_WORDS and k not in out:
            out.append(k)
    return out


SIMILAR_MIN_RATIO = 0.65  # 앞 글자만 같은 이름의 최소 유사도 (사탕포장지↔사탕봉지 0.67 허용, 스티로폼박스↔스티로폼컵라면 0.62 제외)


def similar_match(key: str, name: str) -> float:
    """품목명(key)과 규정 문서의 유사품목 이름(name)이 같은 물건을 가리키는지 엄격하게 판단해 점수(0~1)로 반환.
    1) 공백 무시 완전 일치 → 1.0
    2) 한쪽이 다른 쪽을 포함하고, 짧은 쪽이 3글자 이상이며 긴 쪽의 60% 이상 → 포함 비율
       (예: 맥주병 ⊂ 깨진맥주병 허용, 우유팩 ⊂ 뚜껑이달린우유팩은 제외)
    3) 앞 두 글자가 같고 전체 유사도가 SIMILAR_MIN_RATIO 이상 (예: 우유곽↔우유팩)
    괄호 안에 다른 재질이 붙은 이름(예: '전자제품 완충재(스티로폼)')은 품목명에 그 재질이 없으면 제외."""
    k, t = key.replace(" ", ""), name.replace(" ", "")
    base, _, paren = t.partition("(")
    paren = paren.rstrip(")")
    if paren and paren not in k:
        return 0.0  # 예) 무선마우스 ↔ 전자제품완충재(스티로폼): 다른 물건
    if k in (t, base):
        return 1.0
    short, long_ = sorted((k, base), key=len)
    if len(short) >= 3 and short in long_ and len(short) / len(long_) >= 0.6:
        return len(short) / len(long_)
    if len(k) >= 2 and len(base) >= 2 and k[:2] == base[:2]:
        r = SequenceMatcher(None, k, base).ratio()
        if r >= SIMILAR_MIN_RATIO:
            return r
    return 0.0


class RuleIndex:
    def __init__(self, rules_dir: str = "rules"):
        self.chunks: list[Chunk] = []
        for p in sorted(Path(rules_dir).glob("*.md")):
            if p.name.lower() == "readme.md":
                continue
            self.chunks.extend(_parse_file(p))
        self._faiss = None
        self._embedder = None
        if os.getenv("USE_EMBEDDINGS") == "1" and self.chunks:
            self._build_faiss()

    # ---------- 임베딩(선택) ----------
    def _build_faiss(self):
        import faiss  # type: ignore
        from sentence_transformers import SentenceTransformer  # type: ignore

        model_name = os.getenv("EMBED_MODEL", "jhgan/ko-sroberta-multitask")
        self._embedder = SentenceTransformer(model_name)
        vecs = self._embedder.encode(
            [c.as_context() for c in self.chunks], normalize_embeddings=True
        ).astype("float32")
        self._faiss = faiss.IndexFlatIP(vecs.shape[1])
        self._faiss.add(vecs)

    def regions(self) -> list[str]:
        rs = sorted({c.region for c in self.chunks} - {COMMON_REGION})
        return [COMMON_REGION, *rs]

    def search(self, label: str, region: str, query: str = "", k: int = 4,
               items: list[str] | None = None) -> list[Chunk]:
        """items: 품목명 후보(LLM 추정 품목명, 다른 이름, 공식 API 품목명). 문서에 그대로 있으면 우선."""
        """해당 지역 + 전국 공통 규정 중에서 검색. 지역 규정을 우선한다."""
        # '전지'·'전자제품' 문서는 서버의 전용 경로(main.special_guide)에서만 사용 → 일반 검색 결과에 섞이지 않게 제외
        pool = [i for i, c in enumerate(self.chunks) if c.region in (region, COMMON_REGION)
                and (c.item.partition("(")[0].strip() not in SEPARATE_ITEMS or label in SEPARATE_ITEMS)]
        if not pool:
            return []
        q = f"{label} {query}".strip()

        if self._faiss is not None:
            qv = self._embedder.encode([q], normalize_embeddings=True).astype("float32")
            sims, ids = self._faiss.search(qv, len(self.chunks))
            sim = {int(i): float(s) for i, s in zip(ids[0], sims[0])}
            score = {i: sim.get(i, 0.0) for i in pool}
        else:
            qt = _tokens(q)
            score = {}
            for i in pool:
                c = self.chunks[i]
                s = len(qt & _tokens(c.text)) * 0.1
                base = c.item.partition("(")[0].strip()
                if label and (label == base or label in base or base in label):
                    s += 10  # 문서의 주제 재질과 일치
                elif label and label in c.item:
                    s += 3   # 괄호 안 관련 분류에만 등장 (예: '스티로폼 (…, 일반)'은 '일반' 문서가 아님)
                score[i] = s

        keys = specific_keys(items)
        for i in pool:
            c = self.chunks[i]
            head = c.item.replace(" ", "")
            # 제목에 있거나 유사검색어·유사품목과 같은 물건일 때만 인정 (본문에 단어가 스치듯 나온 것은 제외)
            parts = [p.strip().replace(" ", "") for p in re.split(r"[(),]", c.item) if len(p.strip()) >= 3]
            matched = any(key in head or any(p in key for p in parts)  # 예) '스티로폼 박스' ↔ 제목 '스티로폼'
                          or any(similar_match(key, s) for s in c.similar) for key in keys)
            if matched:  # 품목명이 문서(유사검색어·유사품목 포함)에 있으면 가산점
                score[i] += 8
                if any(key in head for key in keys):  # 문서 제목(세부 종류)에 있으면 추가 우선
                    score[i] += 3
            elif c.item == label:  # 세부 품목이 맞지 않으면 기본 분류 문서를 우선
                score[i] += 1

        for i in pool:  # 지역 규정 가산점
            if self.chunks[i].region == region and region != COMMON_REGION:
                score[i] += 0.5

        best = sorted(pool, key=lambda i: score[i], reverse=True)[:k]
        return [self.chunks[i] for i in best if score[i] > 0]
