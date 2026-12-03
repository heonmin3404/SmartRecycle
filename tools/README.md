# tools – 모델 학습 · 변환 · 성능 측정

| 파일 | 역할 | 보고서 대응 |
|---|---|---|
| `train.py` | MobileNetV3 재질(6)+오염(2) 학습 → 테스트 평가 → ONNX 변환 | 표 3, 그림 7(혼동행렬), 학습 곡선, 오염 판별 실험 |
| `eval_hybrid.py` | 모델 단독 / 하이브리드 / LLM 단독 비교, LLM 호출 비율, 기준값별 비교 | 표 4, 하이브리드 효율성 분석 |
| `rag_eval/eval_rag.py` | RAG 적용 전후 정답률·근거 제시율·환각 비율 | 표 5 |
| `export_onnx.py` | best.pth만 따로 변환할 때 | – |
| `common.py` | 클래스 순서·모델 구조·앱과 같은 전처리 (수정 시 앱과 맞출 것) | – |

## 1. 데이터 폴더 준비
품목 폴더 이름은 **영어 별칭 사용을 권장**합니다 (zip 압축·Colab에서 한글 폴더명이 깨지는 문제 방지).

```
dataset/
  paper/    clean/*.jpg  dirty/*.jpg     → 종이
  pet/      clean/  dirty/               → 투명PET
  plastic/  clean/  dirty/               → 플라스틱 (유색 페트병, 용기)
  styrofoam/                             → 스티로폼 (컵라면 용기, 완충재, 아이스박스) ※ exp4부터 플라스틱과 분리
  vinyl/                                 → 비닐 (과자봉지, 비닐봉지, 랩, 에어캡)
  can/      clean/  dirty/               → 캔·고철 (음료캔, 통조림캔, 냄비, 프라이팬 등 금속)
  glass/    clean/  dirty/               → 유리병
  general/  (하위 폴더 없이 이미지만 둬도 됨) → 일반
```
- `clean/dirty` 폴더가 없으면 그 이미지는 재질만 학습하고 오염 판별에서는 제외됩니다.
- 학습/검증/테스트(70/15/15) 분할은 스크립트가 자동으로 하고 `split.csv`로 저장합니다.

## 2. 학습 (Google Colab 무료 GPU 권장)
1. `dataset` 폴더를 zip으로 묶어 Google Drive에 올립니다. `tools` 폴더도 함께 올립니다.
2. Colab에서 **런타임 → 런타임 유형 변경 → T4 GPU** 선택 후 아래 셀 실행:
```python
from google.colab import drive; drive.mount('/content/drive')
!cp -r /content/drive/MyDrive/tools /content/tools
!unzip -q /content/drive/MyDrive/dataset.zip -d /content/
%cd /content/tools
!pip install -q onnx onnxruntime
!python train.py --data /content/dataset --out /content/drive/MyDrive/runs/exp1 --epochs 30
```
3. 끝나면 Drive의 `runs/exp1/`에 결과가 저장됩니다. 3,000장 기준 T4 GPU에서 대략 수십 분 정도 걸립니다.

PC에서 실행해도 되지만 GPU가 없으면 매우 느립니다:
`pip install -r requirements.txt` 후 `python train.py --data dataset --out runs/exp1 --workers 0`
(Windows에서는 `--workers 0` 권장)

## 3. 앱에 모델 넣기
`runs/exp1/trash_mnv3.onnx`와 `labels.txt`를
`android/app/src/main/assets/`에 복사 → Android Studio에서 ▶ Run.
결과 화면의 판독 정보에서 **[Mock 모델] 표시가 사라지면** 적용된 것입니다.

## 4. 하이브리드 성능 측정 (PC, server/.env 설정 필요)
```bash
cd tools
python eval_hybrid.py --onnx runs/exp1/trash_mnv3.onnx --split runs/exp1/split.csv --llm all --sleep 4 --out eval_out
```
- `--llm all`: 모든 테스트 이미지에 LLM도 호출 → LLM 단독 성능 + 기준값 0.50~0.95 비교표(`threshold_sweep.csv`)
- `--llm low`: 기준값 미만만 호출 (실제 앱 동작과 동일, 호출 수 적음)
- `--sleep 4`: 무료 API 속도 제한 대응. 중간에 끊겨도 다시 실행하면 `llm_cache.jsonl`에서 이어 갑니다.
- `split.csv`의 이미지 경로는 학습한 환경 기준입니다. Colab에서 학습했다면 PC에서는
  `--data 테스트이미지폴더`로 실행하세요.

## 5. RAG 효과 측정
```bash
cd tools/rag_eval
python eval_rag.py --sleep 4
```
- `questions.csv`의 10문항은 **샘플 규정 기준 예시**입니다. 실제 규정 문서로 교체한 뒤, 그 문서 내용에 맞춰
  질문과 정답 키워드(`|`로 구분)를 50문항으로 늘리세요.
- 환각 판정은 LLM이 하므로 `out/rag_results.csv`를 엑셀로 열어 일부를 직접 확인하고,
  보고서에 "LLM 판정 + 수동 검수"라고 적는 것이 정확합니다.
