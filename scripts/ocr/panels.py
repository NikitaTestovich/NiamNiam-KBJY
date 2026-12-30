"""Select the RU/EN work panels before Android OCR and score the same files."""
import argparse
import json
import statistics
from pathlib import Path

from measure import LABEL_LANGUAGES, ROOT, checked, inputs
from score import FIELDS, score

# Verified table languages for the local registry13 working set. Lock the image,
# not the barcode, brand or country of origin. Do not infer language from OCR.
REVIEWED = {
    "4605561013764-3.jpg": ("ru", "f49d00cca5dfcded9fb2dde813e51e887abb145f0f90f74a9984f470d6e625da"),
    "4607118530069-2.jpg": ("ru", "0aec491a21853033822f14b53088fdd117c47e1e73b7c6a491c0c11b9e6faac1"),
    "4810168049959-2.jpg": ("ru", "7e4939aa095ba9bb8198c72a1901d5a23e8d310e345a1ba91cd050bedfad64f0"),
    "4810410010461-3.jpg": ("en", "44d1dff6ab94b9ab54347b303c4c8139bec475ecb62ff4d208b060b701e4a7fe"),
    "4811277013176-2.jpg": ("ru", "d2cf868efe0c1a27c9951755b15ad75035d0346cad47e629c666972256cb34a6"),
    "7622201695958-4.jpg": ("ru", "0254b852b7ddcaaa1e85029d863f293148baa5796d35a68b897e00dccd4a0f06"),
}


def select_panels(registry):
    selected = {}
    for product in registry:
        if product["split"] != "work" or product["status"] != "Полная таблица":
            continue
        for photo in product["photos"]:
            name = photo["file"]
            if name not in REVIEWED:
                continue
            language, digest = REVIEWED[name]
            if (language not in LABEL_LANGUAGES or photo.get("language", language) != language
                    or photo["sha256"].lower() != digest):
                raise ValueError(f"Unverified language or image: {name}")
            nutrition = photo.get("nutrition") or {}
            if name in selected or any(nutrition.get(k) is None for k in ("basis", *FIELDS)):
                raise ValueError(f"Duplicate or incomplete panel: {name}")
            selected[name] = dict(photo, language=language)
    if selected.keys() != REVIEWED.keys():
        raise ValueError("Missing reviewed RU/EN panels")
    return selected


def working_panels():
    folder = ROOT / ".android/072/packaging"
    panels = select_panels(json.loads((folder / "registry13.json").read_text("utf-8-sig")))
    independent, _ = inputs()
    digests = {p["sha256"].lower() for p in panels.values()}
    if any(item["file"] in panels or item["sha256"].lower() in digests for item in independent):
        raise ValueError("Work and independent panels overlap")
    for name, panel in panels.items():
        checked(folder / name, panel["sha256"])
    return panels


def report(panels, lines, *, historical=False):
    truth = {name: panel["nutrition"] for name, panel in panels.items()}
    rows = [json.loads(line.split("measurement=", 1)[1]) for line in lines if "measurement=" in line]
    if historical:
        rows = [row for row in rows if row["file"] in truth]
    if any("error" in row for row in rows):
        raise ValueError("OCR did not finish")
    result = score(truth, rows)
    times = [row["ocrMs"] for row in rows if not row.get("noSuggestion")]
    result["median_ocr_ms"] = statistics.median(times) if times else None
    result["no_suggestion"] = len(rows) - len(times)
    result["files"] = len(rows)
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--historical", action="store_true", help="Rescore older logs containing other photos")
    parser.add_argument("logs", nargs="*", type=Path)
    args = parser.parse_args()
    panels = working_panels()
    if not args.logs:
        print(",".join(sorted(panels)))
    for path in args.logs:
        lines = path.read_text(encoding="utf-8").splitlines()
        print(path.name, json.dumps(report(panels, lines, historical=args.historical)))


if __name__ == "__main__":
    main()
