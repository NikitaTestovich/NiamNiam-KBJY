import json
from decimal import Decimal, ROUND_HALF_UP
from unittest import TestCase

from data.build_reference_recipes import ASSETS, build_recipe, build_catalog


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
        self.assertGreaterEqual(len(recipes), 1166)

    def test_all_bundled_dishes_match_source_and_search_fixtures(self):
        controls = ASSETS.parents[1] / "androidTest/assets"
        names = {line.split("\t")[1] for path in controls.glob("recipes-075*.tsv")
                 for line in path.read_text(encoding="utf-8").splitlines()}
        self.assertEqual(1000, len(names))
        source = {}
        for label, filename, key in [
            ("USDA FNDDS 2021–2023", "fndds_2021_2023.json", "fdcId"),
            ("FNDDS ingredients", "fndds_ingredients.json", "id"),
        ]:
            raw = json.loads((ASSETS / filename).read_text(encoding="utf-8"), parse_float=Decimal)
            source.update({(label, item[key]): item for item in raw["foods"]})
        catalog = json.loads((ASSETS / "reference_recipes.json").read_text(encoding="utf-8"), parse_float=Decimal)
        cards = {item["nameRu"] + " / " + item["nameEn"]: item for item in catalog["foods"]}
        self.assertEqual(names, set(list(cards)[166:1166]))
        def composition(card):
            return frozenset((p["source"], p["id"]) for p in card["ingredients"])

        seen = {composition(card) for title, card in cards.items() if title not in names}
        for name, card in cards.items():
            with self.subTest(name=name):
                parts = card["ingredients"]
                if name in names:
                    signature = composition(card)
                    self.assertEqual(len(parts), len(signature))
                    self.assertNotIn(signature, seen)
                    seen.add(signature)
                    self.assertIn("assembledWeightGrams", card)
                if "cookedYield" in card:
                    weight = card["cookedYield"]["grams"]
                    self.assertNotIn("assembledWeightGrams", card)
                else:
                    weight = sum(p["grams"] for p in parts)
                    self.assertEqual(weight, card["assembledWeightGrams"])
                self.assertGreater(weight, 0)
                for part in parts:
                    self.assertEqual(source[part["source"], part["id"]]["nameEn"], part["sourceNameEn"])
                for key in ("calories", "protein", "fat", "carbohydrate"):
                    total = sum(Decimal(source[p["source"], p["id"]][key]) * p["grams"] for p in parts)
                    self.assertEqual((total / weight).quantize(Decimal("0.01"), rounding=ROUND_HALF_UP), card[key])

    def test_retired_rice_has_a_butter_recipe_and_no_dependents(self):
        recipes = build_catalog()["foods"]
        rice = next(row for row in recipes if row["id"] == "assembled-rice-vegetable")
        self.assertEqual({2708408, 2709664, 2709962, 2710155}, {p["id"] for p in rice["ingredients"]})
        for row in recipes:
            for part in row["ingredients"]:
                self.assertNotEqual(("USDA FNDDS 2021–2023", 2709007), (part["source"], part["id"]), row["id"])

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
