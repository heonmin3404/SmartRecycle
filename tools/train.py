"""MobileNetV3 재질(6) + 오염(2) 분류 모델 학습 → 평가 → ONNX 변환까지 한 번에.

데이터 폴더 구조 (품목 폴더 이름은 한글 또는 영어 별칭 모두 가능, common.py 참고):
    dataset/
      종이/      clean/*.jpg   dirty/*.jpg
      투명PET/   clean/...     dirty/...
      플라스틱/  ...
      캔/  유리병/  일반/
  · clean/dirty 하위 폴더가 없으면 오염 여부 '미표기'로 처리(재질만 학습)

사용 예 (Colab GPU 권장):
    python train.py --data dataset --out runs/exp1 --epochs 30

결과물 (runs/exp1/):
    best.pth               검증 Macro-F1이 가장 높은 가중치
    trash_mnv3.onnx        앱 assets 에 넣을 파일
    labels.txt             앱 assets 에 함께 넣을 파일
    history.csv / curves.png         에폭별 손실·정확도 (보고서 그래프)
    test_report.json / confusion_matrix.png   테스트셋 성능 (보고서 표·그림)
    split.csv              학습/검증/테스트 분할 목록
    test_images/           테스트셋 이미지 복사본 → PC로 내려받아 eval_hybrid.py --data 로 사용
"""
from __future__ import annotations

import argparse
import csv
import json
import random
import shutil
import time
from pathlib import Path

import numpy as np
import torch
import torch.nn as nn
from PIL import Image
from sklearn.metrics import (accuracy_score, classification_report, confusion_matrix, f1_score,
                             precision_score, recall_score)
from torch.utils.data import DataLoader, Dataset
from torchvision import transforms as T

from common import INPUT_SIZE, LABELS, MEAN, STD, TrashNet, export_onnx, scan_dataset


# ───────────────────────── 데이터 ─────────────────────────
class ImageList(Dataset):
    def __init__(self, items, tf):
        self.items, self.tf = items, tf

    def __len__(self):
        return len(self.items)

    def __getitem__(self, i):
        path, y, c = self.items[i]
        img = Image.open(path).convert("RGB")
        return self.tf(img), y, c


def make_transforms():
    norm = T.Normalize(MEAN.tolist(), STD.tolist())
    train_tf = T.Compose([
        T.RandomResizedCrop(INPUT_SIZE, scale=(0.6, 1.0)),
        T.RandomHorizontalFlip(),
        T.RandomRotation(15),
        T.ColorJitter(brightness=0.4, contrast=0.3, saturation=0.2),  # 실내 저조도 대응
        T.ToTensor(), norm,
    ])
    # 검증·테스트는 앱과 동일하게 '크롭 없이 224x224로 리사이즈'
    eval_tf = T.Compose([T.Resize((INPUT_SIZE, INPUT_SIZE)), T.ToTensor(), norm])
    return train_tf, eval_tf


def stratified_split(items, val=0.15, test=0.15, seed=42):
    rng = random.Random(seed)
    groups: dict[tuple, list] = {}
    for it in items:
        groups.setdefault((it[1], it[2]), []).append(it)
    tr, va, te = [], [], []
    for g in groups.values():
        rng.shuffle(g)
        n = len(g)
        n_te = max(1, round(n * test)) if n >= 3 else 0
        n_va = max(1, round(n * val)) if n >= 3 else 0
        te += g[:n_te]
        va += g[n_te:n_te + n_va]
        tr += g[n_te + n_va:]
    return tr, va, te


def load_split(path):
    out = {"train": [], "val": [], "test": []}
    with open(path, encoding="utf-8") as f:
        for r in csv.DictReader(f):
            out[r["split"]].append((r["path"], int(r["material"]), int(r["contam"])))
    return out["train"], out["val"], out["test"]


# ───────────────────────── 학습/평가 ─────────────────────────
def run_epoch(model, loader, device, opt=None, scaler=None, contam_w=0.5, class_w=None):
    train = opt is not None
    model.train(train)
    ce = nn.CrossEntropyLoss(weight=class_w if train else None)
    ce_c = nn.CrossEntropyLoss(ignore_index=-1)
    tot, n = 0.0, 0
    ys, ps, cs, cps = [], [], [], []
    for x, y, c in loader:
        x, y, c = x.to(device), y.to(device), c.to(device)
        with torch.set_grad_enabled(train), torch.autocast(device.type, enabled=device.type == "cuda"):
            lm, lc = model(x)
            loss = ce(lm, y)
            if (c >= 0).any():
                loss = loss + contam_w * ce_c(lc, c)
        if train:
            opt.zero_grad(set_to_none=True)
            scaler.scale(loss).backward()
            scaler.step(opt)
            scaler.update()
        tot += loss.item() * x.size(0)
        n += x.size(0)
        ys += y.tolist(); ps += lm.argmax(1).tolist()
        cs += c.tolist(); cps += lc.argmax(1).tolist()
    return tot / n, ys, ps, cs, cps


