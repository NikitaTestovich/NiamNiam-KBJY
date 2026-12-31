import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from measure import checked
from score import score
from paddle_cpu import layout


class BenchmarkTests(unittest.TestCase):
    def setUp(self):
        self.label = dict(file="a", basis="PER_100_GRAMS", kcal=60, protein=3, fat=0, carbs=12)
        self.truth = {"a": self.label}

    def test_wrong_column_invalidates_matching_digits(self):
        result = score(self.truth, [dict(self.label, basis="PER_SERVING")])
        self.assertEqual((0, 4, 1), (result["correct"], result["wrong"], result["wrong_basis"]))

    def test_zero_missing_and_wrong_are_distinct(self):
        result = score(self.truth, [dict(self.label, protein=None, carbs=1.2)])
        self.assertEqual((2, 1, 1, 0), tuple(result[k] for k in ("correct", "missing", "wrong", "complete")))
        self.assertEqual(1, score(self.truth, [self.label])["complete"])

    def test_unprinted_field_is_not_a_zero_or_a_missed_reading(self):
        partial = dict(self.label, fat=None)
        truth = {"a": partial}
        result = score(truth, [partial])
        self.assertEqual((3, 0, 0, 1), tuple(result[k] for k in ("correct", "wrong", "missing", "complete")))
        self.assertEqual(1, score(truth, [dict(partial, protein=None)])["missing"])
        unexpected = score(truth, [self.label])
        self.assertEqual([["a", "fat", 0, None]], unexpected["errors"])
        self.assertEqual((3, 1, 0, 0), tuple(unexpected[k] for k in ("correct", "wrong", "missing", "complete")))
        self.assertEqual(1, score(self.truth, [partial])["missing"])

    def test_incomplete_or_duplicate_run_rejected(self):
        for rows in ([], [self.label, self.label]):
            with self.assertRaises(ValueError):
                score(self.truth, rows)

    def test_changed_input_is_rejected(self):
        with TemporaryDirectory() as directory:
            photo = Path(directory) / "photo.jpg"
            photo.write_bytes(b"unexpected data")
            with self.assertRaises(ValueError):
                checked(photo, "0" * 64)

    def test_layout_filters_noise_and_groups_nearby_words(self):
        lines = [[100, 10, 30, 10, .8, "5 g"], [20, 12, 30, 10, .9, "Protein"],
                 [70, 13, 30, 10, .1, "7"], [20, 30, 30, 10, .9, "Fat 0 g"]]
        self.assertEqual("Protein 5 g\nFat 0 g", layout(lines))


if __name__ == "__main__":
    unittest.main()
