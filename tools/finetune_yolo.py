#!/usr/bin/env python3
"""Fine-tune YOLO26n on Real War arena photos and export a LiteRT model.

Usage:
  tools/.venv/bin/python tools/finetune_yolo.py --data dataset/data.yaml --epochs 40 --install

Dataset: YOLO detection format, single class `person` (class 0). See docs/FINE_TUNE.md for the
collection protocol (5/10/20 m, indoor/outdoor, backlight/dusk, friends' real clothing/outfits).
"""
import argparse
import os
import shutil
import sys


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--data", required=True, help="YOLO data.yaml (nc=1, names: [person])")
    ap.add_argument("--model", default="yolo26n.pt", help="base checkpoint or previous fine-tuned checkpoint")
    ap.add_argument("--epochs", type=int, default=40)
    ap.add_argument("--imgsz", type=int, default=640)
    ap.add_argument("--batch", type=int, default=8)
    ap.add_argument("--project", default="runs/realwar")
    ap.add_argument("--name", default="yolo26n_arena")
    ap.add_argument("--install", action="store_true", help="copy exported .tflite into app/src/main/assets/models/yolo26n.tflite")
    ap.add_argument("--skip-train", action="store_true", help="only validate/export an existing --model")
    args = ap.parse_args()

    try:
        from ultralytics import YOLO
    except Exception as e:  # pragma: no cover
        print("Install first: pip install 'ultralytics[export-litert]'  (or tools/.venv)", file=sys.stderr)
        print(e, file=sys.stderr)
        return 2

    model = YOLO(args.model)
    if not args.skip_train:
        model.train(data=args.data, epochs=args.epochs, imgsz=args.imgsz, batch=args.batch, project=args.project, name=args.name, pretrained=True)
    metrics = model.val(data=args.data, imgsz=args.imgsz, project=args.project, name=args.name + "_val")
    print("VALIDATION", {k: float(v) for k, v in metrics.results_dict.items()})
    print("Per-class mAP50-95:", metrics.box.maps)
    # Export at 640 to the same LiteRT format the app loads (input 1x3x640x640, output 1x84x8400).
    exported = model.export(format="litert", imgsz=args.imgsz)
    print("EXPORTED", exported)
    if args.install and exported:
        dst = os.path.join("app", "src", "main", "assets", "models", "yolo26n.tflite")
        shutil.copyfile(exported, dst)
        print("Installed", dst)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