def contam_metrics(cs, cps):
    pairs = [(c, p) for c, p in zip(cs, cps) if c >= 0]
    if not pairs:
        return None
    t, p = zip(*pairs)
    return {
        "n": len(t),
        "accuracy": round(accuracy_score(t, p), 4),
        "precision": round(precision_score(t, p, zero_division=0), 4),
        "recall": round(recall_score(t, p, zero_division=0), 4),
    }


def save_plots(out: Path, hist: list[dict], cm: np.ndarray):
    try:
        import matplotlib
        matplotlib.use("Agg")
        import matplotlib.pyplot as plt
        from matplotlib import font_manager
    except ImportError:
        print("matplotlib 없음 → 그래프 생략")
        return
    # 한글 폰트 (있으면 사용)
    for name in ["Malgun Gothic", "NanumGothic", "AppleGothic", "Noto Sans CJK KR"]:
        if any(name in f.name for f in font_manager.fontManager.ttflist):
            plt.rcParams["font.family"] = name
            break
    plt.rcParams["axes.unicode_minus"] = False

    ep = [h["epoch"] for h in hist]
    fig, ax = plt.subplots(1, 2, figsize=(11, 4))
    ax[0].plot(ep, [h["train_loss"] for h in hist], label="train")
    ax[0].plot(ep, [h["val_loss"] for h in hist], label="val")
    ax[0].set_title("Loss"); ax[0].set_xlabel("epoch"); ax[0].legend()
    ax[1].plot(ep, [h["val_acc"] for h in hist], label="val Top-1")
    ax[1].plot(ep, [h["val_f1"] for h in hist], label="val Macro-F1")
    ax[1].set_title("Validation"); ax[1].set_xlabel("epoch"); ax[1].legend()
    fig.tight_layout(); fig.savefig(out / "curves.png", dpi=150); plt.close(fig)

    fig, ax = plt.subplots(figsize=(6, 5))
    ax.imshow(cm, cmap="Blues")
    ax.set_xticks(range(len(LABELS)), LABELS, rotation=45)
    ax.set_yticks(range(len(LABELS)), LABELS)
    ax.set_xlabel("예측"); ax.set_ylabel("정답")
    for i in range(cm.shape[0]):
        for j in range(cm.shape[1]):
            ax.text(j, i, int(cm[i, j]), ha="center", va="center",
                    color="white" if cm[i, j] > cm.max() / 2 else "black")
    fig.tight_layout(); fig.savefig(out / "confusion_matrix.png", dpi=150); plt.close(fig)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--data", required=True, help="dataset 폴더")
    ap.add_argument("--out", default="runs/exp1")
    ap.add_argument("--epochs", type=int, default=30)
    ap.add_argument("--batch", type=int, default=32)
    ap.add_argument("--lr", type=float, default=5e-4)
    ap.add_argument("--wd", type=float, default=1e-4)
    ap.add_argument("--workers", type=int, default=2)
    ap.add_argument("--split", help="기존 split.csv 재사용")
    ap.add_argument("--no-pretrained", action="store_true", help="ImageNet 사전학습 가중치 미사용")
    ap.add_argument("--seed", type=int, default=42)
    args = ap.parse_args()

    torch.manual_seed(args.seed); random.seed(args.seed); np.random.seed(args.seed)
    out = Path(args.out); out.mkdir(parents=True, exist_ok=True)
    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    print("device:", device)

    if args.split:
        tr, va, te = load_split(args.split)
    else:
        items = scan_dataset(args.data)
        if not items:
            raise SystemExit("이미지를 찾지 못했습니다. --data 폴더 구조를 확인하세요.")
        tr, va, te = stratified_split(items, seed=args.seed)
    with open(out / "split.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f); w.writerow(["split", "path", "material", "contam"])
        for name, lst in (("train", tr), ("val", va), ("test", te)):
            w.writerows([name, *it] for it in lst)
    for name, lst in (("train", tr), ("val", va), ("test", te)):
        cnt = [sum(1 for it in lst if it[1] == k) for k in range(len(LABELS))]
        print(f"{name:5s} {len(lst):5d}장 | " + " ".join(f"{l}:{c}" for l, c in zip(LABELS, cnt)))

    train_tf, eval_tf = make_transforms()
    dl = lambda lst, tf, sh: DataLoader(ImageList(lst, tf), batch_size=args.batch, shuffle=sh,
                                        num_workers=args.workers, pin_memory=device.type == "cuda")
    tr_dl, va_dl, te_dl = dl(tr, train_tf, True), dl(va, eval_tf, False), dl(te, eval_tf, False)

    model = TrashNet(pretrained=not args.no_pretrained).to(device)
    opt = torch.optim.AdamW(model.parameters(), lr=args.lr, weight_decay=args.wd)
    sched = torch.optim.lr_scheduler.CosineAnnealingLR(opt, T_max=args.epochs)
    scaler = torch.amp.GradScaler(enabled=device.type == "cuda")

    # 클래스 불균형 보정: 사진이 적은 클래스(예: 투명PET)의 손실 가중치를 높임 (1/√빈도)
    cnt = np.array([max(1, sum(1 for it in tr if it[1] == k)) for k in range(len(LABELS))], dtype=np.float32)
    w = (1.0 / np.sqrt(cnt)); w = w / w.mean()
    class_w = torch.tensor(w, dtype=torch.float32, device=device)
    print("클래스 가중치:", " ".join(f"{l}:{x:.2f}" for l, x in zip(LABELS, w)))

    hist, best_f1 = [], -1.0
    for ep in range(1, args.epochs + 1):
        t0 = time.time()
        tl, *_ = run_epoch(model, tr_dl, device, opt, scaler, class_w=class_w)
        vl, ys, ps, _, _ = run_epoch(model, va_dl, device)
        sched.step()
        acc = accuracy_score(ys, ps)
        f1 = f1_score(ys, ps, average="macro", labels=list(range(len(LABELS))), zero_division=0)
        hist.append({"epoch": ep, "train_loss": round(tl, 4), "val_loss": round(vl, 4),
                     "val_acc": round(acc, 4), "val_f1": round(f1, 4)})
        mark = ""
        if f1 > best_f1:
            best_f1 = f1
            torch.save({"model": model.state_dict(), "labels": LABELS}, out / "best.pth")
            mark = " *best"
        print(f"[{ep:3d}/{args.epochs}] train {tl:.4f} | val {vl:.4f} acc {acc:.3f} F1 {f1:.3f} "
              f"| {time.time() - t0:.0f}s{mark}")

    with open(out / "history.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=list(hist[0])); w.writeheader(); w.writerows(hist)

    # ── 테스트셋 평가 (best 가중치) ──
    model.load_state_dict(torch.load(out / "best.pth", map_location=device)["model"])
    _, ys, ps, cs, cps = run_epoch(model, te_dl, device)
    idx = list(range(len(LABELS)))
    cm = confusion_matrix(ys, ps, labels=idx)
    report = {
        "test_images": len(ys),
        "top1_accuracy": round(accuracy_score(ys, ps), 4),
        "macro_f1": round(f1_score(ys, ps, average="macro", labels=idx, zero_division=0), 4),
        "per_class": classification_report(ys, ps, labels=idx, target_names=LABELS,
                                           output_dict=True, zero_division=0),
        "contamination": contam_metrics(cs, cps),
        "params_M": round(sum(p.numel() for p in model.parameters()) / 1e6, 2),
        "confusion_matrix": cm.tolist(),
    }
    (out / "test_report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    save_plots(out, hist, cm)
    print(f"\n[TEST] Top-1 {report['top1_accuracy']:.3f} | Macro-F1 {report['macro_f1']:.3f} "
          f"| 오염 {report['contamination']} | 파라미터 {report['params_M']}M")

    # 테스트 이미지를 결과 폴더에 복사 (PC에서 하이브리드 성능 측정에 사용)
    en = {"종이": "paper", "투명PET": "pet", "플라스틱": "plastic", "비닐": "vinyl", "캔·고철": "can", "유리병": "glass", "일반": "general", "스티로폼": "styrofoam"}
    tdir = out / "test_images"
    for i, (path, y, c) in enumerate(te):
        sub = tdir / en.get(LABELS[y], f"class{y}") / {1: "dirty", 0: "clean"}.get(c, "")
        sub.mkdir(parents=True, exist_ok=True)
        shutil.copy2(path, sub / f"{i:05d}{Path(path).suffix.lower()}")
    print(f"테스트 이미지 {len(te)}장 복사: {tdir}")

    onnx_path = export_onnx(model, out / "trash_mnv3.onnx")
    print("ONNX 저장:", onnx_path, "→ labels.txt 와 함께 앱 app/src/main/assets/ 에 복사하세요.")


if __name__ == "__main__":
    main()
