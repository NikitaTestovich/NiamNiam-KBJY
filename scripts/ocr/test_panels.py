import json
import unittest
from unittest.mock import patch

from measure import LABEL_LANGUAGES, inputs
from panels import REVIEWED, report, select_panels, working_panels


class PanelTests(unittest.TestCase):
    def setUp(self):
        self.nutrition = dict(basis="PER_100_GRAMS", kcal=100, fat=0, protein=5, carbs=20)
        self.photos = [dict(file=name, sha256=digest, nutrition=self.nutrition.copy())
                       for name, (_, digest) in REVIEWED.items()]
        self.product = dict(status="Полная таблица", split="work", photos=self.photos)

    def test_only_reviewed_images_enter_work_set(self):
        self.photos.append(dict(file="other.jpg", language="en", nutrition=self.nutrition))
        selected = select_panels([self.product])
        self.assertEqual(set(REVIEWED), set(selected))
        self.assertEqual(["en"] + ["ru"] * 5, sorted(p["language"] for p in selected.values()))
        self.assertEqual(0, next(iter(selected.values()))["nutrition"]["fat"])

    def test_changed_files_and_other_languages_require_review(self):
        for change in (dict(sha256="0" * 64), dict(language="de"), dict(language="ru/kk"),
                       dict(nutrition=dict(self.nutrition, protein=None))):
            photos = [dict(self.photos[0], **change), *self.photos[1:]]
            with self.subTest(change=change), self.assertRaises(ValueError):
                select_panels([dict(self.product, photos=photos)])

    def test_rejects_missing_duplicate_or_control_data(self):
        for registry in ([self.product, self.product], [dict(self.product, split="control")],
                         [dict(self.product, status="Часть полей")]):
            with self.assertRaises(ValueError):
                select_panels(registry)

    @patch("measure.checked")
    def test_frozen_labels_may_combine_only_russian_and_english(self, checked):
        self.assertEqual({"ru", "en", "ru/en"}, LABEL_LANGUAGES)
        for language in ("ru/en", "ru/ua", "en/de", "de", None):
            items = [dict(file=str(i), language="ru") for i in range(30)]
            items[-1]["language"] = language
            checked.side_effect = [json.dumps(items), json.dumps({r["file"]: [] for r in items})]
            if language == "ru/en":
                self.assertEqual(items, inputs()[0])
            else:
                with self.assertRaises(ValueError):
                    inputs()

        checked.side_effect = ["[]", "{}"]
        with self.assertRaisesRegex(ValueError, "Incomplete"):
            inputs()

    @patch("panels.inputs")
    @patch("panels.Path.read_text")
    def test_work_and_independent_photos_must_be_disjoint(self, read, independent):
        read.return_value = json.dumps([self.product])
        for duplicate in (self.photos[0], dict(self.photos[0], file="renamed.jpg")):
            independent.return_value = ([duplicate], {})
            with self.assertRaisesRegex(ValueError, "overlap"):
                working_panels()

    def test_only_explicit_historical_rescoring_can_drop_extra_photos(self):
        panels = select_panels([self.product])
        rows = [dict(file=n, ocrMs=100, **self.nutrition) for n in panels]
        def log(entries):
            return ["measurement=" + json.dumps(row) for row in entries]
        mixed = log(rows + [dict(file="extra.jpg", ocrMs=1, **self.nutrition)])
        with self.assertRaises(ValueError):
            report(panels, mixed)
        self.assertEqual(report(panels, log(rows)), report(panels, mixed, historical=True))
        self.assertEqual(24, report(panels, mixed, historical=True)["correct"])
        with self.assertRaises(ValueError):
            report(panels, log(rows[:-1]), historical=True)
        with self.assertRaises(ValueError):
            report(panels, log([dict(rows[0], error="decode"), *rows[1:]]))

    def test_missing_crop_is_not_an_ocr_reading(self):
        panels = select_panels([self.product])
        lines = ["measurement=" + json.dumps(dict(file=name, noSuggestion=True)) for name in panels]
        result = report(panels, lines)
        self.assertEqual((6, 24, None), (result["no_suggestion"], result["missing"], result["median_ocr_ms"]))
        lines[0] = "measurement=" + json.dumps(dict(file=next(iter(panels)), ocrMs=99, **self.nutrition))
        result = report(panels, lines)
        self.assertEqual((5, 20, 99), (result["no_suggestion"], result["missing"], result["median_ocr_ms"]))
