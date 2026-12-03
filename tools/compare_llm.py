"""LLM 모델·사고 수준(reasoning)별 재판독 정확도와 응답 시간 비교.

하이브리드 테스트(eval_hybrid.py)의 per_image.csv에서 'LLM이 다시 확인하는 사진'만 골라,
같은 사진 세트를 여러 설정으로 재판독시켜 비교한다. 앱 모델 결과는 그대로 쓰므로 LLM 호출만 든다.

사용 예 (tools 폴더에서, server/.env의 API 키 사용). exp4 하이브리드 테스트를 끝낸 뒤 그 결과로 비교:
    python compare_llm.py --per-image eval_exp4/per_image.csv --cache eval_exp4/llm_cache.jsonl ^
        --configs "gemini-3.1-flash-lite|low" "gemini-3.1-flash-lite|medium" "gemini-3.1-flash-lite|high" ^
        --n 100 --out compare_out
  (low는 하이브리드 테스트 때 저장된 답을 그대로 쓰므로 호출 0회)

- 설정 형식: "모델이름|사고수준" (사고 수준을 비우면 서버 기본값 없이 호출: "gemma-4-26b-it|")
- 같은 --seed와 --n이면 항상 같은 사진을 고르므로, 중간에 끊겨도 다시 실행하면 이어서 진행
- LLM 답은 eval_hybrid.py와 같은 캐시 형식(모델·사고 수준 포함)으로 저장 → 이미 있는 답은 다시 요청하지 않음
- 한 설정이 하루 한도(429)에 걸리면 그 설정만 멈추고 다음 설정으로 넘어감 (한도는 모델마다 따로)
"""
from __future__ import annotations

import argparse
import csv
import hashlib
import json
import random
import statistics
import sys
import time
from pathlib import Path

from PIL import Image

from common import LABELS
from eval_hybrid import jpeg_like_app

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "server"))
import llm  # noqa: E402


def load_rows(path: str) -> list[dict]:
    with open(path, encoding="utf-8-sig") as f:
        rows = list(csv.DictReader(f))
    for r in rows:
        r["true"], r["model_pred"], r["conf"] = int(r["true"]), int(r["model_pred"]), float(r["conf"])
    return rows


def pick_sample(routed: list[dict], n: int, seed: int) -> list[dict]:
    """정답 재질 비율을 유지하며 n장 추출 (같은 seed면 항상 같은 사진)"""
    if n <= 0 or n >= len(routed):
        return sorted(routed, key=lambda r: r["path"])
    rng = random.Random(seed)
    by: dict[int, list] = {}
    for r in sorted(routed, key=lambda r: r["path"]):
        by.setdefault(r["true"], []).append(r)
    out = []
    for _, lst in sorted(by.items()):
        rng.shuffle(lst)
        out += lst[:max(1, round(len(lst) * n / len(routed)))]
    return out


def load_cache(path: Path, legacy_tag: str | None, prompt_ver: str) -> dict[tuple[str, str], dict]:
    cache = {}
    if path.exists():
        for line in path.read_text(encoding="utf-8").splitlines():
            if not line.strip():
                continue
            r = json.loads(line)
            if r.get("label") == "오류":
                continue
            tag = r.get("llm") or legacy_tag  # 모델 정보 없는 예전 캐시는 --legacy-cache-model 설정의 답으로 간주
            if r.get("prompt", prompt_ver) != prompt_ver:
                continue  # 판독 지시문이 다른 때의 답은 비교에서 제외
            if tag:
                cache[(tag, r["path"])] = r
    return cache


def call(img_path: str, hint: str, conf: float, sleep: float) -> tuple[dict | None, str | None]:
    """재판독 1회. (결과, 오류 종류). 503·시간 초과는 잠시 후 재시도, 429는 바로 반환"""
    payload = jpeg_like_app(Image.open(img_path))
    kind, hit_429 = None, False
    for wait in (0, 10, 20):
        if wait:
            time.sleep(wait)
        t0 = time.perf_counter()
        try:
            res = llm.reclassify(payload, hint, conf)
            if sleep:
                time.sleep(sleep)
            return {"label": res.get("label"), "ms": (time.perf_counter() - t0) * 1000}, None
        except Exception as e:  # noqa: BLE001
            kind = llm.error_kind(e)
            print(f"    오류 [{kind}]: {str(e)[:80]}")
            if "429" in str(e):
                if hit_429:  # 1분 기다려도 계속 429 → 하루 한도로 보고 이 설정 중단
                    return None, "quota"
                hit_429 = True
                print("    분당 한도일 수 있어 60초 기다린 뒤 다시 시도합니다.")
                time.sleep(60)
    return None, kind


