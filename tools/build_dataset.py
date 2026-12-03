"""공개 데이터셋(TrashNet, TACO)을 받아 앱의 6개 클래스 폴더로 정리한다. (Google Colab에서 실행 권장)

결과 폴더 구조 (train.py 입력 형식):
    dataset/paper/  pet/  plastic/  vinyl/  can/  glass/  general/  styrofoam/

사용 예 (Colab):
    python build_dataset.py --out /content/dataset
    python build_dataset.py --out /content/dataset --extra /content/my_photos   # 직접 찍은 사진 추가
    python build_dataset.py --out /content/dataset --max-per-class 600           # 클래스당 최대 장수

- TrashNet (MIT, github.com/garythung/trashnet): 물체 하나가 찍힌 사진 → 그대로 사용
- TACO (CC BY 4.0, tacodataset.org): 야외 사진 속 물체마다 박스가 있음 → 물체 부분만 잘라서 사용
- --combined: TrashBusters/combined (MIT, 약 3만 장, 세부 라벨) → 생수병만 투명PET로, 비닐봉지는 일반으로 정확히 분류
- --garbage12: Garbage Classification 12종 (Kaggle 원본, Hugging Face 사본) → 다양한 배경의 플라스틱·금속·유리 보충
- --extra: 직접 찍은 사진 폴더 (같은 구조: extra/pet/*.jpg, extra/can/dirty/*.jpg ...) → 그대로 합침
※ 공개 데이터셋에는 오염 여부(clean/dirty) 라벨이 없으므로 재질만 학습됩니다.
  오염 판별까지 학습하려면 --extra 사진을 clean/dirty 하위 폴더로 나눠 넣으세요.
"""
from __future__ import annotations

import argparse
import json
import random
import shutil
import subprocess
import urllib.request
import zipfile
from collections import Counter
from pathlib import Path

from PIL import Image

CLASSES = ["paper", "pet", "plastic", "vinyl", "can", "glass", "general", "styrofoam"]  # exp4: 스티로폼 분리

TRASHNET_MAP = {
    "paper": "paper", "cardboard": "paper", "plastic": "plastic",
    "metal": "can", "glass": "glass", "trash": "general",
}

# TACO 카테고리 → 앱 클래스 (없는 카테고리는 사용하지 않음)
TACO_MAP = {
    # 투명PET
    "Clear plastic bottle": "pet",
    # 플라스틱 (용기류)
    "Other plastic bottle": "plastic", "Disposable plastic cup": "plastic", "Other plastic cup": "plastic",
    "Other plastic container": "plastic", "Disposable food container": "plastic", "Plastic lid": "plastic",
    # 스티로폼 (발포합성수지: exp4부터 플라스틱과 분리)
    "Foam food container": "styrofoam", "Foam cup": "styrofoam", "Styrofoam piece": "styrofoam",
    "Spread tub": "plastic", "Tupperware": "plastic", "Squeezable tube": "plastic",
    # 캔·고철
    "Drink can": "can", "Food Can": "can", "Aerosol": "can", "Scrap metal": "can",
    "Metal lid": "can", "Aluminium foil": "can",
    # 유리병
    "Glass bottle": "glass", "Glass jar": "glass", "Broken glass": "glass", "Glass cup": "glass",
    # 종이
    "Normal paper": "paper", "Corrugated carton": "paper", "Paper cup": "paper", "Pizza box": "paper",
    "Drink carton": "paper", "Egg carton": "paper", "Magazine paper": "paper", "Paper bag": "paper",
    "Meal carton": "paper", "Other carton": "paper", "Toilet tube": "paper", "Wrapping paper": "paper",
    # 비닐 (합성수지 비닐류: 과자봉지·비닐봉지·필름·비닐장갑)
    "Plastic film": "vinyl", "Crisp packet": "vinyl", "Other plastic wrapper": "vinyl",
    "Single-use carrier bag": "vinyl", "Garbage bag": "vinyl", "Polypropylene bag": "vinyl",
    "Plastic glooves": "vinyl",
    # 일반 (종량제: 휴지·담배꽁초·끈 등 재활용이 어려운 것)
    "Tissues": "general", "Cigarette": "general", "Rope & strings": "general", "Shoe": "general",
}

