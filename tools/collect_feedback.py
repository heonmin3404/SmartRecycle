"""앱에서 사용자가 확인한 결과(사진 + 재질)를 모아 재학습용 폴더로 내보낸다.

사용 예 (tools 폴더에서):
    python collect_feedback.py                    # 기본: 사용자가 확인한 것만 → my_photos_feedback/
    python collect_feedback.py --include-llm      # + 사용자 확인 없는 LLM 수정 결과도 (확신도 ≥ --min-llm-conf)

라벨 출처 (우선순위 순)
  1) '아니오 (정답 선택)'에서 사용자가 고른 정답 (feedback.jsonl)
  2) '결과가 정확한가요? → 예'로 사용자가 확인한 결과 (confirmed.jsonl)
  3) (--include-llm) 사용자 확인은 없지만 LLM이 모델 판별을 바로잡은 결과
결과 폴더 구조는 build_dataset.py --extra 형식 (paper/ pet/ plastic/ vinyl/ can/ glass/ general/ styrofoam/)이므로
압축해서 Drive에 my_photos.zip 으로 올리거나 기존 my_photos 에 합쳐 재학습하면 된다.

주의: LLM 라벨도 틀릴 수 있으니 내보낸 사진을 한 번 훑어보고 잘못 분류된 것은 지우거나 옮길 것.
     시험용(my_test)과 겹치는 사진은 넣지 말 것.
"""
import argparse
import csv
import json
import shutil
from collections import Counter
from pathlib import Path

EN = {"종이": "paper", "투명PET": "pet", "플라스틱": "plastic", "비닐": "vinyl", "캔·고철": "can", "유리병": "glass", "일반": "general", "스티로폼": "styrofoam"}


def read_jsonl(p: Path) -> list[dict]:
    if not p.exists():
        return []
    return [json.loads(l) for l in p.read_text(encoding="utf-8").splitlines() if l.strip()]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--data", default=str(Path(__file__).resolve().parent.parent / "server" / "data"))
    ap.add_argument("--out", default="my_photos_feedback")
    ap.add_argument("--min-llm-conf", type=float, default=0.8)
    ap.add_argument("--include-llm", action="store_true", help="사용자 확인이 없는 LLM 수정 결과도 포함")
    args = ap.parse_args()

    data, out = Path(args.data), Path(args.out)
    reqs = {r["id"]: r for r in read_jsonl(data / "requests.jsonl")}
    fbs = {f["request_id"]: f for f in read_jsonl(data / "feedback.jsonl") if f.get("request_id")}
    print(f"요청 기록 {len(reqs)}건, 정답 선택 {len(fbs)}건")

    confs = {c["request_id"]: c for c in read_jsonl(data / "confirmed.jsonl") if c.get("request_id")}
    print(f"사용자 확인(예) {len(confs)}건")

    picked, reasons = {}, Counter()
    for rid, f in fbs.items():  # 1) 사용자가 고른 정답
        if f.get("correct") in EN:
            picked[rid] = (f["correct"], "사용자 정답 선택")
    for rid, c in confs.items():  # 2) 사용자가 '정확함'으로 확인
        if rid not in picked and c.get("label") in EN:
            picked[rid] = (c["label"], "사용자 확인")
    if args.include_llm:
        for rid, r in reqs.items():  # 2) LLM이 모델 판별을 바로잡은 경우
            if rid in picked or not r.get("used_llm"):
                continue
            final, local = r.get("final_label"), r.get("local_label")
            conf = r.get("llm_conf")
            if final in EN and final != local and (conf is None or conf >= args.min_llm_conf):
                picked[rid] = (final, "LLM 재판독" + (" (사용자 요청)" if r.get("forced") else ""))

    rows = []
    for rid, (label, why) in picked.items():
        src = data / "uploads" / f"{rid}.jpg"
        if not src.exists():
            continue
        dst = out / EN[label] / f"fb_{rid}.jpg"
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
        r = reqs.get(rid, {})
        orig = reqs.get(r.get("source_request_id"), {}) if r.get("manual") else {}  # 직접 입력이면 원래 사진의 판독 기록
        if r.get("manual"):
            why += " (직접 입력)"
        rows.append({"id": rid, "label": label, "reason": why,
                     "model_said": r.get("local_label") or orig.get("local_label"),
                     "model_conf": r.get("confidence") or orig.get("confidence"),
                     "llm_said": orig.get("final_label") if r.get("manual") else r.get("final_label"),
                     "llm_conf": r.get("llm_conf") or orig.get("llm_conf"), "item": r.get("item")})
        reasons[why] += 1

    if rows:
        out.mkdir(parents=True, exist_ok=True)
        with open(out / "collected.csv", "w", newline="", encoding="utf-8-sig") as fp:
            w = csv.DictWriter(fp, fieldnames=list(rows[0])); w.writeheader(); w.writerows(rows)
    by_cls = Counter(r["label"] for r in rows)
    print(f"내보낸 사진 {len(rows)}장 → {out.resolve()}")
    print("  출처: " + ", ".join(f"{k} {v}" for k, v in reasons.items()))
    print("  클래스: " + ", ".join(f"{k} {v}" for k, v in by_cls.items()))
    if rows:
        print("  목록: collected.csv (모델이 무엇으로 착각했는지 함께 기록)")


if __name__ == "__main__":
    main()
