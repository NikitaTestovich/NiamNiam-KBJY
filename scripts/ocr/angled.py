"""Prepare or score a single PackagingCorpusTest run on local difficult RU/EN panels."""
import argparse
import json
from pathlib import Path

from corpus import inventory
from measure import DATA, LABEL_LANGUAGES, ROOT, checked
from score import FIELDS, score

MODES = ("full", "find", "fixed", "corners", "tilt", "lighting")


REVIEW = ROOT / ".android/075/review"


def samples(mode, series="angled"):
    # Pinned after manual review, before OCR. Never send reserve or illegible
    # photos to Android. On the multilingual tub only the RU strip is eligible.
    if series == "additional":
        folder = ROOT / ".android/072/packaging"
        review = [r for r in inventory() if r["series"] == series]
    elif series == "partial":
        folder = REVIEW / "series2"
        review = json.loads(checked(folder / "review.json",
            "3d9c1e0b395ff145423e34713383b9834a9867c5d9f0f00166a7d09dcff48295"))
    elif series == "angled":
        folder = DATA
        review = json.loads(checked(REVIEW / "review12.json",
            "83b51ebf263f98dc3c1da1ce80fabab39b1adaadf25b8fcfaaacbd053fe26a8d"))
    else:
        raise ValueError(f"Unknown series: {series}")
    photos = {}
    for r in review:
        if r["split"] != "work" or r.get("language") not in LABEL_LANGUAGES:
            continue
        if "nutrition" not in r and not (mode == "full" and r["note"] == "negative"):
            continue
        if mode == "corners" and not r["corners"]:
            continue
        if mode in ("full", "find") and (r.get("crop_only") or r["file"] == "4607037120013-2.jpg"):
            continue
        checked(folder / r["file"], r["sha256"])
        photos[r["file"]] = r
    if not photos:
        raise ValueError(f"No reviewed photos for {series}/{mode}")
    return photos


def arguments(mode, photos):
    args = ["-e", "corpus", "labels", "-e", "photos", ",".join(photos)]
    if mode not in ("full", "find"):
        boxes = []
        for name, r in photos.items():
            coords = r["crop"] + (r["corners"] if mode == "corners" else [])
            boxes.append(":".join(map(str, [name, *coords])))
        args.extend(["-e", "cropBoxes", ",".join(boxes)])
    if mode in ("find", "tilt", "lighting"):
        args.extend(["-e", "findTable" if mode == "find" else mode, "true"])
    return args


def evaluate(mode, photos, log, *, baseline=None):
    rows = [json.loads(line.split("measurement=", 1)[1])
            for line in log.splitlines() if "measurement=" in line]
    if "OK (1 test)" not in log or len(rows) != len(photos) or {r["file"] for r in rows} != photos.keys():
        raise ValueError("Incomplete run or different photos")
    truth = {n: p["nutrition"] for n, p in photos.items() if "nutrition" in p}
    for row in rows:
        name = row["file"]
        photo = photos[name]
        missing = row.get("noSuggestion") is True
        if missing and (mode != "find" or "crop" in row or "ocrMs" in row):
            raise ValueError(f"Invalid search result: {name}")
        if "error" in row or (not missing and "ocrMs" not in row):
            raise ValueError(f"OCR did not finish: {name}")
        if mode == "find" and not missing and not row.get("crop"):
            raise ValueError(f"No search bounds: {name}")
        if mode != "find" and row.get("crop") != (None if mode == "full" else photo["crop"]):
            raise ValueError(f"Different crop: {name}")
        if row.get("corners") != (photo["corners"] if mode == "corners" else None):
            raise ValueError(f"Different corners: {name}")
        for option, field in (("find", "searchMs"), ("corners", "correctionMs"),
                              ("tilt", "tiltMs"), ("lighting", "lightingMs")):
            if (mode == option) != (field in row):
                raise ValueError(f"Different correction: {name}")
        if (name not in truth or missing) and any(row.get(k) is not None for k in ("basis", *FIELDS)):
            raise ValueError(f"Unexpected autofill: {name}")
    result = score(truth, [r for r in rows if r["file"] in truth])
    if baseline is not None:
        evaluate(mode, photos, baseline)
        previous = [json.loads(line.split("measurement=", 1)[1])
                    for line in baseline.splitlines() if "measurement=" in line]
        current = {row["file"]: row for row in rows}
        if result["wrong"] or result["wrong_basis"] or (truth and not result["correct"]):
            raise ValueError(f"Incorrect or empty OCR result: {result}")
        for old in previous:
            name = old["file"]
            if name not in truth or old.get("basis") != truth[name]["basis"]:
                continue
            for field in ("basis", *FIELDS):
                expected = truth[name][field]
                if expected is not None and old.get(field) == expected and current[name].get(field) != expected:
                    raise ValueError(f"Lost confirmed value: {name} {field}")
    return dict(result, negatives=len(rows) - len(truth), no_suggestion=sum(r.get("noSuggestion") is True for r in rows))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=MODES)
    parser.add_argument("--series", choices=("angled", "partial", "additional"), default="angled")
    parser.add_argument("log", nargs="?", type=Path)
    parser.add_argument("--baseline", type=Path, help="Require a regression-free result against a previous log")
    options = parser.parse_args()
    if options.baseline and not options.log:
        parser.error("--baseline requires a measurement log")
    panels = samples(options.mode, options.series)
    if options.log:
        baseline = options.baseline.read_text("utf-8") if options.baseline else None
        print(json.dumps(evaluate(options.mode, panels, options.log.read_text("utf-8"), baseline=baseline)))
    else:
        print(*arguments(options.mode, panels))