# Garbage Classification (12종, Kaggle mostafaabla 원본) → 앱 클래스. 없는 항목(배터리·의류·신발·음식물)은 제외
GARBAGE12_MAP = {
    "paper": "paper", "cardboard": "paper", "plastic": "plastic", "metal": "can",
    "brown-glass": "glass", "green-glass": "glass", "white-glass": "glass", "trash": "general",
}
GARBAGE12_REPOS = ["NeoAivara/Waste_Classification_data"]  # Hugging Face 사본 (로그인 불필요)

# TrashBusters/combined (Hugging Face, MIT, 약 3만 장): 4개 데이터셋 통합본, 원본 세부 라벨(original_label) 포함
# → 세부 라벨 기준으로 앱 클래스에 연결 (생수병만 투명PET, 비닐봉지는 일반 등). 목록에 없는 라벨은 아래 대분류 규칙 적용
COMBINED_REPO = "TrashBusters/combined"
COMBINED_FINE = {
    # 투명PET: 생수병만 (탄산음료병은 무색·유색이 섞여 있어 제외)
    "plastic_water_bottles": "pet",
    "plastic_soda_bottles": None,
    # 플라스틱 용기류
    "plastic_detergent_bottles": "plastic", "plastic_food_containers": "plastic", "plastic_cup_lids": "plastic",
    "r_plastic cups": "plastic", "disposable_plastic_cutlery": "general",
    # 스티로폼 (exp4부터 분리)
    "styrofoam_cups": "styrofoam", "styrofoam_food_containers": "styrofoam",
    # 비닐·일반
    "plastic_trash_bags": "vinyl", "plastic_shopping_bags": "vinyl", "n_plastic bag": "vinyl",
    "plastic_straws": "general", "tea_bags": "general", "v_gloves": "general", "x_bandai": "general",
    "z_a_diaper": "general", "y_medicine and medicine strip": "general",
    # 캔·고철
    "aluminum_soda_cans": "can", "aluminum_food_cans": "can", "steel_food_cans": "can", "aerosol_cans": "can",
    "k_beverage cans": "can", "m_metal containers": "can",
    # 유리병
    "glass_beverage_bottles": "glass", "glass_food_jars": "glass", "glass_cosmetic_containers": "glass",
    "i_green glass": "glass", "j_white glass": "glass", "h_brown glass": "glass",
    # 종이 (종이팩 포함)
    "newspaper": "paper", "office_paper": "paper", "magazines": "paper", "paper_cups": "paper",
    "cardboard_boxes": "paper", "cardboard_packaging": "paper", "s_tetra pak": "paper",
    # 앱 분류 대상이 아닌 것 (음식물·의류·건설폐기물 등)
    "food_waste": None, "a_foods": None, "eggshells": None, "coffee_grounds": None, "clothing": None,
    "shoes": None, "l_construction scrap": None, "b_animal dead body": None, "battery": None,
    "biological": None, "clothes": None,
}
COMBINED_COARSE = {"cardboard": "paper", "paper": "paper", "glass": "glass", "metal": "can",
                   "plastic": "plastic", "trash": "general"}

TRASHNET_REPO = "garythung/trashnet"
TACO_URL = "https://zenodo.org/records/3587843/files/TACO.zip?download=1"
IMG_EXT = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}


def log(*a):
    print(*a, flush=True)


# ───────────────────────── TrashNet ─────────────────────────
def get_trashnet(work: Path, local_zip: str | None) -> Path | None:
    if local_zip:
        zpath = Path(local_zip)
    else:
        try:
            from huggingface_hub import snapshot_download
        except ImportError:
            subprocess.run(["pip", "install", "-q", "huggingface_hub"], check=True)
            from huggingface_hub import snapshot_download
        log("[TrashNet] 내려받는 중 (Hugging Face)...")
        repo = Path(snapshot_download(TRASHNET_REPO, repo_type="dataset", local_dir=str(work / "trashnet_hf")))
        zips = sorted(repo.rglob("*.zip"), key=lambda p: ("resized" not in p.name, p.stat().st_size))
        if not zips:
            log("[TrashNet] zip 파일을 찾지 못해 건너뜀"); return None
        zpath = zips[0]
    out = work / "trashnet"
    if not out.exists():
        log(f"[TrashNet] 압축 해제: {zpath.name}")
        with zipfile.ZipFile(zpath) as z:
            z.extractall(out)
    return out