def summarize(tag: str, sample: list[dict], answers: dict[str, dict], all_rows: list[dict],
              routed_paths: set[str], new_calls: int, stopped: str | None) -> dict:
    done = [r for r in sample if r["path"] in answers]
    ms = [answers[r["path"]]["ms"] for r in done]
    correct = sum(answers[r["path"]]["label"] == LABELS[r["true"]] for r in done)
    bad_format = sum(answers[r["path"]]["label"] not in LABELS for r in done)
    model_correct = sum(r["model_pred"] == r["true"] for r in done)
    # 전체 테스트셋 하이브리드 정확도 추정: LLM을 타지 않는 사진은 실제 결과, 타는 사진은 표본 정확도로 환산
    out = {
        "설정": tag, "표본": len(sample), "완료": len(done), "새로 호출": new_calls,
        "LLM 정확도": round(correct / len(done), 4) if done else None,
        "같은 사진 앱 모델만": round(model_correct / len(done), 4) if done else None,
        "형식 오류": bad_format,
        "평균 ms": round(statistics.mean(ms)) if ms else None,
        "중앙값 ms": round(statistics.median(ms)) if ms else None,
        "90% 지점 ms": round(sorted(ms)[int(len(ms) * 0.9) - 1]) if len(ms) >= 10 else None,
        "중단 사유": stopped or "",
    }
    if done:
        not_routed = [r for r in all_rows if r["path"] not in routed_paths]
        est = (sum(r["model_pred"] == r["true"] for r in not_routed)
               + len(routed_paths) * correct / len(done)) / len(all_rows)
        out["추정 하이브리드 정확도"] = round(est, 4)
    return out


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--per-image", required=True, help="eval_hybrid.py 결과의 per_image.csv (기준값·TTA 설정이 같은 실행)")
    ap.add_argument("--configs", nargs="+", required=True, help='"모델|사고수준" 목록')
    ap.add_argument("--threshold", type=float, default=0.95)
    ap.add_argument("--always-verify", default="일반")
    ap.add_argument("--n", type=int, default=100, help="비교할 사진 수 (LLM을 타는 사진 중에서). 0이면 전부")
    ap.add_argument("--seed", type=int, default=42)
    ap.add_argument("--cache", default="compare_out/llm_cache.jsonl", help="LLM 답 캐시 (eval_hybrid.py와 공유 가능)")
    ap.add_argument("--legacy-cache-model", help="모델 정보 없는 예전 캐시를 만든 설정 (예: 'gemini-3.1-flash-lite|low')")
    ap.add_argument("--sleep", type=float, default=4.0, help="호출 사이 대기(초). 분당 한도(RPM) 대응")
    ap.add_argument("--out", default="compare_out")
    args = ap.parse_args()

    if llm.MOCK:
        sys.exit("LLM이 Mock 모드입니다. server/.env 의 API 키를 확인하세요.")
    verify = {LABELS.index(x.strip()) for x in args.always_verify.split(",") if x.strip() in LABELS}
    rows = load_rows(args.per_image)
    routed = [r for r in rows if r["conf"] < args.threshold or r["model_pred"] in verify]
    routed_paths = {r["path"] for r in routed}
    sample = pick_sample(routed, args.n, args.seed)
    print(f"테스트 {len(rows)}장 중 LLM이 다시 확인하는 사진 {len(routed)}장 → 비교 표본 {len(sample)}장")
    print(f"예상 호출 수: 설정당 최대 {len(sample)}회 (캐시에 있는 답은 제외, 한도는 모델마다 따로)\n")

    out = Path(args.out); out.mkdir(parents=True, exist_ok=True)
    cache_path = Path(args.cache); cache_path.parent.mkdir(parents=True, exist_ok=True)
    prompt_ver = hashlib.sha1(llm.RECLASSIFY_PROMPT.encode()).hexdigest()[:8]
    cache = load_cache(cache_path, args.legacy_cache_model, prompt_ver)
    results = []
    for cfg in args.configs:
        model, _, level = cfg.partition("|")
        tag = f"{model}|{level}"
        llm.MODEL, llm.REASONING = model, (level or None)
        llm._rate_limited_since[0] = None
        print(f"== {tag}")
        answers, new_calls, stopped = {}, 0, None
        for i, r in enumerate(sample, 1):
            hit = cache.get((tag, r["path"]))
            if hit is None:
                res, err = call(r["path"], LABELS[r["model_pred"]], r["conf"], args.sleep)
                new_calls += 1
                if res is None:
                    if err == "quota":
                        stopped = "하루/분당 한도(429)"
                        print(f"  한도에 걸려 이 설정은 여기서 멈춥니다 ({i - 1}/{len(sample)}). 한도 초기화 후 다시 실행하면 이어서 진행.")
                        break
                    continue
                hit = {"path": r["path"], "label": res["label"], "ms": res["ms"], "llm": tag, "prompt": prompt_ver}
                with cache_path.open("a", encoding="utf-8") as f:
                    f.write(json.dumps(hit, ensure_ascii=False) + "\n")
                cache[(tag, r["path"])] = hit
            answers[r["path"]] = hit
            if i % 20 == 0 or i == len(sample):
                print(f"  {i}/{len(sample)}")
        results.append(summarize(tag, sample, answers, rows, routed_paths, new_calls, stopped))

    with open(out / "compare.csv", "w", newline="", encoding="utf-8-sig") as f:
        keys = list(dict.fromkeys(k for r in results for k in r))
        w = csv.DictWriter(f, fieldnames=keys); w.writeheader(); w.writerows(results)
    (out / "compare.json").write_text(json.dumps({"per_image": args.per_image, "threshold": args.threshold,
                                                  "sample": len(sample), "seed": args.seed, "results": results},
                                                 ensure_ascii=False, indent=2), encoding="utf-8")
    print("\n설정                              완료  LLM정확도  앱모델만  추정하이브리드  평균ms  중앙값ms  90%지점ms  형식오류")
    for r in results:
        pct = lambda v: "-" if v is None else f"{v * 100:.1f}%"
        num = lambda v: "-" if v is None else str(v)
        print(f"{r['설정']:<32} {r['완료']:>4}  {pct(r['LLM 정확도']):>8}  {pct(r['같은 사진 앱 모델만']):>8}  "
              f"{pct(r.get('추정 하이브리드 정확도')):>12}  {num(r['평균 ms']):>6}  {num(r['중앙값 ms']):>7}  "
              f"{num(r['90% 지점 ms']):>8}  {r['형식 오류']:>6}  {r['중단 사유']}")
    print(f"\n저장: {out / 'compare.csv'}")


if __name__ == "__main__":
    main()
