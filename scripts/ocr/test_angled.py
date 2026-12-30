import json
import unittest
from unittest.mock import patch

from angled import arguments, evaluate, samples
from corpus import summarize


def log(*rows):
    return "".join("measurement=" + json.dumps(row) + "\n" for row in rows) + "OK (1 test)"


class AngledTests(unittest.TestCase):
    def setUp(self):
        self.truth = dict(basis="PER_100_GRAMS", kcal=100, protein=5, fat=4, carbs=11)
        self.panel = dict(file="1-1.jpg", split="work", language="ru", sha256="test",
                          nutrition=self.truth, crop=[0, 0, 1, 1], corners=[.1, 0, .9, 0, 0, 1, 1, 1])
        self.photos = {"1-1.jpg": self.panel}

    def test_inventory_counts_a_product_once_and_keeps_code_only_photos_out_of_panels(self):
        panel = dict(self.panel, note="panel", file="4600494687273-1.jpg")
        code = dict(file="4600494687273-2.jpg", split="work", sha256="code", note="code", ean="4600494687273")
        blank = dict(file="2-1.jpg", split="control", sha256="blank", note="negative", language="ru")
        rows = [panel, code, blank, dict(code, file="4810268024313-1.jpg", sha256="third", ean="4810268024313"),
                dict(blank, file="4-1.jpg", sha256="cut", note="excluded")]
        self.assertEqual(dict(products=3, splits={"work": 2, "control": 1}, panels=1, codes=2,
                              codes_only=1, negatives=1, excluded_photos=1), summarize(rows))
        for bad in [dict(code, split="control"), dict(code, file="4-2.jpg", sha256="test"),
                    dict(code, ean="4810268024313"),
                    dict(code, file="4600494687274-2.jpg", ean="4600494687274"),
                    dict(panel, language="de"), dict(panel, crop_only=True, crop=[]),
                    dict(panel, nutrition={"basis": "PER_SERVING", "fat": 0})]:
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                summarize([panel, bad] if bad["note"] == "code" else [bad])

    @patch("angled.inventory")
    @patch("angled.checked")
    def test_only_new_work_photos_reach_the_additional_run(self, checked, inventory):
        panel = dict(self.panel, series="additional", note="panel")
        inventory.return_value = [panel, dict(panel, split="archive", file="2-1.jpg"),
                                  dict(panel, split="control", file="3-1.jpg"),
                                  dict(panel, series="partial", file="4-1.jpg"),
                                  dict(series="additional", split="work", note="code", file="5-1.jpg")]
        self.assertEqual({"1-1.jpg": panel}, samples("fixed", "additional"))
        checked.assert_called_once()
        with self.assertRaises(ValueError):
            samples("fixed", "unknown")

    @patch("angled.checked")
    def test_only_reviewed_work_photos_reach_android(self, checked):
        records = [self.panel, dict(self.panel, file="2-1.jpg", split="control"),
                   dict(self.panel, file="3-1.jpg", language="de"),
                   dict(self.panel, file="4607037120013-2.jpg", corners=[])]
        checked.side_effect = [json.dumps(records), b"photo"]
        self.assertEqual(self.photos, samples("full"))
        checked.side_effect = [json.dumps(records), b"photo", b"strip"]
        self.assertEqual(2, len(samples("fixed")))

    @patch("angled.checked")
    def test_partial_series_limits_multilingual_photos_to_reviewed_crops(self, checked):
        english = dict(self.panel, language="en")
        bilingual = dict(self.panel, language="ru/en", file="2-1.jpg", crop_only=True)
        records = json.dumps([english, bilingual, dict(self.panel, split="control", file="3-1.jpg"),
                              dict(self.panel, language="de", file="4-1.jpg")])
        checked.side_effect = [records, b"photo", records, b"photo", b"crop", "[]"]
        self.assertEqual(["1-1.jpg"], list(samples("full", "partial")))
        self.assertEqual(["1-1.jpg", "2-1.jpg"], list(samples("fixed", "partial")))
        with self.assertRaises(ValueError):
            samples("corners", "partial")

    def test_only_matching_manual_correction_counts(self):
        args = arguments("corners", self.photos)
        self.assertEqual("1-1.jpg:0:0:1:1:0.1:0:0.9:0:0:1:1:1", args[-1])
        row = dict(file="1-1.jpg", crop=self.panel["crop"], corners=self.panel["corners"],
                   correctionMs=0, ocrMs=5, **self.truth)
        self.assertEqual(4, evaluate("corners", self.photos, log(row))["correct"])
        for change in (dict(crop=[]), dict(corners=[]), dict(tiltMs=1), dict(error="decode")):
            with self.subTest(change=change), self.assertRaises(ValueError):
                evaluate("corners", self.photos, log(dict(row, **change)))

    def test_no_table_cannot_contribute_values_or_inflate_denominator(self):
        photos = dict(self.photos, **{"2-1.jpg": dict(note="negative")})
        panel = dict(file="1-1.jpg", ocrMs=2, basis=self.truth["basis"], kcal=98)
        blank = dict(file="2-1.jpg", ocrMs=2)
        result = evaluate("full", photos, log(panel, blank))
        self.assertEqual((1, 3, 1), (result["wrong"], result["missing"], result["negatives"]))
        for invalid in (log(panel), log(panel, panel), log(panel, dict(blank, fat=0)),
                        log(panel, dict(blank, basis="PER_100_GRAMS"))):
            with self.assertRaises(ValueError):
                evaluate("full", photos, invalid)

    def test_baseline_rejects_empty_wrong_and_lost_values_even_with_ok(self):
        photos = {str(i): self.panel for i in range(3)}
        rows = [dict(file=name, ocrMs=5, **self.truth) for name in photos]
        baseline = log(*rows)
        empty = log(*(dict(file=name, ocrMs=5) for name in photos))
        self.assertEqual(12, evaluate("full", photos, empty)["missing"])
        self.assertEqual(12, evaluate("full", photos, baseline, baseline=baseline)["correct"])
        for bad in (empty, log(*rows[1:]), *(log(dict(rows[0], **change), *rows[1:]) for change in
                    (dict(error="OCR"), dict(protein=4, fat=5), dict(fat=None), dict(basis="PER_SERVING")))):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                evaluate("full", photos, bad, baseline=baseline)

    def test_search_miss_counts_four_missing_fields(self):
        miss = dict(file="1-1.jpg", searchMs=3, noSuggestion=True)
        result = evaluate("find", self.photos, log(miss))
        self.assertEqual((1, 4), (result["no_suggestion"], result["missing"]))
        with self.assertRaises(ValueError):
            evaluate("find", self.photos, log(dict(miss, protein=5)))
