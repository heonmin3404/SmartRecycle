# 스마트 분리배출 도우미 – Android 프로토타입

```
SmartRecycle/
├─ android/   Android Studio 프로젝트 (Kotlin + Jetpack Compose)
├─ server/    FastAPI 서버 (하이브리드 분기 · RAG · LLM 재판독 · 공식 API)
└─ tools/     모델 학습 · ONNX 변환 · 성능 측정 (tools/README.md 참고)
```

## 처리 흐름
| 단계 | 위치 | 파일 |
|---|---|---|
| 1. MobileNetV3 판독(8종: 6개 재활용품 + 스티로폼 + 일반) + 신뢰도 | 앱(온디바이스) | `ml/Classifier.kt` |
| 2. 분기 규칙: 신뢰도 < 0.95 또는 투명PET 경쟁 규칙 → LLM 재판독 / 일반은 배터리·전자제품 확인만 | 서버 | `routing.py`, `main.py`, `llm.py` |
| 3. 배터리·전자제품 별도 안내 (LLM 품목명 기준) | 서버 | `main.py`, `rules/wg_battery.md`, `rules/wg_ewaste.md` |
| 4. 공식 품목 정보 조회 (기후에너지환경부 분리배출 API) | 서버 | `waste_api.py` |
| 5. 분리배출 규정 RAG 검색 (분리배출.kr 가이드라인) | 서버 | `rag.py`, `rules/*.md` |
| 6. 결과 표시 · 맞아요/아니에요 확인 · 재질 직접 선택 | 앱 | `ui/Screens.kt` |
| 이름으로 찾기 (직접 검색, 애매하면 LLM이 가이드라인 항목 선택) | 앱 + 서버 | `SearchScreen`, `/search` |

## 1. 서버 실행 (PC)
```bash
cd server
pip install -r requirements.txt
python -m uvicorn main:app --host 0.0.0.0 --port 18080
```
(Windows는 `start_server.bat` 실행으로도 가능)

- `.env.example`을 복사해 `.env`로 이름을 바꾸고 키를 입력
  - `LLM_API_KEY`: Gemini API 키 (기본 모델 `gemini-3.1-flash-lite`)
  - `DATA_GO_KR_KEY`: 공공데이터포털 분리배출 API 인증키
  - **`.env`는 절대 GitHub에 올리지 않습니다** (`.gitignore`로 제외됨)
- 키가 없으면 LLM 없이 규정 문서만으로 안내하는 모드로 동작
- 확인용 주소
  - http://localhost:18080/docs : API 테스트
  - http://localhost:18080/health : 서버 상태·분기 설정
  - http://localhost:18080/lookup?name=소주병 : 공식 API 확인
  - http://localhost:18080/stats : LLM 호출 비율, 평균 응답 시간
- 일부 네트워크(학교 와이파이 등)에서는 공식 API가 막혀 시간 초과가 날 수 있음 → 규정 문서로 대신 안내

## 2. 앱 실행 (Android Studio)
1. `android/` 폴더를 Android Studio에서 **Open** → Gradle Sync
2. 모델 `trash_mnv3.onnx`와 `labels.txt`는 `app/src/main/assets/`에 들어 있음 (exp4, 8종)
3. 에뮬레이터 실행 → ▶ Run
4. 테스트 사진은 에뮬레이터 화면에 **드래그 앤 드롭** → 갤러리에 저장됨 → "갤러리에서 선택"
5. 설정 화면에서 테마(오션·크림·차콜·라벤더)와 라이트/다크 모드 변경 가능

### 서버 주소 설정
- 에뮬레이터 + 같은 PC의 서버: 기본값 `http://10.0.2.2:18080/` 그대로
- 실기기 + 같은 와이파이: 앱 설정 화면 또는 `build.gradle.kts`의 `BASE_URL`을 PC 내부 IP로 변경 (예: `http://192.168.0.10:18080/`)
- 다른 네트워크에서 접속: 서버 PC와 같은 원격 네트워크(Tailscale 등) 또는 서버 배포가 필요

### 설정값 (`app/build.gradle.kts`)
| 항목 | 기본값 | 설명 |
|---|---|---|
| `BASE_URL` | `http://10.0.2.2:18080/` | 에뮬레이터 → PC localhost |
| `USE_MOCK_SERVER` | `false` | `true`면 서버 없이 가짜 응답으로 화면만 테스트 |
| `CONF_THRESHOLD` | `0.95f` | 화면 표시용 기준 (실제 분기는 서버 `CONF_THRESHOLD`) |
| `USE_TTA` | `false` | 좌우 반전 판독 평균 |

## 3. 서버 분기 설정 (`server/.env`, 선택)
| 항목 | 기본값 | 설명 |
|---|---|---|
| `CONF_THRESHOLD` | `0.95` | 이 값 미만이면 LLM 재판독 |
| `ALWAYS_VERIFY` | (없음) | 신뢰도와 관계없이 항상 재판독하고 LLM 판독을 따를 재질 |
| `SAFETY_CHECK` | `일반` | LLM에 보내되 보조배터리·전자제품 판별에만 쓰고 재질은 모델 결과 유지 |
| `RIVAL_MIN` | `0.05` | 1순위가 플라스틱·비닐·유리병이고 투명PET 확률이 이 값 이상이면 재판독 |
| `LABEL_BOOST` | (없음) | 특정 재질 확률 보정 (예: `투명PET:1.5`) |
| `SEARCH_LOW_CONF` | `0.6` | 이름 검색에서 이 값 미만이면 "확실하지 않아요" 표시 |

## 주의
- API 키는 서버 `.env`에만 둡니다. 앱(APK)·보고서·GitHub에 넣지 마세요.
- `usesCleartextTraffic="true"`는 로컬 HTTP 테스트용입니다.
- Gemini 무료 한도는 하루 단위(한국시간 오후 5시 초기화)이며, 초과 시 앱에 안내 문구가 표시됩니다.
- 테마 글꼴(고운바탕·고운돋움·IBM Plex Sans KR)은 OFL 라이선스이며 `android/licenses/`에 원문이 있습니다.
