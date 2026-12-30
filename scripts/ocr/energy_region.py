"""Locate the value column beside a two-line Russian energy heading in OCR diagnostics."""

import re


def energy_region(words, width, height):
    headings = [box for text, box in words if text.casefold() == "энергетическая"]
    subtitles = [box for text, box in words if "калорийность" in text.casefold()]
    if len(headings) != 1 or len(subtitles) != 1:
        return None
    left, top, end, bottom = headings[0]
    h = bottom - top
    sub_left, sub_top, _, sub_bottom = subtitles[0]
    if h <= 0 or abs(left - sub_left) > h or not bottom - h / 2 <= sub_top <= bottom + h:
        return None
    values = [box for _, box in words if box[0] > end and top <= (box[1] + box[3]) / 2 <= bottom]
    if not values:
        return None
    return (max(end, min(box[0] for box in values) - 3 * h // 2),
            max(0, top - h // 4),
            min(width, max(box[2] for box in values) + h // 2),
            min(height, sub_bottom + h // 3))


def diagnostic_words(dump):
    pattern = r"TableLine\(text=(.*?), left=(\d+), top=(\d+), right=(\d+), bottom=(\d+)\)"
    return [(text, tuple(map(int, coords))) for text, *coords in re.findall(pattern, dump)]


if __name__ == "__main__":
    import argparse
    import json
    from pathlib import Path
    from PIL import Image, ImageFilter, ImageOps
    import numpy as np
    import tesserocr

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("photo", type=Path)
    parser.add_argument("log", type=Path, help="PackagingCorpusTest log with blueProbe sparse word boxes")
    parser.add_argument("--tessdata", default="android/app/src/main/assets/tessdata")
    args = parser.parse_args()
    with Image.open(args.photo) as photo:
        for line in args.log.read_text("utf8").splitlines():
            if "measurement=" not in line:
                continue
            row = json.loads(line.split("measurement=", 1)[1])
            if row["file"] != args.photo.name:
                continue
            frame = photo.crop(tuple(int(f * size) for f, size in zip(row["crop"], photo.size * 2)))
            rect = energy_region(diagnostic_words(row["blueProbe"]["sparse"]["words"]), *frame.size)
            if rect is None:
                print("Energy region missing or ambiguous")
                continue
            red = frame.crop(rect).getchannel("R")
            background = np.asarray(red.filter(ImageFilter.GaussianBlur(6)), dtype=float)
            contrast = Image.fromarray(np.clip(200 + 4 * (background - np.asarray(red)), 0, 255).astype("uint8"))
            for scale in (2, 3):
                size = int(red.width * 1.75 * scale), red.height * scale
                image = contrast.resize(size, Image.Resampling.BILINEAR)
                with tesserocr.PyTessBaseAPI(path=args.tessdata, lang="rus", psm=6) as api:
                    api.SetImage(ImageOps.expand(image, 24, 255))
                    print(scale, rect, api.GetUTF8Text().strip())
