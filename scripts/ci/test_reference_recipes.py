from unittest import TestCase

from data.build_reference_recipes import build_recipe, build_catalog


class ReferenceRecipesTest(TestCase):
    def setUp(self):
        self.sources = {
            "fixture": {
                1: {"nameEn": "Bread", "calories": 250, "protein": 8, "fat": 4, "carbohydrate": 45},
                2: {"nameEn": "Butter", "calories": 740, "protein": 0, "fat": 82, "carbohydrate": 0},
            },
        }
        self.recipe = {
            "id": "sandwich",
            "nameRu": "Бутерброд",
            "nameEn": "Sandwich",
            "ingredients": [
                {"source": "fixture", "id": 1, "grams": 40},
                {"source": "fixture", "id": 2, "grams": 10},
            ],
        }

    def test_both_languages_are_required(self):
        for field in ("nameRu", "nameEn"):
            with self.subTest(field=field), self.assertRaisesRegex(ValueError, field):
                build_recipe({**self.recipe, field: "  "}, self.sources)

    def test_rejects_nonfinite_and_negative_values(self):
        for value in (-1, float("nan"), float("inf")):
            self.sources["fixture"][1]["protein"] = value
            with self.assertRaisesRegex(ValueError, "invalid protein"):
                build_recipe(self.recipe, self.sources)

    def test_duplicate_record_ids_fail_before_calculation(self):
        with self.assertRaisesRegex(ValueError, "Duplicate reference recipe ID"):
            build_catalog([self.recipe, self.recipe])

    def test_nonnumeric_nutrient_identifies_the_field(self):
        self.sources["fixture"][1]["protein"] = "unknown"
        with self.assertRaisesRegex(ValueError, "invalid protein"):
            build_recipe(self.recipe, self.sources)

    def test_rejects_unknown_ingredient(self):
        self.recipe["ingredients"][0]["id"] = 99
        with self.assertRaises(KeyError):
            build_recipe(self.recipe, self.sources)

    def test_distinct_bilingual_recipes_and_complete_control_set(self):
        recipes = build_catalog()["foods"]
        for field in ("id", "nameRu", "nameEn"):
            keys = {row[field].casefold().replace("ё", "е").strip() for row in recipes}
            self.assertEqual(len(recipes), len(keys), field)
        self.assertGreaterEqual(len(recipes), 157)

    def test_normalizes_to_100_grams_and_retains_ingredient_sources(self):
        food = build_recipe(self.recipe, self.sources)
        self.assertEqual(food["assembledWeightGrams"], 50)
        self.assertEqual(food["calories"], 348)
        self.assertEqual(food["protein"], 6.4)
        self.assertEqual(food["fat"], 19.6)
        self.assertEqual(food["carbohydrate"], 36)
        self.assertEqual(food["ingredients"][1]["sourceNameEn"], "Butter")

    def test_rejects_non_positive_component_weight(self):
        self.recipe["ingredients"][0]["grams"] = 0
        with self.assertRaisesRegex(ValueError, "weight must be positive"):
            build_recipe(self.recipe, self.sources)

    def test_rejects_missing_nutrient_without_assigning_zero(self):
        del self.sources["fixture"][1]["protein"]
        with self.assertRaisesRegex(KeyError, "protein"):
            build_recipe(self.recipe, self.sources)

    def test_uses_published_cooked_yield_instead_of_ingredient_weight(self):
        self.recipe["cookedYield"] = {"grams": 40, "sourceUrl": "https://example.org/yield"}
        food = build_recipe(self.recipe, self.sources)
        self.assertEqual(food["cookedYield"]["grams"], 40)
        self.assertEqual(food["calories"], 435)
        self.assertEqual(food["protein"], 8)
        self.assertEqual(food["fat"], 24.5)
        self.assertEqual(food["carbohydrate"], 45)
        self.assertNotIn("assembledWeightGrams", food)

    def test_rejects_non_positive_cooked_yield(self):
        self.recipe["cookedYield"] = {"grams": 0, "sourceUrl": "https://example.org/yield"}
        with self.assertRaisesRegex(ValueError, "cooked yield must be positive"):
            build_recipe(self.recipe, self.sources)

    def test_requires_source_for_explicit_cooked_yield(self):
        self.recipe["cookedYield"] = {"grams": 40, "sourceUrl": ""}
        with self.assertRaisesRegex(ValueError, "cooked yield requires a source"):
            build_recipe(self.recipe, self.sources)