def add_trashnet(root: Path, dest: Path, counts: Counter):
    for d in root.rglob("*"):
        if d.is_dir() and d.name.lower() in TRASHNET_MAP and not d.name.startswith("__"):
            cls = TRASHNET_MAP[d.name.lower()]
            for f in d.iterdir():
                if f.suffix.lower() in IMG_EXT:
                    _save(f, dest / cls, f"tn_{d.name}_{f.stem}.jpg")
                    counts[(cls, "TrashNet")] += 1


# ───────────────────────── TACO ─────────────────────────
def get_taco(work: Path, local_dir: str | None) -> Path | None:
    if local_dir:
        return Path(local_dir)
    out = work / "taco"
    if not (out.exists() and any(out.rglob("annotations.json"))):
        zpath = work / "TACO.zip"
        if not zpath.exists():
            log("[TACO] 내려받는 중 (Zenodo, 약 2.7GB, 수 분 소요)...")
            urllib.request.urlretrieve(TACO_URL, zpath)
        log("[TACO] 압축 해제 중...")
        with zipfile.ZipFile(zpath) as z:
            z.extractall(out)
    return out


def add_taco(root: Path, dest: Path, counts: Counter, min_side: int = 64, margin: float = 0.1):
    ann_files = list(root.rglob("annotations.json"))
    if not ann_files:
        log("[TACO] annotations.json 을 찾지 못해 건너뜀"); return
    ann_path = ann_files[0]
    base = ann_path.parent
    coco = json.loads(ann_path.read_text(encoding="utf-8"))
    cats = {c["id"]: c["name"] for c in coco["categories"]}
    imgs = {i["id"]: i for i in coco["images"]}
    by_img: dict[int, list] = {}
    for a in coco["annotations"]:
        if cats.get(a["category_id"]) in TACO_MAP:
            by_img.setdefault(a["image_id"], []).append(a)
    skipped = 0
    for img_id, anns in by_img.items():
        info = imgs[img_id]
        p = base / info["file_name"]
        if not p.exists():
            cand = list(root.rglob(Path(info["file_name"]).name))
            if not cand:
                skipped += 1; continue
            p = cand[0]
        try:
            im = Image.open(p)
            im = _exif_fix(im).convert("RGB")
        except Exception:
            skipped += 1; continue
        W, H = im.size
        for a in anns:
            x, y, w, h = a["bbox"]
            if min(w, h) < min_side:
                continue  # 너무 작은 물체는 제외
            mx, my = w * margin, h * margin
            box = (max(0, x - mx), max(0, y - my), min(W, x + w + mx), min(H, y + h + my))
            cls = TACO_MAP[cats[a["category_id"]]]
            crop = im.crop(tuple(int(v) for v in box))
            crop.thumbnail((512, 512))
            (dest / cls).mkdir(parents=True, exist_ok=True)
            crop.save(dest / cls / f"taco_{img_id}_{a['id']}.jpg", quality=90)
            counts[(cls, "TACO")] += 1
    if skipped:
        log(f"[TACO] 이미지를 찾지 못하거나 열 수 없어 건너뜀: {skipped}장")


# ───────────────────────── Garbage Classification (12종) ─────────────────────────
def add_garbage12(dest: Path, counts: Counter, per_class_limit: int, seed: int):
    """Hugging Face에서 12종 쓰레기 데이터셋을 받아 앱 클래스로 저장 (클래스당 최대 per_class_limit장)."""
    try:
        from datasets import load_dataset
    except ImportError:
        subprocess.run(["pip", "install", "-q", "datasets"], check=True)
        from datasets import load_dataset
    ds = None
    for repo in GARBAGE12_REPOS:
        try:
            log(f"[Garbage12] 내려받는 중: {repo}")
            ds = load_dataset(repo, split="train")
            break
        except Exception as e:
            log(f"[Garbage12] {repo} 실패: {e}")
    if ds is None:
        log("[Garbage12] 데이터셋을 받지 못해 건너뜀"); return

    img_col = next((c for c, f in ds.features.items() if type(f).__name__ == "Image"), None)
    lab_col = next((c for c, f in ds.features.items() if type(f).__name__ == "ClassLabel"), None)
    if not img_col or not lab_col:
        log(f"[Garbage12] 열 구조를 알 수 없어 건너뜀: {list(ds.features)}"); return
    names = ds.features[lab_col].names
    log(f"[Garbage12] {len(ds)}장, 클래스: {names}")

    # 앱 클래스별로 인덱스를 모아 무작위로 per_class_limit장만 사용 (전체를 디코딩하지 않아 빠름)
    rng = random.Random(seed)
    by_cls: dict[str, list[int]] = {}
    for i, y in enumerate(ds[lab_col]):
        cls = GARBAGE12_MAP.get(names[y].lower())
        if cls:
            by_cls.setdefault(cls, []).append(i)
    for cls, idxs in by_cls.items():
        rng.shuffle(idxs)
        for i in idxs[:per_class_limit]:
            try:
                im = ds[i][img_col].convert("RGB")
                im.thumbnail((768, 768))
                (dest / cls).mkdir(parents=True, exist_ok=True)
                im.save(dest / cls / f"g12_{names[ds[i][lab_col]]}_{i}.jpg", quality=90)
                counts[(cls, "Garbage12")] += 1
            except Exception as e:
                log(f"  건너뜀 {i}: {e}")


