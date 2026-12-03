"""하이브리드 구조 성능 측정 (보고서 <표 4>, 하이브리드 분석 항목용).

테스트 이미지마다
  1) ONNX 모델(앱과 동일한 전처리)로 판독 → 재질, 신뢰도, 추론 시간
  2) 신뢰도 < 기준값이면 멀티모달 LLM 재판단 (server/llm.py 그대로 사용)
을 수행하고 아래 지표를 계산한다.
  - 모델 단독 / 하이브리드 / (옵션) LLM 단독 : Top-1 정확도, Macro-F1
  - LLM 호출 비율, 평균 처리 시간
  - (--llm all) 기준값 0.50~0.95 별 정확도·호출 비율 표 → 기준값 보정 근거

사용 예:
    # train.py가 만든 split.csv의 테스트셋으로 평가 (LLM은 신뢰도 낮은 것만 호출)
    python eval_hybrid.py --onnx runs/exp1/trash_mnv3.onnx --split runs/exp1/split.csv

    # 모든 이미지에 LLM도 호출 → LLM 단독 성능 + 기준값별 비교표까지
    python eval_hybrid.py --onnx runs/exp1/trash_mnv3.onnx --split runs/exp1/split.csv --llm all --sleep 4

LLM 키는 server/.env 를 그대로 사용한다. 결과는 --out 폴더에 저장되며,
LLM 응답은 llm_cache.jsonl 에 저장되어 중간에 끊겨도 다시 실행하면 이어서 진행한다.
"""
from __future__ import annotations

import argparse
import hashlib
import csv
import io
import json
import sys
import time
from pathlib import Path

import numpy as np
import onnxruntime as ort
from PIL import Image
from sklearn.metrics import accuracy_score, f1_score

from common import LABELS, preprocess_like_app, scan_dataset, softmax

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "server"))
import llm  # noqa: E402
from routing import Rule  # noqa: E402  (서버와 같은 하이브리드 분기 규칙)


def load_items(args):
    if args.split:
        with open(args.split, encoding="utf-8") as f:
            return [(r["path"], int(r["material"])) for r in csv.DictReader(f) if r["split"] == args.subset]
    return [(p, y) for p, y, _ in scan_dataset(args.data)]


def jpeg_like_app(img: Image.Image) -> bytes:
    img = img.convert("RGB")
    img.thumbnail((1024, 1024))
    buf = io.BytesIO()
    img.save(buf, "JPEG", quality=85)
    return buf.getvalue()


