"""Verify the frozen 0.75 packaging inventory without running OCR on the reserve."""
import json
from collections import Counter

from measure import LABEL_LANGUAGES, ROOT, checked
from score import FIELDS

DATA = ROOT / ".android"


def inventory():
    return json.loads(checked(DATA / "075/review/corpus.json",
        "557eaf0c2997239f60abf7ede91eac6e23de11ebf30721960843c7caed64b2e8")) + json.loads(
            checked(DATA / "075/review/reserve/angles-reference.json",
                    "750bedc486866303564029edee30b860bb34e178719dd1250064fc9f3aef8fd7")) + json.loads(
            checked(DATA / "075/review/reserve/ean-reference.json",
                    "df92c5799c416f72456079278c1b524974a2fcbb8cf680ff57e075ef791f765a"))


def summarize(rows):
    products, digests = {}, set()
    panels, negatives, codes = set(), set(), set()
    excluded = 0
    for r in rows:
        name, split = r["file"], r["split"]
        product = name.split("-")[0]
        if split not in ("work", "archive", "control") or products.setdefault(product, split) != split:
            raise ValueError(f"Unclear split or reused product: {name}")
        digest = r["sha256"].lower()
        if digest in digests:
            raise ValueError(f"Duplicate photo: {name}")
        digests.add(digest)
        if r["note"] == "excluded":
            excluded += 1
            continue
        if "ean" in r:
            ean = r["ean"]
            if (ean != product or len(ean) != 13 or not ean.isascii() or not ean.isdigit()
                    or sum(int(c) * (3 if i % 2 else 1) for i, c in enumerate(ean)) % 10):
                raise ValueError(f"Invalid or mismatched EAN-13: {name}")
        has_code = bool(r.get("codes") or r.get("ean"))
        if has_code:
            codes.add(product)
        if r["note"] == "code" and has_code:
            continue
        if r.get("language") not in LABEL_LANGUAGES or (r.get("crop_only") and not r.get("crop")):
            raise ValueError(f"Unverified label: {name}")
        reference = r.get("nutrition", {})
        if r["note"] == "negative" and "nutrition" not in r:
            negatives.add(product)
        elif (r["note"] == "panel" and reference.get("basis") in
              ("PER_100_GRAMS", "PER_100_MILLILITERS", "PER_SERVING")
              and all(k in reference for k in FIELDS) and any(reference[k] is not None for k in FIELDS)):
            panels.add(product)
        else:
            raise ValueError(f"Missing reference: {name}")
    selected = panels | negatives | codes
    return dict(products=len(selected), splits=dict(Counter(products[p] for p in selected)),
                panels=len(panels), negatives=len(negatives), codes=len(codes),
                codes_only=len(codes - panels - negatives), excluded_photos=excluded)


if __name__ == "__main__":
    records = inventory()
    for row in records:
        checked(DATA / row["folder"] / row["file"], row["sha256"])
    print(json.dumps(summarize(records), sort_keys=True))
