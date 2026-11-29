import json
import math
from pathlib import Path
import unittest


ASSETS = Path(__file__).resolve().parents[2] / "android/app/src/main/assets"
NUTRIENTS = ("calories", "protein", "fat", "carbohydrate")


class BasicFoodCatalogTest(unittest.TestCase):
    def test_has_unique_bilingual_source_cards_with_complete_nutrition(self):
        catalog = json.loads((ASSETS / "basic_foods_060.json").read_text(encoding="utf-8"))
        foods = catalog["foods"]
        self.assertEqual("100 g of edible portion", catalog["basis"])
        for group, minimum in (("vegetable", 20), ("fruit", 40), ("nut", 15)):
            self.assertGreaterEqual(sum(food["group"] == group for food in foods), minimum)
        self.assertEqual(len(foods), len({food["nameRu"].casefold() for food in foods}))
        self.assertEqual(len(foods), len({(food["source"], food["sourceRecordId"]) for food in foods}))
        for food in foods:
            with self.subTest(food=food["nameRu"]):
                self.assertTrue(food["nameRu"].strip() and food["nameEn"].strip())
                self.assertIn(food["source"], ("USDA_FNDDS", "USDA_SR28"))
                self.assertTrue(food["sourceRecordId"].isascii() and food["sourceRecordId"].isdigit())
                for nutrient in NUTRIENTS:
                    self.assertTrue(math.isfinite(food[nutrient]) and food[nutrient] >= 0)

    def test_existing_fndds_values_are_used_without_recalculation(self):
        catalog = json.loads((ASSETS / "basic_foods_060.json").read_text(encoding="utf-8"))
        original = json.loads((ASSETS / "fndds_2021_2023.json").read_text(encoding="utf-8"))
        source = {str(food["fdcId"]): food for food in original["foods"]}
        for food in catalog["foods"]:
            if food["source"] == "USDA_FNDDS":
                for nutrient in NUTRIENTS:
                    self.assertEqual(source[food["sourceRecordId"]][nutrient], food[nutrient])


if __name__ == "__main__":
    unittest.main()
