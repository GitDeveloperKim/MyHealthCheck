"""
앱에 넣을 모델을 PC 에서 미리 확인한다 — 앱과 같은 방식(가운데 정사각형 → 모델 크기, 라벨 연결표로 음식 후보 3개).

사용:  python check_model.py --assets ../../app/src/main/assets/food_model --images 사진폴더
       (사진폴더 안의 .jpg / .png 마다 모델 1~3위와 앱에 보일 후보를 출력)
"""
import argparse
import glob
import json
import os

import numpy as np
import tensorflow as tf
from PIL import Image


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--assets", required=True, help="food_model 폴더 (label_map.json · labels.txt · 모델)")
    ap.add_argument("--images", required=True)
    ap.add_argument("--foods", default=None, help="foods_kr.json (기본: assets 옆)")
    args = ap.parse_args()

    cfg = json.load(open(os.path.join(args.assets, "label_map.json"), encoding="utf-8"))
    labels = open(os.path.join(args.assets, cfg["labels"]), encoding="utf-8").read().splitlines()
    foods_path = args.foods or os.path.join(args.assets, "..", "foods_kr.json")
    foods = {f["code"]: f["name"] for f in json.load(open(foods_path, encoding="utf-8"))["foods"]}
    lo, hi = cfg.get("float_input_range", [0, 1])

    it = tf.lite.Interpreter(model_path=os.path.join(args.assets, cfg["model"]))
    it.allocate_tensors()
    inp, out = it.get_input_details()[0], it.get_output_details()[0]
    size = int(inp["shape"][1])
    assert out["shape"][-1] == len(labels), f"라벨 수 {len(labels)} ≠ 모델 출력 {out['shape'][-1]}"
    print(f"입력 {inp['shape']} {inp['dtype'].__name__} · 출력 {out['shape']} {out['dtype'].__name__}")

    paths = sorted(p for ext in ("jpg", "jpeg", "png", "webp") for p in glob.glob(os.path.join(args.images, f"*.{ext}")))
    for p in paths:
        im = Image.open(p).convert("RGB")
        w, h = im.size
        s = min(w, h)
        im = im.crop(((w - s) // 2, (h - s) // 2, (w - s) // 2 + s, (h - s) // 2 + s)).resize((size, size), Image.BILINEAR)
        x = np.asarray(im, dtype=np.float32)[None]
        if inp["dtype"] == np.uint8:
            x = x.astype(np.uint8)
        elif inp["dtype"] == np.int8:
            x = (x - 128).astype(np.int8)
        else:
            x = (lo + (hi - lo) * x / 255.0).astype(np.float32)
        it.set_tensor(inp["index"], x)
        it.invoke()
        prob = it.get_tensor(out["index"])[0].astype(np.float32)
        scale, zero = out["quantization"]
        if out["dtype"] != np.float32:
            prob = (prob - zero) * scale
        top = np.argsort(-prob)[:3]
        by_code = {}
        for i, label in enumerate(labels):
            if prob[i] > 0:
                for code in cfg["map"].get(label, []):
                    by_code[code] = by_code.get(code, 0) + float(prob[i])
        cands = sorted(((v, c) for c, v in by_code.items() if v >= 0.05 and c in foods), key=lambda t: -t[0])[:3]
        print(f"{os.path.basename(p)} | 모델: " + ", ".join(f"{labels[i]} {prob[i]:.0%}" for i in top)
              + " | 앱 후보: " + (", ".join(f"{foods[c]} {v:.0%}" for v, c in cands) or "(없음 → 직접 골라 주세요)"))


if __name__ == "__main__":
    main()
