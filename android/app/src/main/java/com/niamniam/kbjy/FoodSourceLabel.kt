package com.niamniam.kbjy

import com.niamniam.kbjy.data.FoodSource

internal fun FoodSource.label(english: Boolean): String = when (this) {
    FoodSource.LOCAL_RECIPE -> if (english) "My recipe" else "Мой рецепт"
    FoodSource.LOCAL_LABEL -> if (english) "From label" else "По этикетке"
    FoodSource.LOCAL_MANUAL -> if (english) "My product" else "Мой продукт"
    FoodSource.LEGACY_UNKNOWN -> if (english) "Not specified" else "Не указан"
    FoodSource.PRODUCER_LABEL -> if (english) "Manufacturer label" else "Этикетка производителя"
    FoodSource.SHARED_CATALOG -> if (english) "Shared catalog" else "Общий каталог"
    FoodSource.NIAMNIAM_REFERENCE_RECIPE -> if (english) "NiamNiam recipe" else "Рецепт NiamNiam"
    FoodSource.USDA_FNDDS -> "USDA FNDDS"
    FoodSource.FNDDS_INGREDIENT -> if (english) "FNDDS ingredients" else "Ингредиенты FNDDS"
    FoodSource.USDA_SR28 -> "USDA SR28"
    FoodSource.USDA_BRANDED -> "USDA Branded"
    FoodSource.OPEN_FOOD_FACTS -> "Open Food Facts"
    FoodSource.SWEDISH_FOOD_AGENCY -> if (english) "Swedish Food Agency" else "Агентство по продовольствию Швеции"
    FoodSource.BLS -> if (english) "German food database (BLS)" else "База продуктов Германии (BLS)"
    FoodSource.COFID -> if (english) "UK food database (CoFID)" else "База продуктов Великобритании (CoFID)"
}
