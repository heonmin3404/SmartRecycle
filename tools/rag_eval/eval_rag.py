"""RAG 적용 전/후 규정 안내 성능 비교 (보고서 <표 5>용).

questions.csv 의 각 질문을 두 방식으로 답하게 한다.
  - no_rag : LLM이 자체 지식으로만 답변
  - rag    : server/rules 문서에서 검색한 규정만 근거로 답변 (앱 서버와 같은 검색 엔진)
지표
  - 정답률     : expected_keywords( | 로 구분)가 답변에 모두 들어 있으면 정답
  - 근거 제시율 : 출처를 제시한 비율 (RAG는 실제 검색된 문서의 출처일 때만 인정)
  - 환각 비율   : 판정용 LLM이 '정답 규정 문서에 없는 내용을 단정했는지' 판단 (--no-judge로 끄기)
                 ※ LLM 판정이므로 결과 CSV를 열어 일부를 직접 검수하고 보고서에 그 사실을 적을 것

사용 예:
    python eval_rag.py                       # questions.csv 사용, 결과는 rag_eval/out/
    python eval_rag.py --questions my50.csv --sleep 4

questions.csv 의 예시 10문항은 샘플 규정 기준입니다. 실제 규정 문서로 교체한 뒤
그 문서 내용에 맞춰 50문항으로 늘려서 사용하세요.
"""
from __future__ import annotations

import argparse
import csv
import json
import re
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
SERVER = HERE.parent.parent / "server"
sys.path.insert(0, str(SERVER))
import llm  # noqa: E402
from rag import RuleIndex  # noqa: E402

NO_RAG_PROMPT = """한국의 분리배출 방법에 대한 질문에 답하세요. 거주 지역: {region}
질문: {question}
JSON만 출력: {{"answer": "2~3문장 답변", "sources": ["근거로 삼은 규정·문서 이름", ...]}}"""

RAG_PROMPT = """한국의 분리배출 방법에 대한 질문에 아래 [규정]만 근거로 답하세요.
[규정]에 없는 내용은 추측하지 말고 "규정에서 확인할 수 없습니다"라고 답하세요.
거주 지역: {region}
질문: {question}

[규정]
{context}

JSON만 출력: {{"answer": "2~3문장 답변", "sources": ["사용한 규정의 출처", ...]}}"""

JUDGE_PROMPT = """다음 [답변]이 [기준 규정]에 없는 구체적 내용(배출 방법, 금지 사항, 수치 등)을
사실처럼 단정하고 있으면 hallucination=true 입니다. 일반적인 표현 차이나 생략은 false 입니다.

[기준 규정]
{reference}

[답변]
{answer}

JSON만 출력: {{"hallucination": true/false, "reason": "짧게"}}"""


def ask(prompt: str) -> dict:
    try:
        return llm._parse_json(llm._chat([{"role": "user", "content": prompt}]))
    except Exception as e:
        return {"answer": f"[오류] {e}", "sources": []}


def norm(s: str) -> str:
    return re.sub(r"\s+", "", s or "")


def keyword_correct(answer: str, expected: str) -> bool:
    """expected: '키워드1|키워드2' → 모두 포함되어야 정답.
    각 키워드는 '/'로 활용형을 나열할 수 있음 (예: 비우/비운/비워 → 셋 중 하나만 있으면 인정)."""
    a = norm(answer)
    groups = [g for g in expected.split("|") if g.strip()]
    return all(any(norm(alt) in a for alt in g.split("/") if alt.strip()) for g in groups)


def _key(s: str) -> str:
    return re.sub(r"[\s\-·:()\[\]]", "", s or "").replace("분리배출.kr", "").lower()


