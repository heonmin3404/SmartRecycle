"""LLM 연결 테스트.
    python test_llm.py --list      이 키로 쓸 수 있는 모델 목록
    python test_llm.py 사진.jpg    사진 재판단 테스트
"""
import sys
import time

import llm

if llm.MOCK:
    sys.exit("Mock 모드입니다. server/.env 파일의 LLM_API_KEY, LLM_MODEL을 확인하세요.")

if len(sys.argv) > 1 and sys.argv[1] == "--list":
    ids = sorted(m.id for m in llm._get_client().models.list())
    print("\n".join(i for i in ids if "flash" in i or "pro" in i) or "\n".join(ids))
    sys.exit()

print("모델:", llm.MODEL, "| 엔드포인트:", llm.BASE_URL, "| reasoning:", llm.REASONING)
path = sys.argv[1] if len(sys.argv) > 1 else None
if not path:
    sys.exit("사용법: python test_llm.py 사진.jpg  또는  python test_llm.py --list")

t = time.perf_counter()
out = llm.reclassify(open(path, "rb").read(), hint="투명PET", conf=0.5)
print(f"재판단 결과 ({(time.perf_counter() - t) * 1000:.0f}ms):", out)
