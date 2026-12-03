"""하이브리드 분기 규칙(투명PET 보정·경쟁 재질 재확인) 값 고르기 — LLM 호출 0회.

1) 먼저 학습 모델만으로 검증셋(val) 확률을 저장 (API 호출 없음, 1~2분):
     python eval_hybrid.py --onnx <exp4 onnx> --split <exp4 split.csv> --tta --llm none --subset val --out route_val
2) 이 스크립트로 조합별 효과를 계산:
     python tune_routing.py --per-image route_val/per_image.csv
3) 고른 값을 테스트셋에서 확인 (역시 --llm none) → 서버 .env 에 LABEL_BOOST / RIVAL_MIN 적용

표의 '예상 하이브리드'는 LLM이 '맞은 답을 유지할 확률(--llm-keep)'과 '틀린 답을 바로잡을 확률(--llm-fix)'을
가정한 추정치 (실측은 하이브리드 테스트에서). exp3·exp4 하이브리드 결과가 있으면 그 값으로 바꿔 넣을 것.
기준값을 테스트셋으로 고르면 결과가 부풀려지므로 반드시 val로 고르고 test로 확인할 것.
"""
from __future__ import annotations

import argparse
import csv
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "server"))
from routing import Rule  # noqa: E402

from common import LABELS  # noqa: E402


def load(path: str) -> list[dict]:
    with open(path, encoding="utf-8-sig") as f:
        rows = list(csv.DictReader(f))
    if not rows or "probs" not in rows[0]:
        sys.exit("per_image.csv에 probs 열이 없습니다. 최신 eval_hybrid.py로 --llm none 실행 결과를 넣으세요.")
    for r in rows:
        r["true"] = LABELS[int(r["true"])]
        r["probs"] = json.loads(r["probs"])
    return rows


def evaluate(rows, rule: Rule, target: str, keep: float, fix: float) -> dict:
    n = len(rows)
    correct = routed = pet_n = pet_hit = pet_pred = pet_pred_ok = pet_rescue = 0
    est = 0.0
    for r in rows:
        top = max(r["probs"].items(), key=lambda kv: kv[1])[0]
        lab, conf, reason = rule.decide(top, r["probs"][top], r["probs"])
        ok = lab == r["true"]
        correct += ok
        if reason:
            routed += 1
            est += keep if ok else fix
        else:
            est += ok
        if r["true"] == target:
            pet_n += 1
            pet_hit += ok
            pet_rescue += (not ok) and reason is not None  # 모델은 틀렸지만 LLM에 넘어가 바로잡힐 기회가 있음
        if lab == target:
            pet_pred += 1
            pet_pred_ok += ok
    return {
        "모델 정확도": correct / n,
        f"{target} 재현율": pet_hit / pet_n if pet_n else 0,
        f"{target} 정밀도": pet_pred_ok / pet_pred if pet_pred else 0,
        f"{target} 놓침 중 재확인": pet_rescue / max(1, pet_n - pet_hit),
        "LLM 호출 비율": routed / n,
        "예상 하이브리드": est / n,
    }


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--per-image", required=True, help="eval_hybrid.py --llm none 결과 (val 권장)")
    ap.add_argument("--target", default="투명PET")
    ap.add_argument("--threshold", type=float, default=0.95)
    ap.add_argument("--rival-from", default="플라스틱,비닐,유리병")
    ap.add_argument("--boosts", default="1,1.25,1.5,2,2.5,3")
    ap.add_argument("--rival-mins", default="0,0.01,0.02,0.03,0.05,0.1,0.2", help="0 = 경쟁 재질 규칙 사용 안 함")
    ap.add_argument("--llm-keep", type=float, default=0.95, help="모델이 맞힌 사진을 LLM이 그대로 맞힐 확률 (가정)")
    ap.add_argument("--llm-fix", type=float, default=0.70, help="모델이 틀린 사진을 LLM이 바로잡을 확률 (가정)")
    ap.add_argument("--out", default=None, help="결과 csv 경로 (기본: per_image.csv 옆 tune_routing.csv)")
    args = ap.parse_args()

    rows = load(args.per_image)
    t = args.target
    rival_from = {x.strip() for x in args.rival_from.split(",") if x.strip()}
    base = Rule(threshold=args.threshold, always={"일반"}, rival_label=None, rival_min=0.0, rival_from=rival_from, boost={}, safety=set())
    b0 = evaluate(rows, base, t, args.llm_keep, args.llm_fix)
    print(f"사진 {len(rows)}장 ({args.per_image}), {t} {sum(r['true'] == t for r in rows)}장")
    print(f"[현재 서버 규칙: 일반만 항상 재확인] 모델 {b0['모델 정확도']:.3f} | {t} 재현율 {b0[f'{t} 재현율']:.3f} "
          f"| LLM 호출 {b0['LLM 호출 비율']:.1%} | 예상 하이브리드 {b0['예상 하이브리드']:.3f}\n")

    results = []
    for b in [float(x) for x in args.boosts.split(",")]:
        for m in [float(x) for x in args.rival_mins.split(",")]:
            rule = Rule(threshold=args.threshold, always={"일반", t}, rival_label=t if m > 0 else None,
                        rival_min=m, rival_from=rival_from, boost={t: b} if b != 1 else {}, safety=set())
            res = evaluate(rows, rule, t, args.llm_keep, args.llm_fix)
            res = {"보정 배수": b, "경쟁 기준": m, **res,
                   "추가 호출(%p)": (res["LLM 호출 비율"] - b0["LLM 호출 비율"]) * 100}
            results.append(res)

    keys = list(results[0])
    print(f"{'보정':>4} {'경쟁':>5} | {'모델':>6} {t[:4]+'재현':>8} {t[:4]+'정밀':>8} {'놓침→재확인':>10} | "
          f"{'LLM호출':>7} {'추가':>6} | {'예상 하이브리드':>12}")
    for r in sorted(results, key=lambda r: -r["예상 하이브리드"]):
        print(f"{r['보정 배수']:>4} {r['경쟁 기준']:>5} | {r['모델 정확도']:.3f} {r[f'{t} 재현율']:>8.3f} "
              f"{r[f'{t} 정밀도']:>8.3f} {r[f'{t} 놓침 중 재확인']:>10.1%} | {r['LLM 호출 비율']:>7.1%} "
              f"{r['추가 호출(%p)']:>+5.1f}p | {r['예상 하이브리드']:>12.3f}")

    out = Path(args.out) if args.out else Path(args.per_image).with_name("tune_routing.csv")
    with open(out, "w", newline="", encoding="utf-8-sig") as f:
        w = csv.DictWriter(f, fieldnames=keys); w.writeheader(); w.writerows(results)
    print(f"\n저장: {out}")
    print("고르는 법: '추가 호출'이 감당할 만한 범위(예: +5%p 이하)에서 '예상 하이브리드'와 투명PET 재현율이 높은 조합.")


if __name__ == "__main__":
    main()
