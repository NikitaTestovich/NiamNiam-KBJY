package com.niamniam.kbjy.data

/** Stable source names are persisted by Room. */
enum class FoodSource(val license: String? = null) {
    USDA_FNDDS("CC0-1.0"),
    FNDDS_INGREDIENT("CC0-1.0"),
    PRODUCER_LABEL,
    // Preserve enum values for historical diary rows and saved barcode mappings.
    USDA_SR28("CC0-1.0"),
    USDA_BRANDED("CC0-1.0"),
    OPEN_FOOD_FACTS("ODbL-1.0 / DbCL-1.0"),
    SWEDISH_FOOD_AGENCY("CC BY 4.0"),
    BLS("CC BY 4.0"),
    COFID("OGL 3.0"),
    NIAMNIAM_REFERENCE_RECIPE,
    SHARED_CATALOG,
    LOCAL_MANUAL,
    LOCAL_LABEL,
    LOCAL_RECIPE,
    LEGACY_UNKNOWN,
}