# ───────────────────────── TrashBusters/combined ─────────────────────────
def add_combined(dest: Path, counts: Counter, per_class_limit: int, seed: int):
    try:
        from datasets import load_dataset
    except ImportError:
        subprocess.run(["pip", "install", "-q", "datasets"], check=True)
        from datasets import load_dataset
    log(f"[Combined] 내려받는 중: {COMBINED_REPO} (수 GB, 시간이 걸립니다)")
    try:
        ds = load_dataset(COMBINED_REPO, split="train")
    except Exception as e:
        log(f"[Combined] 실패, 건너뜀: {e}"); return
    cols = ds.column_names
    need = {"image", "original_label", "label_name", "source_dataset"}
    if not need <= set(cols):
        log(f"[Combined] 열 구조가 예상과 달라 건너뜀: {cols}"); return
    fine, coarse, src = ds["original_label"], ds["label_name"], ds["source_dataset"]
    unknown = Counter()
    by_cls: dict[str, list[int]] = {}
    for i, (fl, cl, sd) in enumerate(zip(fine, coarse, src)):
        if "trashnet" in str(sd).lower():
            continue  # TrashNet은 이미 별도로 받으므로 중복 제외
        key = str(fl).strip().lower()
        if key in COMBINED_FINE:
            cls = COMBINED_FINE[key]
        elif "styro" in key or "foam" in key:  # 목록에 없는 스티로폼 세부 라벨도 플라스틱이 아니라 스티로폼으로
            cls = "styrofoam"
        else:
            cls = COMBINED_COARSE.get(str(cl).strip().lower())
            unknown[f"{fl}→{cls}"] += 1
        if cls:
            by_cls.setdefault(cls, []).append(i)
    if unknown:
        log("[Combined] 세부 라벨 목록에 없어 대분류로 처리: " + ", ".join(f"{k}({n})" for k, n in unknown.most_common(12)))
    rng = random.Random(seed)
    for cls, idxs in by_cls.items():
        rng.shuffle(idxs)
        for i in idxs[:per_class_limit]:
            try:
                row = ds[i]
                im = row["image"].convert("RGB")
                im.thumbnail((768, 768))
                (dest / cls).mkdir(parents=True, exist_ok=True)
                tag = re_safe(str(row["original_label"]))
                im.save(dest / cls / f"cb_{tag}_{i}.jpg", quality=90)
                counts[(cls, "Combined")] += 1
            except Exception as e:
                log(f"  건너뜀 {i}: {e}")


def re_safe(x: str) -> str:
    import re
    return re.sub(r"[^0-9A-Za-z가-힣]+", "_", x)[:30]


# ───────────────────────── 직접 찍은 사진 ─────────────────────────
def add_extra(root: Path, dest: Path, counts: Counter):
    alias = {"종이": "paper", "투명pet": "pet", "플라스틱": "plastic", "캔·고철": "can", "캔": "can",
             "metal": "can", "scrap": "can", "유리병": "glass", "비닐": "vinyl", "vinyl": "vinyl",
             "일반": "general", "trash": "general",
             "스티로폼": "styrofoam", "foam": "styrofoam", "eps": "styrofoam"}
    for cls_dir in [d for d in root.iterdir() if d.is_dir()]:
        cls = alias.get(cls_dir.name.lower(), cls_dir.name.lower())
        if cls not in CLASSES:
            log(f"[직접 촬영] 알 수 없는 폴더 무시: {cls_dir.name}"); continue
        for f in sorted(cls_dir.rglob("*")):
            if f.suffix.lower() in IMG_EXT:
                sub = f.parent.name.lower() if f.parent != cls_dir else ""
                sub = sub if sub in {"clean", "dirty"} else ""
                n = counts[(cls, "직접 촬영")]  # 클래스별 일련번호 → 파일명 충돌 방지
                _save(f, dest / cls / sub if sub else dest / cls, f"own_{cls}_{n:05d}.jpg")
                counts[(cls, "직접 촬영")] += 1