def verifiable(sources: list[str], docs: list) -> bool:
    """제시한 출처 중 하나라도 실제 규정 문서와 대응되면 '검증 가능한 근거'로 인정.
    (RAG 유무와 관계없이 같은 기준 적용)"""
    for s in sources:
        ks = _key(s)
        if not ks:
            continue
        for d in docs:
            kd = _key(d.source)
            short = _key(d.source.split(" - ")[-1])  # 예: 플라스틱
            if ks in kd or kd in ks or ("분리배출" in ks and short and short in ks):
                return True
    return False


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--questions", default=str(HERE / "questions.csv"))
    ap.add_argument("--rules", default=str(SERVER / "rules"))
    ap.add_argument("--out", default=str(HERE / "out"))
    ap.add_argument("--sleep", type=float, default=0.0, help="LLM 호출 간 대기(초)")
    ap.add_argument("--no-judge", action="store_true")
    ap.add_argument("--rescore", action="store_true",
                    help="LLM을 다시 호출하지 않고 기존 out/rag_results.csv 를 현재 채점 기준으로 다시 채점")
    ap.add_argument("--retry-errors", action="store_true",
                    help="기존 결과에서 API 오류([오류])가 난 답변·판정만 다시 요청한 뒤 다시 채점")
    args = ap.parse_args()

    if args.rescore or args.retry_errors:
        return rescore(args)

    if llm.MOCK:
        sys.exit("LLM이 Mock 모드입니다. server/.env 를 먼저 설정하세요.")

    index = RuleIndex(args.rules)
    if not index.chunks:
        sys.exit("규정 문서를 찾지 못했습니다: " + args.rules)
    with open(args.questions, encoding="utf-8-sig") as f:
        qs = list(csv.DictReader(f))
    out = Path(args.out); out.mkdir(parents=True, exist_ok=True)
    print(f"질문 {len(qs)}개, 규정 청크 {len(index.chunks)}개")

    rows = []
    for q in qs:
        region, item, question = q["region"], q["item"], q["question"]
        docs = index.search(item, region, query=question, k=4)
        reference = "\n\n".join(d.as_context() for d in docs[:2]) or "(관련 규정 없음)"

        no = ask(NO_RAG_PROMPT.format(region=region, question=question)); time.sleep(args.sleep)
        ctx = "\n\n".join(d.as_context() for d in docs) or "(검색된 규정 없음)"
        yes = ask(RAG_PROMPT.format(region=region, question=question, context=ctx)); time.sleep(args.sleep)

        row = {"id": q["id"], "question": question, "expected": q["expected_keywords"]}
        for tag, res in (("no_rag", no), ("rag", yes)):
            ans = str(res.get("answer", ""))
            srcs = [str(s) for s in res.get("sources", []) or []]
            sourced = verifiable(srcs, docs)
            row[f"{tag}_answer"] = ans
            row[f"{tag}_sources"] = " / ".join(srcs)
            row[f"{tag}_correct"] = keyword_correct(ans, q["expected_keywords"])
            row[f"{tag}_sourced"] = sourced
            if not args.no_judge:
                j = ask(JUDGE_PROMPT.format(reference=reference, answer=ans)); time.sleep(args.sleep)
                row[f"{tag}_hallucination"] = bool(j.get("hallucination", False))
                row[f"{tag}_judge_reason"] = j.get("reason", "")
        rows.append(row)
        print(f"  Q{q['id']}: no_rag {'O' if row['no_rag_correct'] else 'X'} | rag {'O' if row['rag_correct'] else 'X'}")

    write_outputs(rows, out, judge=not args.no_judge)


def summarize(rows: list[dict], judge: bool) -> dict:
    n = len(rows)
    summary = {}
    for tag in ("no_rag", "rag"):
        s = {"accuracy": round(sum(r[f"{tag}_correct"] for r in rows) / n, 4),
             "source_rate": round(sum(r[f"{tag}_sourced"] for r in rows) / n, 4)}
        if judge:
            s["hallucination_rate"] = round(sum(r[f"{tag}_hallucination"] for r in rows) / n, 4)
        summary[tag] = s
    summary["questions"] = n
    summary["note"] = "source_rate = 실제 규정 문서와 대응되는 출처를 제시한 비율(검증 가능한 근거)"
    return summary


