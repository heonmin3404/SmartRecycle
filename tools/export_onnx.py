"""best.pth → 앱용 ONNX 변환 + 변환 결과 검증.
(train.py가 학습 끝에 자동으로 변환하므로, 따로 변환할 때만 사용)

    python export_onnx.py --weights runs/exp1/best.pth --out ../android/app/src/main/assets/trash_mnv3.onnx
"""
import argparse

import numpy as np
import onnxruntime as ort
import torch

from common import TrashNet, export_onnx


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--weights", required=True)
    ap.add_argument("--out", default="trash_mnv3.onnx")
    args = ap.parse_args()

    model = TrashNet(pretrained=False)
    state = torch.load(args.weights, map_location="cpu")
    model.load_state_dict(state.get("model", state))
    model.eval()

    out = export_onnx(model, args.out)
    print("saved:", out, f"({out.stat().st_size / 1e6:.1f} MB) + labels.txt")

    # PyTorch와 ONNX 출력 비교 (차이가 1e-4 수준이면 정상)
    x = torch.randn(1, 3, 224, 224)
    onnx_out = ort.InferenceSession(str(out)).run(None, {"input": x.numpy()})
    with torch.no_grad():
        torch_out = model(x)
    for name, a, b in zip(("material", "contam"), onnx_out, torch_out):
        print(f"{name}: shape {a.shape}, max diff {float(np.abs(a - b.numpy()).max()):.2e}")


if __name__ == "__main__":
    main()
