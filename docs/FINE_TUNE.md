# Detector fine-tuning on Real War data (M8, spec §6.4 / §10.5)

Status: **not executed yet** — it needs 200–500 real labelled frames of the actual friend group. The workflow and script are ready.

## Why

YOLO26n is trained on COCO people, not on your friends at 5–20 m through a phone held at chest/eye level in your actual lighting. At 15–20 m a person is small and the crosshair crop is upscaled; fine-tuning on real arena frames is the cheapest large recall gain. The detector is still only a **veto**: improved detection reduces bystander false hits and false "no person" blocks; it never creates a hit.

## Collection protocol

1. Use the same phones that will play (T1/T2 tiers). Record short clips or stills with the back camera at **5, 10 and 20 m** (tape-measured), indoors and outdoors.
2. Include the scripted §10.1 conditions: friends in their real play clothes, backlight/dusk/dim room, two players overlapping, bystander in front of player, player alone.
3. Extract frames at ~2 fps (or ~10 frames per clip) to avoid near-duplicate overfitting.
4. Label only class `0 = person` (rectangles around every visible person, including bystanders). Use CVAT / Label Studio / Roboflow and export YOLO format:
   ```
   dataset/
     data.yaml        # path, train: images/train, val: images/val, names: {0: person}
     images/train/*.jpg
     labels/train/*.txt
     images/val/*.jpg
     labels/val/*.txt
   ```
   Keep ~20 % of frames from a held-out session/lighting condition in `val`.
5. Do not upload private footage to cloud services unless everyone agrees; local labelling tools work offline.

## Training & evaluation

```sh
python3 -m venv tools/.venv
 tools/.venv/bin/pip install "ultralytics[export-litert]"
tools/.venv/bin/python tools/finetune_yolo.py --data dataset/data.yaml --epochs 40 --imgsz 640
# then install the exported model into the app:
tools/.venv/bin/python tools/finetune_yolo.py --data dataset/data.yaml --model runs/realwar/yolo26n_arena/weights/best.pt --skip-train --install
```

Report before/after person **AP / recall at 5 / 10 / 20 m** in `docs/measurements.md`, plus the LiteRT file size. The exported `.tflite` must keep the app's expected input/output contract used by `LiteRtPersonDetector` and `YoloOutputParser`: input NCHW float32 `[1,3,640,640]`, output `[1,84,8400]` (channels-first YOLO head); NMS-free `[N,6]` heads are also parsed if a future export switches heads.

## Device latency comparison

Use Device Check → **Run detector self-test** on each phone and record backend (GPU vs CPU), latency and person count; the detector auto-selects whichever backend is faster at init (GPU preferred on ties/near-ties).

## Gate

M5 bystander false-hit ≤ 1 % on the scripted set, and overall R3 recall ≥ 90 % at ≤ 10 m / ≥ 75 % at 10–20 m on real devices. Until these are measured with real phones/people, the gate remains unverified.
