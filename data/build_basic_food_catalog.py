"""Build the offline bilingual basics collection from USDA FNDDS and its ingredient table."""

import argparse
import csv
import json
import math
from pathlib import Path


DATA = Path(__file__).resolve().parent
ASSETS = DATA.parent / "android/app/src/main/assets"
NUTRIENTS = ("calories", "protein", "fat", "carbohydrate")


def build() -> dict:
    ingredients = json.loads((ASSETS / "fndds_ingredients.json").read_text(encoding="utf-8"))
    fndds = json.loads((ASSETS / "fndds_2021_2023.json").read_text(encoding="utf-8"))
    nutrients_by_source = {
        "USDA_FNDDS": {
            str(food["fdcId"]): (food["nameEn"], [food[key] for key in NUTRIENTS])
            for food in fndds["foods"]
        },
        "FNDDS_INGREDIENT": {
            str(food["id"]): (food["nameEn"], [food[key] for key in NUTRIENTS])
            for food in ingredients["foods"]
        },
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
            "FNDDS_INGREDIENT": ingredients["sha256"],
        },
        "foods": foods,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    target = ASSETS / "basic_foods_060.json"
    rendered = json.dumps(build(), ensure_ascii=False, indent=2) + "\n"
    if args.check:
        if target.read_text(encoding="utf-8") != rendered:
            raise SystemExit("Offline basics collection is out of date")
    else:
        target.write_text(rendered, encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
