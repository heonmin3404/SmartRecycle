"""기후에너지환경부 분리배출 정보조회 서비스 응답 확인용 스크립트.

사용법 (server 폴더에서):
    python test_waste_api.py 기능이름 품목명파라미터=값 [다른파라미터=값 ...]

예:
    python test_waste_api.py getItemList itemNm=소주병

- 기능이름, 파라미터 이름은 공공데이터포털 '상세기능' 화면에 나온 그대로 쓰세요.
- 인증키는 server/.env 의 DATA_GO_KR_KEY 를 사용합니다.
- 출력된 결과(상태 코드와 응답 내용)를 그대로 복사해서 전달해 주세요.
"""
import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request

try:
    from dotenv import load_dotenv

    load_dotenv(os.path.join(os.path.dirname(__file__), ".env"))
except ImportError:
    pass

BASE = os.getenv("WASTE_API_BASE", "https://apis.data.go.kr/1482000/WasteRecyclingService")
KEY = os.getenv("DATA_GO_KR_KEY")

if not KEY:
    sys.exit("server/.env 에 DATA_GO_KR_KEY=인증키 를 추가하세요.")
if len(sys.argv) < 2:
    sys.exit(__doc__)

operation = sys.argv[1].strip("/")
params = {"serviceKey": KEY, "pageNo": "1", "numOfRows": "5",
          # JSON 응답 요청 (서비스마다 이름이 달라 흔한 것을 함께 보냄, 모르는 파라미터는 보통 무시됨)
          "returnType": "json", "type": "json", "_type": "json", "dataType": "JSON"}
for arg in sys.argv[2:]:
    if "=" in arg:
        k, v = arg.split("=", 1)
        params[k] = v

url = f"{BASE}/{operation}?{urllib.parse.urlencode(params)}"
print("요청:", url.replace(KEY, "***KEY***"))

try:
    with urllib.request.urlopen(url, timeout=15) as r:
        status, body = r.status, r.read().decode("utf-8", errors="replace")
except urllib.error.HTTPError as e:
    status, body = e.code, e.read().decode("utf-8", errors="replace")
except Exception as e:
    sys.exit(f"연결 실패: {e}")

print("상태 코드:", status)
try:
    print(json.dumps(json.loads(body), ensure_ascii=False, indent=2)[:4000])
except json.JSONDecodeError:
    print(body[:4000])