# ───────────────────────── 공통 ─────────────────────────
def _exif_fix(im: Image.Image) -> Image.Image:
    try:
        from PIL import ImageOps
        return ImageOps.exif_transpose(im)
    except Exception:
        return im


def _save(src: Path, folder: Path, name: str):
    folder.mkdir(parents=True, exist_ok=True)
    try:
        im = _exif_fix(Image.open(src)).convert("RGB")
        im.thumbnail((768, 768))
        im.save(folder / name, quality=90)
    except Exception as e:
        log(f"  건너뜀 {src.name}: {e}")


def cap_per_class(dest: Path, max_n: int, seed: int):
    """공개 데이터 이미지가 많은 클래스는 max_n장으로 줄임 (직접 찍은 사진은 항상 유지)."""
    rng = random.Random(seed)
    for cls in CLASSES:
        d = dest / cls
        if not d.exists():
            continue
        files = [f for f in d.rglob("*.jpg")]
        public = [f for f in files if not f.name.startswith("own_")]
        own = len(files) - len(public)
        if len(files) > max_n and len(public) > 0:
            rng.shuffle(public)
            for f in public[: max(0, len(files) - max_n)]:
                f.unlink()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="dataset")
    ap.add_argument("--work", default="_downloads", help="내려받은 원본을 둘 폴더")
    ap.add_argument("--extra", help="직접 찍은 사진 폴더")
    ap.add_argument("--max-per-class", type=int, default=700)
    ap.add_argument("--no-trashnet", action="store_true")
    ap.add_argument("--no-taco", action="store_true")
    ap.add_argument("--combined", action="store_true",
                    help="TrashBusters/combined(약 3만 장, 세부 라벨) 추가 → 생수병(투명PET)·비닐·캔·유리 보충")
    ap.add_argument("--combined-per-class", type=int, default=600, help="combined에서 클래스당 가져올 최대 장수")
    ap.add_argument("--garbage12", action="store_true",
                    help="Garbage Classification(12종) 데이터셋 추가 (다양한 배경의 유색 페트병·금속·유리 보충)")
    ap.add_argument("--garbage12-per-class", type=int, default=500, help="12종 데이터셋에서 클래스당 가져올 최대 장수")
    ap.add_argument("--trashnet-zip", help="(선택) 미리 받은 TrashNet zip 경로")
    ap.add_argument("--taco-dir", help="(선택) 미리 받은 TACO 폴더 경로")
    ap.add_argument("--seed", type=int, default=42)
    args = ap.parse_args()

    dest, work = Path(args.out), Path(args.work)
    if dest.exists():
        shutil.rmtree(dest)
    dest.mkdir(parents=True); work.mkdir(parents=True, exist_ok=True)
    counts: Counter = Counter()

    if not args.no_trashnet:
        tn = get_trashnet(work, args.trashnet_zip)
        if tn:
            add_trashnet(tn, dest, counts)
    if not args.no_taco:
        tc = get_taco(work, args.taco_dir)
        if tc:
            add_taco(tc, dest, counts)
    if args.combined:
        add_combined(dest, counts, args.combined_per_class, args.seed)
    if args.garbage12:
        add_garbage12(dest, counts, args.garbage12_per_class, args.seed)
    if args.extra:
        add_extra(Path(args.extra), dest, counts)

    cap_per_class(dest, args.max_per_class, args.seed)

    log("\n클래스별 수집 결과 (상한 적용 전, 출처별)")
    for cls in CLASSES:
        parts = ", ".join(f"{src} {n}" for (c, src), n in sorted(counts.items()) if c == cls)
        final = len(list((dest / cls).rglob("*.jpg"))) if (dest / cls).exists() else 0
        log(f"  {cls:8s} 최종 {final:4d}장  ({parts or '없음'})")
    low = [c for c in CLASSES if not (dest / c).exists() or len(list((dest / c).rglob('*.jpg'))) < 100]
    if low:
        log(f"\n[주의] 100장 미만 클래스: {', '.join(low)} → 직접 찍은 사진(--extra)으로 보충하세요.")
    log(f"\n완료: {dest.resolve()}")


if __name__ == "__main__":
    main()
