"""학습·변환·평가 스크립트가 함께 쓰는 정의.

※ 앱(Classifier.kt)과 반드시 일치해야 하는 것
  - LABELS 순서  → assets/labels.txt 로 함께 저장됨
  - 입력: RGB, 224x224로 '직접 리사이즈'(크롭 없음), ImageNet mean/std, NCHW
  - 출력 0 = 재질 클래스(LABELS 개수) 로짓, 출력 1 = 오염 2클래스 로짓 [깨끗함, 오염됨]
"""
from __future__ import annotations

from pathlib import Path

import numpy as np
import torch
import torch.nn as nn
from PIL import Image
from torchvision.models import MobileNet_V3_Large_Weights, mobilenet_v3_large

# exp4: '스티로폼'을 플라스틱에서 분리해 맨 뒤에 추가 (기존 7개 순서는 그대로)
LABELS = ["종이", "투명PET", "플라스틱", "비닐", "캔·고철", "유리병", "일반", "스티로폼"]

# 폴더 이름을 영어로 써도 인식되도록 (Colab·Windows 한글 경로 문제 회피용)
ALIASES = {
    "paper": "종이", "cardboard": "종이",
    "pet": "투명PET", "pet_clear": "투명PET", "clear_pet": "투명PET",
    "plastic": "플라스틱",
    "can": "캔·고철", "metal": "캔·고철", "scrap": "캔·고철",
    "glass": "유리병",
    "vinyl": "비닐", "film": "비닐", "bag": "비닐",
    "general": "일반", "trash": "일반",
    "styrofoam": "스티로폼", "foam": "스티로폼", "eps": "스티로폼",
}
CLEAN_DIRS = {"clean", "깨끗함"}
DIRTY_DIRS = {"dirty", "오염됨", "contaminated"}

INPUT_SIZE = 224
MEAN = np.array([0.485, 0.456, 0.406], dtype=np.float32)
STD = np.array([0.229, 0.224, 0.225], dtype=np.float32)
IMG_EXT = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}


class TrashNet(nn.Module):
    """MobileNetV3-Large 백본 + 재질 head + 오염 head"""

    def __init__(self, num_classes: int = len(LABELS), pretrained: bool = True):
        super().__init__()
        weights = MobileNet_V3_Large_Weights.IMAGENET1K_V1 if pretrained else None
        base = mobilenet_v3_large(weights=weights)
        if not pretrained:
            # torchvision MobileNetV3의 BN momentum(0.01)은 처음부터 학습할 때 너무 느려
            # 검증 시 예측이 한 클래스로 몰림 → 일반 값으로 조정
            for m in base.modules():
                if isinstance(m, nn.BatchNorm2d):
                    m.momentum = 0.1
        self.features = base.features
        self.pool = base.avgpool
        in_f = base.classifier[0].in_features  # 960
        self.material = nn.Sequential(
            nn.Linear(in_f, 1280), nn.Hardswish(), nn.Dropout(0.2), nn.Linear(1280, num_classes)
        )
        self.contam = nn.Sequential(nn.Linear(in_f, 256), nn.Hardswish(), nn.Dropout(0.2), nn.Linear(256, 2))

    def forward(self, x):
        f = torch.flatten(self.pool(self.features(x)), 1)
        return self.material(f), self.contam(f)


def scan_dataset(root: str | Path) -> list[tuple[str, int, int]]:
    """dataset/<품목>/[clean|dirty]/이미지 구조를 읽어 (경로, 재질idx, 오염) 목록 반환.
    오염 하위 폴더가 없으면 오염 = -1 (미표기, 학습 시 오염 loss에서 제외)."""
    root = Path(root)
    items = []
    for cls_dir in sorted(p for p in root.iterdir() if p.is_dir()):
        name = ALIASES.get(cls_dir.name.lower(), cls_dir.name)
        if name not in LABELS:
            print(f"[경고] 알 수 없는 클래스 폴더 무시: {cls_dir.name}")
            continue
        y = LABELS.index(name)
        for f in cls_dir.rglob("*"):
            if f.suffix.lower() not in IMG_EXT:
                continue
            parts = {p.lower() for p in f.relative_to(cls_dir).parts[:-1]}
            c = 1 if parts & DIRTY_DIRS else 0 if parts & CLEAN_DIRS else -1
            items.append((str(f), y, c))
    return items


def preprocess_like_app(img: Image.Image) -> np.ndarray:
    """앱(Classifier.kt)과 동일한 전처리 → (1,3,224,224) float32"""
    img = img.convert("RGB").resize((INPUT_SIZE, INPUT_SIZE), Image.BILINEAR)
    a = (np.asarray(img, dtype=np.float32) / 255.0 - MEAN) / STD
    return a.transpose(2, 0, 1)[None].astype(np.float32)


def softmax(x: np.ndarray) -> np.ndarray:
    e = np.exp(x - x.max(axis=-1, keepdims=True))
    return e / e.sum(axis=-1, keepdims=True)


def export_onnx(model: nn.Module, out: str | Path) -> Path:
    out = Path(out)
    out.parent.mkdir(parents=True, exist_ok=True)
    model = model.eval().cpu()
    dummy = torch.randn(1, 3, INPUT_SIZE, INPUT_SIZE)
    torch.onnx.export(
        model, dummy, str(out), input_names=["input"], output_names=["material", "contam"],
        opset_version=17, dynamo=False,
    )
    (out.parent / "labels.txt").write_text("\n".join(LABELS) + "\n", encoding="utf-8")
    return out
