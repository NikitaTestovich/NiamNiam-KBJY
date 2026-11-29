"""Build the offline bilingual basics collection from USDA FNDDS and SR28."""

import argparse
import csv
from hashlib import sha256
import json
import math
from pathlib import Path
from zipfile import ZipFile


DATA = Path(__file__).resolve().parent
ASSETS = DATA.parent / "android/app/src/main/assets"
SR28_SHA256 = "39df5c0516a7d343ffb043bb5542ab8c29f2c9998c93608e7fd3feca82ce1cef"
NUTRIENTS = ("calories", "protein", "fat", "carbohydrate")


def sr28_nutrients(archive: Path) -> dict:
    if sha256(archive.read_bytes()).hexdigest() != SR28_SHA256:
        raise ValueError("SR28 archive SHA-256 does not match the reviewed release")
    with ZipFile(archive) as source:
        rows = csv.reader(source.read("ABBREV.txt").decode("latin-1").splitlines(), delimiter="^", quotechar="~")
        # ABBREV layout: NDB number, description, water, energy, protein, total lipid,
        # ash, carbohydrate by difference. Values refer to 100 g of edible portion.
        return {row[0]: (row[1], [row[3], row[4], row[5], row[7]]) for row in rows}


def build(archive: Path) -> dict:
    fndds = json.loads((ASSETS / "fndds_2021_2023.json").read_text(encoding="utf-8"))
    nutrients_by_source = {
        "USDA_FNDDS": {
            str(food["fdcId"]): (food["nameEn"], [food[key] for key in NUTRIENTS])
            for food in fndds["foods"]
        },
        "USDA_SR28": sr28_nutrients(archive),
    }
    foods = []
    with (DATA / "basic-foods-060.tsv").open(encoding="utf-8", newline="") as source:
        for card in csv.DictReader(source, delimiter="\t"):
            name, raw_values = nutrients_by_source[card["source"]][card["sourceRecordId"]]
            values = [float(value) for value in raw_values]
            if not all(math.isfinite(value) and value >= 0 for value in values):
                raise ValueError(f"Invalid nutrition for {name}")
            foods.append(dict(card, sourceName=name) | dict(zip(NUTRIENTS, values)))
    return {
        "basis": "100 g of edible portion",
        "sourceArchives": {
            "USDA_FNDDS": fndds["archiveSha256"],
            "USDA_SR28": SR28_SHA256,
        },
        "foods": foods,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("sr28_archive", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    target = ASSETS / "basic_foods_060.json"
    rendered = json.dumps(build(args.sr28_archive), ensure_ascii=False, indent=2) + "\n"
    if args.check:
        if target.read_text(encoding="utf-8") != rendered:
            raise SystemExit("Offline basics collection is out of date")
    else:
        target.write_text(rendered, encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