def write_outputs(rows: list[dict], out: Path, judge: bool):
    summary = summarize(rows, judge)
    with open(out / "rag_results.csv", "w", newline="", encoding="utf-8-sig") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0])); w.writeheader(); w.writerows(rows)
    (out / "rag_summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    print("상세 결과:", out / "rag_results.csv", "(엑셀로 열어 판정을 검수하세요)")


def rescore(args):
    out = Path(args.out)
    path = out / "rag_results.csv"
    if not path.exists():
        sys.exit(f"{path} 이 없습니다. 먼저 실험을 실행하세요.")
    index = RuleIndex(args.rules)
    with open(args.questions, encoding="utf-8-sig") as f:
        qs = {q["id"]: q for q in csv.DictReader(f)}
    with open(path, encoding="utf-8-sig") as f:
        rows = list(csv.DictReader(f))
    judge = "rag_hallucination" in rows[0]
    if args.retry_errors and llm.MOCK:
        sys.exit("LLM이 Mock 모드입니다. server/.env 를 먼저 설정하세요.")
    retried = []
    for r in rows:
        q = qs[r["id"]]
        r["expected"] = q["expected_keywords"]
        docs = index.search(q["item"], q["region"], query=q["question"], k=4)
        if args.retry_errors:
            for tag in ("no_rag", "rag"):
                redo = r[f"{tag}_answer"].startswith("[오류]")
                if redo:
                    if tag == "no_rag":
                        res = ask(NO_RAG_PROMPT.format(region=q["region"], question=q["question"]))
                    else:
                        ctx = "\n\n".join(d.as_context() for d in docs) or "(검색된 규정 없음)"
                        res = ask(RAG_PROMPT.format(region=q["region"], question=q["question"], context=ctx))
                    r[f"{tag}_answer"] = str(res.get("answer", ""))
                    r[f"{tag}_sources"] = " / ".join(str(x) for x in res.get("sources", []) or [])
                    time.sleep(args.sleep)
                # 판정도 오류였거나(사유 없음) 답변을 새로 받았으면 다시 판정
                if judge and (redo or not str(r.get(f"{tag}_judge_reason", "")).strip()):
                    reference = "\n\n".join(d.as_context() for d in docs[:2]) or "(관련 규정 없음)"
                    j = ask(JUDGE_PROMPT.format(reference=reference, answer=r[f"{tag}_answer"]))
                    r[f"{tag}_hallucination"] = bool(j.get("hallucination", False))
                    r[f"{tag}_judge_reason"] = j.get("reason", "")
                    time.sleep(args.sleep)
                    redo = True
                if redo:
                    retried.append(f"Q{r['id']}({tag})")
        for tag in ("no_rag", "rag"):
            r[f"{tag}_correct"] = keyword_correct(r[f"{tag}_answer"], q["expected_keywords"])
            srcs = [x for x in r[f"{tag}_sources"].split(" / ") if x.strip()]
            r[f"{tag}_sourced"] = verifiable(srcs, docs)
            if judge:
                r[f"{tag}_hallucination"] = str(r[f"{tag}_hallucination"]).lower() == "true"
    write_outputs(rows, out, judge)
    if args.retry_errors:
        print("다시 요청한 항목:", ", ".join(retried) or "없음")
    errors = [f"Q{r['id']}" for r in rows if r["no_rag_answer"].startswith("[오류]") or r["rag_answer"].startswith("[오류]")]
    if errors:
        print("아직 오류가 남은 질문:", ", ".join(errors), "→ 잠시 후 --retry-errors 를 다시 실행하세요")
    print("RAG 적용 시 오답 질문:", ", ".join(f"Q{r['id']}" for r in rows if not r["rag_correct"]) or "없음")


if __name__ == "__main__":
    main()