def metrics(y_true, y_pred):
    idx = list(range(len(LABELS)))
    yp = [p if p >= 0 else -1 for p in y_pred]  # -1 = 불확실 → 오답 처리
    return {
        "top1_accuracy": round(accuracy_score(y_true, yp), 4),
        "macro_f1": round(f1_score(y_true, yp, average="macro", labels=idx, zero_division=0), 4),
    }


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--onnx", required=True)
    src = ap.add_mutually_exclusive_group(required=True)
    src.add_argument("--split", help="train.py의 split.csv (test 행만 사용)")
    src.add_argument("--data", help="dataset 폴더 (전부 사용)")
    ap.add_argument("--threshold", type=float, default=0.95)
    ap.add_argument("--tta", action="store_true",
                    help="좌우 반전 판독을 평균 (앱 USE_TTA=true와 동일). 효과 확인용")
    ap.add_argument("--strict-hint", action="store_true",
                    help="TTA로 모델 1차 판독(LLM 힌트)이 바뀐 사진은 LLM을 새로 호출. 기본은 저장된 LLM 답 재사용(호출 0회)")
    ap.add_argument("--cache-only", action="store_true",
                    help="LLM을 절대 새로 호출하지 않음. 캐시에 없는 사진은 LLM 실패로 보고 지표에서 제외 (몇 초 안에 끝남)")
    ap.add_argument("--cache", help="LLM 캐시 파일 경로. 다른 --out 폴더로 실행해도 기존 LLM 답을 재사용 (기본: <out>/llm_cache.jsonl)")
    ap.add_argument("--always-verify", default="",
                    help="신뢰도와 관계없이 항상 LLM 재확인할 재질 (쉼표 구분, 서버 ALWAYS_VERIFY와 동일하게). 없으면 ''")
    ap.add_argument("--safety-check", default="일반",
                    help="안전 확인: LLM은 호출하되 재질은 모델 결과 유지 (배터리·전자제품 판별용, 서버 SAFETY_CHECK와 동일). 끄려면 ''")
    ap.add_argument("--rival-label", default="투명PET", help="경쟁 재질 규칙: 이 재질의 확률이 --rival-min 이상이면 재확인. 끄려면 ''")
    ap.add_argument("--rival-min", type=float, default=0.05)
    ap.add_argument("--rival-from", default="플라스틱,비닐,유리병", help="경쟁 재질 규칙을 적용할 1순위 재질")
    ap.add_argument("--boost", default="", help="재질 확률 보정 배수 (예: '투명PET:1.5'). 서버 LABEL_BOOST와 동일")
    ap.add_argument("--subset", choices=["test", "val"], default="test",
                    help="split.csv의 어느 부분으로 평가할지. 기준값을 고를 때는 val, 최종 보고는 test")
    ap.add_argument("--llm", choices=["none", "low", "all"], default="low",
                    help="none: LLM 미사용 / low: 기준 미만만 호출 / all: 전부 호출(비교표 생성)")
    ap.add_argument("--sleep", type=float, default=0.0, help="LLM 호출 간 대기(초), 무료 등급 속도 제한 대응")
    ap.add_argument("--out", default="eval_out")
    ap.add_argument("--max-images", type=int, default=0,
                    help="클래스 비율을 유지한 채 이 장수만 골라 측정 (API 한도 대응). 0이면 전체")
    ap.add_argument("--seed", type=int, default=42)
    ap.add_argument("--legacy-cache-model",
                    help="모델 정보 없이 저장된 예전 캐시를 만든 LLM 설정 (예: 'gemini-3.1-flash-lite|low'). "
                         "현재 LLM 설정과 같을 때만 예전 캐시를 재사용 (지정하지 않으면 재사용하지 않음)")
    args = ap.parse_args()

    if args.llm != "none" and llm.MOCK and not args.cache_only:
        sys.exit("LLM이 Mock 모드입니다. server/.env 를 설정하거나 --llm none 으로 실행하세요.")

    verify_idx = {LABELS.index(x.strip()) for x in args.always_verify.split(",") if x.strip() in LABELS}
    boost = {}
    for part in args.boost.split(","):
        k, _, v = part.partition(":")
        if k.strip() and v:
            boost[k.strip()] = float(v)
    rule_kw = dict(always={LABELS[i] for i in verify_idx}, rival_label=args.rival_label or None,
                   rival_min=args.rival_min if args.rival_label else 0.0,
                   rival_from={x.strip() for x in args.rival_from.split(",") if x.strip()}, boost=boost,
                   safety={x.strip() for x in args.safety_check.split(",") if x.strip()})
    rule = Rule(threshold=args.threshold, **rule_kw)
    print("분기 규칙:", rule.describe())
    out = Path(args.out); out.mkdir(parents=True, exist_ok=True)
    cache_path = Path(args.cache) if args.cache else out / "llm_cache.jsonl"
    cache = {}
    # LLM 답은 모델·사고 수준마다 다르므로 캐시에 함께 기록하고, 다른 설정의 답은 재사용하지 않음
    llm_tag = f"{llm.MODEL}|{llm.REASONING or ''}"
    prompt_ver = hashlib.sha1(llm.RECLASSIFY_PROMPT.encode()).hexdigest()[:8]  # 판독 지시문이 바뀌면 답도 달라짐
    other_model, legacy = 0, 0
    if cache_path.exists():
        lines = cache_path.read_text(encoding="utf-8").splitlines()
        kept = []  # 오류 기록만 뺀 원본 (다른 모델의 답도 파일에는 그대로 남김)
        for line in lines:
            r = json.loads(line)
            if r.get("label") == "오류":
                continue  # 예전 버전이 저장한 API 오류 기록은 버리고 다시 요청
            kept.append(r)
            if "llm" not in r:
                # 모델·지시문 정보를 저장하기 전의 캐시 (exp3: gemini-3.1-flash-lite, low, 7분류 지시문)
                # → --legacy-cache-model 로 현재 설정과 같다고 명시했을 때만 재사용
                legacy += 1
                if args.legacy_cache_model != llm_tag:
                    other_model += 1
                    continue
            elif r["llm"] != llm_tag or r.get("prompt", prompt_ver) != prompt_ver:
                other_model += 1
                continue
            cache[r["path"]] = r
        if other_model:
            print(f"[주의] 현재 LLM({llm_tag})과 다른 설정으로 만든 캐시 {other_model}건은 쓰지 않고 다시 요청합니다.")
        if legacy and args.legacy_cache_model != llm_tag:
            print(f"[주의] 모델 정보가 없는 예전 캐시 {legacy}건은 쓰지 않습니다. 같은 모델·같은 판독 지시문으로 만든 캐시가 "
                  f"확실할 때만 --legacy-cache-model \"{llm_tag}\" 를 붙이세요.")
        dropped = len(lines) - len(kept)
        if dropped:
            cache_path.write_text("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in kept),
                                  encoding="utf-8")
            print(f"이전 실행의 오류 기록 {dropped}건을 지우고 다시 요청합니다.")

    sess = ort.InferenceSession(args.onnx)
    inp = sess.get_inputs()[0].name
    items = load_items(args)
    if args.max_images and len(items) > args.max_images:
        # 클래스별 비율을 유지하며 무작위 추출 (같은 seed면 항상 같은 사진 → 이어서 측정 가능)
        import random
        rng = random.Random(args.seed)
        by_cls: dict[int, list] = {}
        for it in items:
            by_cls.setdefault(it[1], []).append(it)
        picked = []
        for y, lst in sorted(by_cls.items()):
            lst = sorted(lst)
            rng.shuffle(lst)
            picked += lst[:max(1, round(len(lst) * args.max_images / len(items)))]
        print(f"전체 {len(items)}장 중 {len(picked)}장을 클래스 비율대로 추출해 측정합니다.")
        items = picked
    print(f"테스트 이미지 {len(items)}장, 기준값 {args.threshold}, LLM 모드 {args.llm}, LLM {llm_tag}")

    rows = []
    for i, (path, y) in enumerate(items, 1):
        img = Image.open(path)
        x = preprocess_like_app(img)
        t0 = time.perf_counter()
        outs = sess.run(None, {inp: x})
        model_ms = (time.perf_counter() - t0) * 1000
        prob = softmax(outs[0][0])
        plain_pred = int(prob.argmax())
        if args.tta:
            x_flip = np.ascontiguousarray(x[:, :, :, ::-1])
            t2 = time.perf_counter()
            prob = (prob + softmax(sess.run(None, {inp: x_flip})[0][0])) / 2
            model_ms += (time.perf_counter() - t2) * 1000
        probs = {LABELS[k]: float(prob[k]) for k in range(len(LABELS))}
        lab, conf, reason = rule.decide(LABELS[int(prob.argmax())], float(prob.max()), probs)
        pred = LABELS.index(lab)  # 보정(boost) 후 1순위 = 앱이 보여 주는 1차 판독
        # LLM에는 모델 판독(힌트)이 함께 전달되므로, TTA로 힌트가 바뀐 사진만 별도 키로 다시 요청
        ckey = path if (pred == plain_pred or not args.strict_hint) else f"{path}::hint={LABELS[pred]}"

        need_llm = args.llm == "all" or (args.llm == "low" and reason is not None)
        llm_pred, llm_ms, llm_failed = None, None, False
        if need_llm:
            if ckey in cache:
                r = cache[ckey]
            elif args.cache_only:
                r = None
            else:
                r = None
                payload = jpeg_like_app(img)
                for attempt, wait in enumerate((0, 10, 20)):  # 서버 혼잡(503)·시간 초과는 잠시 후 재시도
                    if wait:
                        time.sleep(wait)
                    t1 = time.perf_counter()
                    try:
                        res = llm.reclassify(payload, LABELS[pred], conf)
                        r = {"path": ckey, "label": res.get("label"), "ms": (time.perf_counter() - t1) * 1000,
                             "llm": llm_tag, "prompt": prompt_ver}
                        break
                    except Exception as e:
                        print(f"  LLM 오류 ({attempt + 1}/3): {str(e)[:60]}")
                if r is not None:  # 성공한 결과만 저장 (오류는 다음 실행 때 다시 요청)
                    with cache_path.open("a", encoding="utf-8") as f:
                        f.write(json.dumps(r, ensure_ascii=False) + "\n")
                    cache[ckey] = r
                if args.sleep:
                    time.sleep(args.sleep)
            if r is None:
                llm_pred, llm_ms, llm_failed = None, None, True
            else:
                llm_pred = LABELS.index(r["label"]) if r["label"] in LABELS else -1
                llm_ms, llm_failed = r["ms"], False

        rows.append({"path": path, "true": y, "model_pred": pred, "conf": round(conf, 4), "route": reason or "",
                     "probs": json.dumps({k: round(v, 5) for k, v in probs.items()}, ensure_ascii=False),
                     "model_ms": round(model_ms, 2), "llm_pred": llm_pred,
                     "llm_ms": None if llm_ms is None else round(llm_ms, 1), "llm_failed": llm_failed})
        if i % 20 == 0 or i == len(items):
            print(f"  {i}/{len(items)}")

    failed = [r for r in rows if r["llm_failed"]]
    if failed:
        print(f"\n[주의] LLM 요청이 끝까지 실패한 사진 {len(failed)}장은 하이브리드·LLM 지표에서 제외합니다."
              f" 잠시 후 같은 명령을 다시 실행하면 이 사진들만 다시 요청합니다.")
    all_rows = rows
    if args.llm != "none":
        rows = [r for r in rows if not r["llm_failed"]]
    y_true = [r["true"] for r in rows]

    rules_by_th: dict[float, Rule] = {}

    def routed(r, th):
        """기준값 th에서 이 사진을 LLM으로 보내는지 (서버와 같은 규칙)"""
        rl = rules_by_th.setdefault(th, Rule(threshold=th, **rule_kw))
        return rl.decide(LABELS[r["model_pred"]], r["conf"], json.loads(r["probs"]))[2]

    def hybrid(th):
        preds, times, calls = [], [], 0
        for r in rows:
            reason = routed(r, th)
            if reason is None or r["llm_pred"] is None:
                preds.append(r["model_pred"]); times.append(r["model_ms"])
            elif reason == "safety":  # LLM은 호출하지만 재질은 모델 결과 유지 (test 세트에는 배터리·전자제품 없음)
                preds.append(r["model_pred"]); times.append(r["model_ms"] + r["llm_ms"]); calls += 1
            else:
                preds.append(r["llm_pred"]); times.append(r["model_ms"] + r["llm_ms"]); calls += 1
        return preds, calls / len(rows), float(np.mean(times))

    summary = {"tta": args.tta, "llm_answers_reused": not args.strict_hint, "images": len(rows), "sampled_from": args.max_images or None, "llm_failed_excluded": len(failed), "threshold": args.threshold, "llm_mode": args.llm,
               "always_verify": sorted(LABELS[i] for i in verify_idx), "routing": rule.describe(), "subset": args.subset,
               "model_only": {**metrics(y_true, [r["model_pred"] for r in rows]),
                              "avg_ms": round(float(np.mean([r["model_ms"] for r in rows])), 2)}}
    if args.llm != "none":
        preds, ratio, avg = hybrid(args.threshold)
        summary["hybrid"] = {**metrics(y_true, preds), "llm_call_ratio": round(ratio, 4),
                             "avg_ms": round(avg, 1)}
    if args.llm == "all":
        summary["llm_only"] = {**metrics(y_true, [r["llm_pred"] for r in rows]),
                               "avg_ms": round(float(np.mean([r["llm_ms"] for r in rows])), 1)}
        sweep = []
        for th in [*np.arange(0.50, 0.96, 0.05), 0.97, 0.99]:
            preds, ratio, avg = hybrid(th)
            sweep.append({"threshold": round(float(th), 2), **metrics(y_true, preds),
                          "llm_call_ratio": round(ratio, 4), "avg_ms": round(avg, 1)})
        summary["threshold_sweep"] = sweep
        with open(out / "threshold_sweep.csv", "w", newline="", encoding="utf-8-sig") as f:
            w = csv.DictWriter(f, fieldnames=list(sweep[0])); w.writeheader(); w.writerows(sweep)

    if args.llm == "all" and len(rows) >= 100:
        # 기준값을 테스트 사진으로 고르면 결과가 부풀려지므로, 절반으로 고르고 나머지 절반으로 확인
        grid = [round(float(t), 2) for t in [*np.arange(0.50, 0.96, 0.05), 0.97, 0.99]]
        half = {0: [], 1: []}
        for r in rows:
            half[int(hashlib.md5(r["path"].encode()).hexdigest(), 16) % 2].append(r)
        def acc_on(rs, th):
            ok = 0
            for r in rs:
                use_llm = routed(r, th) not in (None, "safety") and r["llm_pred"] is not None
                ok += (r["llm_pred"] if use_llm else r["model_pred"]) == r["true"]
            return ok / len(rs)
        check = []
        for a, b in ((0, 1), (1, 0)):
            best = max(grid, key=lambda t: (acc_on(half[a], t), -t))
            check.append({"choose_on": f"half{a}", "best_threshold": best,
                          "acc_on_other_half": round(acc_on(half[b], best), 4),
                          "model_only_other_half": round(sum(r["model_pred"] == r["true"] for r in half[b]) / len(half[b]), 4)})
        summary["holdout_check"] = check

    with open(out / "per_image.csv", "w", newline="", encoding="utf-8-sig") as f:
        w = csv.DictWriter(f, fieldnames=list(all_rows[0])); w.writeheader(); w.writerows(all_rows)
    (out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps({k: v for k, v in summary.items() if k not in ("threshold_sweep", "holdout_check")}, ensure_ascii=False, indent=2))
    for c in summary.get("holdout_check", []):
        print(f"[절반 검증] {c['choose_on']}에서 고른 기준값 {c['best_threshold']:.2f} → 나머지 절반 정확도 "
              f"{c['acc_on_other_half']:.3f} (모델만 {c['model_only_other_half']:.3f})")
    if "threshold_sweep" in summary:
        print("\n기준값  정확도  Macro-F1  LLM호출  평균ms")
        for s in summary["threshold_sweep"]:
            print(f"{s['threshold']:.2f}   {s['top1_accuracy']:.3f}   {s['macro_f1']:.3f}    "
                  f"{s['llm_call_ratio']:.1%}   {s['avg_ms']:.0f}")


if __name__ == "__main__":
    main()
