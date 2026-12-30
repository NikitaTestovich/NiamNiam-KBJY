"""Score only values the Android parser would allow into the editor."""
import json
import math
import statistics
from measure import DATA, ENGINES, OUT, inputs

FIELDS = ("kcal", "protein", "fat", "carbs")


def score(truth, rows):
    if len(rows) != len(truth) or {r["file"] for r in rows} != set(truth):
        raise ValueError("Missing or repeated result")
    good = bad = missing = complete = correct_basis = wrong_basis = 0
    errors = []
    for row in rows:
        name = row["file"]
        expected = truth[name]
        same = row.get("basis") == expected["basis"]
        correct_basis += same
        wrong_basis += not same and row.get("basis") is not None
        before = missing + bad
        for key in FIELDS:
            value = row.get(key)
            if value is None:
                # An explicit null in the reference means the label omits this
                # nutrient. A printed zero still needs to be read.
                missing += expected[key] is not None
                continue
            if same and value == expected[key]:
                good += 1
            else:
                bad += 1
                errors.append([name, key, value, expected[key]])
        complete += same and missing + bad == before
    return dict(correct=good, wrong=bad, missing=missing,
                complete=complete, correct_basis=correct_basis, wrong_basis=wrong_basis, errors=errors)


def load_rows(engine):
    rows = []
    for line in (OUT / (engine + "-parsed.tsv")).read_text(encoding="utf8").splitlines():
        name, digest, elapsed, basis, *values = line.split("\t")
        row = dict(zip(FIELDS, map(json.loads, values), strict=True))
        row.update(file=name, digest=digest, ms=float(elapsed), basis=None if basis == "null" else basis)
        rows.append(row)
    return rows


def main():
    items, boxes = inputs()
    truth = {item["file"]: item for item in items}
    report = {}
    fingerprints = None
    for engine in ENGINES:
        rows = load_rows(engine)
        current = [(r["file"], r["digest"]) for r in rows]
        if fingerprints is not None and current != fingerprints:
            raise ValueError("Different input pixels or order")
        fingerprints = current
        times = sorted(r["ms"] for r in rows)
        result = score(truth, rows)
        result.update(json.loads((OUT / (engine + ".json")).read_text()))
        result.update(median_ms=statistics.median(times), p95_ms=times[math.ceil(.95*len(times))-1])
        report[engine] = result
    archive = (DATA / "grid-crop.log").read_text(encoding="utf-8-sig")
    previous = [json.loads(line.split("measurement=", 1)[1]) for line in archive.splitlines() if "measurement=" in line]
    if "OK (1 test)" not in archive or any("error" in r or r["crop"] != boxes[r["file"]] for r in previous):
        raise ValueError("Invalid 0.73 reference")
    report["android_073_archive"] = score(truth, previous)
    (OUT / "summary.json").write_text(json.dumps(report, indent=2), encoding="utf8")
    for engine, result in report.items():
        print(engine, {k: v for k, v in result.items() if k != "models"})


if __name__ == "__main__":
    main()
