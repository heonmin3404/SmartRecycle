"""하이브리드 분기 규칙: 학습 모델 결과를 보고 LLM 재확인을 할지 정한다.
서버(main.py)와 평가 스크립트(tools/eval_hybrid.py, tools/tune_routing.py)가 같은 규칙을 쓰도록 한 곳에 둔다.

규칙 (모두 .env로 조정, 기본값은 exp4 기준)
1. 확신도 < CONF_THRESHOLD                         → 재확인
2. 1순위가 ALWAYS_VERIFY 에 있음 (기본: 없음)       → 재확인 (LLM 판독 결과를 그대로 사용)
   exp4 test 1,052장에서 일반·투명PET를 항상 재확인하면 LLM이 모델의 맞는 판독을 뒤집는 경우가 더 많아
   정확도 0.835 → 끄면 0.865 (LLM 호출 39.9% → 26.7%) 였으므로 기본값에서 제외
3. 경쟁 재질 규칙 (RIVAL): 1순위가 RIVAL_FROM 중 하나인데 RIVAL_LABEL 확률이 RIVAL_MIN 이상
   (기본: 플라스틱·비닐·유리병으로 판독했지만 투명PET일 가능성이 5% 이상) → 재확인
   → '투명PET를 플라스틱으로 확신하는' 오판독을 LLM 호출을 크게 늘리지 않고 잡기 위한 규칙
4. 보정 (BOOST): 특정 재질 확률에 배수를 곱하고 다시 정규화 (기본 1 = 사용 안 함)
   → 학습 데이터가 적어 덜 뽑히는 재질(투명PET)을 1순위로 끌어올림. tune_routing.py로 검증셋에서 정함
5. 안전 확인 (SAFETY_CHECK, 기본: 일반): 모델이 확신해도 LLM에 보내지만, LLM 답은 보조배터리·전자제품
   판별에만 쓰고 재질 판독은 모델 결과를 유지 (reason = "safety")
   → 보조배터리를 '일반 종량제'로 안내하는 위험은 막으면서 정확도 손해는 없앰
"""
from __future__ import annotations

import json
import os


def _labels(env: str, default: str) -> set[str]:
    return {x.strip() for x in os.getenv(env, default).split(",") if x.strip()}


def _boost(env: str, default: str) -> dict[str, float]:
    out = {}
    for part in os.getenv(env, default).split(","):
        name, _, val = part.partition(":")
        try:
            if name.strip() and float(val) > 0:
                out[name.strip()] = float(val)
        except ValueError:
            pass
    return out


class Rule:
    def __init__(self, threshold=None, always=None, rival_label=None, rival_min=None, rival_from=None, boost=None,
                 safety=None):
        self.threshold = float(os.getenv("CONF_THRESHOLD", "0.95")) if threshold is None else threshold
        self.always = _labels("ALWAYS_VERIFY", "") if always is None else set(always)
        self.rival_label = os.getenv("RIVAL_LABEL", "투명PET") if rival_label is None else rival_label
        self.rival_min = float(os.getenv("RIVAL_MIN", "0.05")) if rival_min is None else rival_min
        self.rival_from = _labels("RIVAL_FROM", "플라스틱,비닐,유리병") if rival_from is None else set(rival_from)
        self.boost = _boost("LABEL_BOOST", "") if boost is None else dict(boost)
        self.safety = _labels("SAFETY_CHECK", "일반") if safety is None else set(safety)

    def describe(self) -> dict:
        return {"threshold": self.threshold, "always_verify": sorted(self.always),
                "rival": f"{'·'.join(sorted(self.rival_from))} 판독 중 {self.rival_label} ≥ {self.rival_min:.0%}"
                if self.rival_label and self.rival_min > 0 else None,
                "boost": self.boost or None, "safety_check": sorted(self.safety)}

    def apply_boost(self, probs: dict[str, float]) -> dict[str, float]:
        if not self.boost or not probs:
            return probs
        p = {k: v * self.boost.get(k, 1.0) for k, v in probs.items()}
        s = sum(p.values()) or 1.0
        return {k: v / s for k, v in p.items()}

    def decide(self, label: str, conf: float, probs: dict[str, float] | None) -> tuple[str, float, str | None]:
        """(보정 후 1순위, 확신도, 재확인 이유 또는 None)
        이유: low_conf / always / rival → LLM 판독 사용, safety → 특수 품목 판별에만 사용"""
        if probs:
            probs = self.apply_boost(probs)
            label, conf = max(probs.items(), key=lambda kv: kv[1])
        if conf < self.threshold:
            return label, conf, "low_conf"
        if label in self.always:
            return label, conf, "always"
        if (probs and self.rival_label and self.rival_min > 0 and label in self.rival_from
                and probs.get(self.rival_label, 0.0) >= self.rival_min):
            return label, conf, "rival"
        if label in self.safety:
            return label, conf, "safety"
        return label, conf, None


def parse_probs(text: str | None) -> dict[str, float] | None:
    """앱이 보낸 확률 JSON ({"종이": 0.01, ...}). 없거나 깨졌으면 None (예전 앱과 호환)"""
    if not text:
        return None
    try:
        d = json.loads(text)
        return {str(k): float(v) for k, v in d.items()} if isinstance(d, dict) and d else None
    except (ValueError, TypeError):
        return None
