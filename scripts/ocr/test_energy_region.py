import unittest

from energy_region import diagnostic_words, energy_region


class EnergyRegionTest(unittest.TestCase):
    words = [("Энергетическая", (10, 40, 100, 60)), ("(калорийность)", (12, 58, 95, 78)),
             ("цифры", (160, 42, 185, 61)), ("ниже", (110, 82, 195, 106))]

    def test_selects_value_column_and_clips_to_frame(self):
        self.assertEqual(energy_region(self.words, 190, 80), (130, 35, 190, 80))

    def test_requires_unambiguous_heading_and_aligned_values(self):
        for words in [self.words[:2], self.words[1:], self.words + self.words[:1],
                      [self.words[0], ("калорийность", (10, 98, 95, 110)), self.words[2]]]:
            self.assertIsNone(energy_region(words, 200, 120))

    def test_reads_word_boxes_with_decimal_comma(self):
        self.assertEqual(diagnostic_words("TableLine(text=62,8, left=2, top=3, right=7, bottom=8)"),
                         [("62,8", (2, 3, 7, 8))])
