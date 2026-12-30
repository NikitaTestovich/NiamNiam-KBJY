"""Run one CPU engine in a fresh Windows process on the local frozen labels."""
import base64
import hashlib
import json
import math
import os
from pathlib import Path
import sys
import time

ROOT = Path(__file__).resolve().parents[2]
MODELS = ROOT / ".android/073"
DATA = MODELS / "independent"
OUT = ROOT / ".android/075/ocr"
TESSDATA = ROOT / "android/app/src/main/assets/tessdata"
ENGINES = ("tesseract", "eslav", "latin")
LABEL_LANGUAGES = {"ru", "en", "ru/en"}


def checked(path, expected):
    data = path.read_bytes()
    if hashlib.sha256(data).hexdigest() != expected.lower():
        raise ValueError(f"Unexpected data in {path.name}")
    return data


def inputs():
    items = json.loads(checked(DATA / "frozen-30.json",
        "8cfe8dbd5ea8f8a9a5af689d9f32a9bd3fc2ccc45e2b32a36aea4f374b614c8d"))
    boxes = json.loads(checked(DATA / "boxes.json",
        "61b2d39d3aaeac7eb65220ab875125ef5f3875c5168195de9ccc7802ce3f365a"))
    if len(items) != 30 or len(boxes) != 30 or {r["file"] for r in items} != set(boxes):
        raise ValueError("Incomplete corpus")
    if any(item.get("language") not in LABEL_LANGUAGES for item in items):
        raise ValueError("Expected only Russian or English labels")
    return items, boxes


def crop(item, box):
    import cv2
    import numpy as np
    raw = checked(DATA / item["file"], item["sha256"])
    photo = cv2.imdecode(np.frombuffer(raw, np.uint8), cv2.IMREAD_COLOR)
    h, w = photo.shape[:2]
    l, t, r, b = box
    region = photo[math.floor(t*h):math.ceil(b*h), math.floor(l*w):math.ceil(r*w)]
    h, w = region.shape[:2]
    if max(h, w) > 1600:
        scale = 1600 / max(h, w)
        return cv2.resize(region, (round(w*scale), round(h*scale)), interpolation=cv2.INTER_AREA)
    return region.copy()


def main(engine):
    if engine not in ENGINES:
        raise ValueError(engine)
    sys.path[:0] = [str(OUT.parent / "ocr-tools"), str(MODELS / "ocr-python")]
    os.environ["OMP_THREAD_LIMIT"] = "3"
    import cv2
    import psutil
    cv2.setNumThreads(1)
    items, boxes = inputs()
    OUT.mkdir(exist_ok=True, parents=True)
    start = time.perf_counter()
    if engine == "tesseract":
        import tesserocr as tess
        api = tess.PyTessBaseAPI(path=str(TESSDATA), lang="eng+rus", psm=tess.PSM.SINGLE_BLOCK)
        def read(image):
            h, w = image.shape[:2]
            api.SetImageBytes(cv2.cvtColor(image, cv2.COLOR_BGR2RGB).tobytes(), w, h, 3, 3*w)
            return api.GetUTF8Text()
        files = [TESSDATA / (lang + ".traineddata") for lang in ("eng", "rus")]
        version = tess.tesseract_version().splitlines()[0]
    else:
        import paddle_cpu
        read = paddle_cpu.load(MODELS, engine)
        files = [MODELS / "PP-OCRv5_mobile_det_onnx.onnx", MODELS / (engine + "_PP-OCRv5_mobile_rec_onnx.onnx")]
        version = paddle_cpu.ort.__version__
    init_ms = round(1000 * (time.perf_counter() - start))
    records = []
    for item in items:
        name = item["file"]
        image = crop(item, boxes[name])
        digest = hashlib.sha256(image.tobytes()).hexdigest()
        start = time.perf_counter()
        text = read(image)
        elapsed = round(1000 * (time.perf_counter() - start), 2)
        records.append([name, digest, elapsed, base64.b64encode(text.encode()).decode()])
    peak = psutil.Process().memory_info().peak_wset
    info = dict(version=version, init_ms=init_ms, peak_bytes=peak,
                model_bytes=sum(f.stat().st_size for f in files),
                models={f.name: hashlib.sha256(f.read_bytes()).hexdigest() for f in files})
    with (OUT / (engine + ".tsv")).open("w", encoding="utf8") as stream:
        for record in records:
            print(*record, sep="\t", file=stream)
    (OUT / (engine + ".json")).write_text(json.dumps(info, indent=2), encoding="utf8")
    print(engine, len(records), info, flush=True)


if __name__ == "__main__":
    main(sys.argv[1])
