from unittest import TestCase

from data.audit_catalog_search import catalog_names, retired_ids, SOURCE


class CatalogVisibilityTest(TestCase):
    def test_retirement_requires_the_recipe(self):
        source = SOURCE.read_text(encoding="utf-8")
        self.assertEqual(set(), retired_ids(source, set()))
        self.assertEqual({("USDA_FNDDS", "2709007")},
                         retired_ids(source, {"assembled-rice-vegetable"}))

    def test_report_counts_only_visible_variants(self):
        usda, recipes = catalog_names().values()
        self.assertEqual(5486, len(usda))
        self.assertEqual(1166, len(recipes))
        self.assertFalse(any("Rice, white, with peas and carrots, fat added" in name for name in usda))
        self.assertTrue(any("Белый рис с морковью и горошком" in name for name in recipes))
        for title in ("Салат из огурцов со сметанной заправкой", "Салат из огурцов с уксусом"):
            self.assertTrue(any(name.startswith(title + " / ") for name in usda))
