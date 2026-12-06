package com.niamniam.kbjy.profile

import com.niamniam.kbjy.GoalCalculator
import com.niamniam.kbjy.MacroGoals
import org.json.JSONObject
import kotlin.math.abs

internal data class WelcomeDraft(
    val step: Int = 1,
    val language: AppLanguage? = null,
    val sex: Sex? = null,
    val age: String = "",
    val height: String = "",
    val weight: String = "",
    val activity: Double? = null,
    val calories: String = "",
    val water: String = "",
    val macroMode: MacroMode = MacroMode.GRAMS,
    val protein: String = "",
    val fat: String = "",
    val carbs: String = "",
    private val otherProtein: String = "",
    private val otherFat: String = "",
    private val otherCarbs: String = "",
) {
    val percentTotal: Double?
        get() {
            if (macroMode != MacroMode.PERCENT) return null
            val entries = listOf(protein, fat, carbs).map { number(it)?.takeIf { value -> value >= 0 } }
            return if (entries.all { it != null }) entries.filterNotNull().sum().takeIf(Double::isFinite) else null
        }

    fun switchMacroMode(mode: MacroMode): WelcomeDraft = if (macroMode == mode) this else copy(
        macroMode = mode, protein = otherProtein, fat = otherFat, carbs = otherCarbs,
        otherProtein = protein, otherFat = fat, otherCarbs = carbs,
    )

    val profile: Profile?
        get() {
            val chosenLanguage = language ?: return null
            val chosenSex = sex ?: return null
            val years = age.trim().toIntOrNull()?.takeIf { it > 0 } ?: return null
            val heightCm = positiveNumber(height) ?: return null
            val weightKg = positiveNumber(weight) ?: return null
            val factor = activity?.takeIf { it.isFinite() && it > 0 } ?: return null
            return Profile(chosenSex, years, heightCm, weightKg, factor, chosenLanguage, AppTheme.LIGHT)
        }

    val estimatedMaintenance: Double?
        get() = profile?.let {
            estimateRestingEnergy(it.weightKg, it.heightCm, it.age, it.sex)
                ?.times(it.activityFactor)?.takeIf { estimate -> estimate.isFinite() && estimate > 0 }
        }

    fun goal(skipMacros: Boolean = false): DailyGoal? {
        val dailyCalories = positiveNumber(calories) ?: return null
        val dailyWater = positiveNumber(water)
        if (water.isNotBlank() && dailyWater == null) return null
        if (skipMacros) return DailyGoal(dailyCalories, 0.0, 0.0, 0.0, dailyWater, hasMacroGoals = false)
        val p = number(protein)?.takeIf { it >= 0 } ?: return null
        val f = number(fat)?.takeIf { it >= 0 } ?: return null
        val c = number(carbs)?.takeIf { it >= 0 } ?: return null
        val macros = if (macroMode == MacroMode.PERCENT) {
            if (abs(p + f + c - 100.0) >= 0.0001) return null
            GoalCalculator.macros(dailyCalories, p, f, c)
        } else MacroGoals(p, f, c)
        if (!listOf(macros.protein, macros.fat, macros.carbohydrate).all(Double::isFinite)) return null
        return DailyGoal(dailyCalories, macros.protein, macros.fat, macros.carbohydrate, dailyWater, macroMode)
    }

    fun canAdvance(): Boolean = when (step) {
        1 -> language != null && sex != null
        2 -> profile != null && positiveNumber(calories) != null
        3 -> positiveNumber(water) != null
        4 -> goal() != null
        else -> false
    }

    fun toJson(): JSONObject = JSONObject()
        .put("step", step)
        .put("language", language?.name)
        .put("sex", sex?.name)
        .put("age", age)
        .put("height", height)
        .put("weight", weight)
        .put("activity", activity)
        .put("calories", calories)
        .put("water", water)
        .put("macroMode", macroMode.name)
        .put("protein", protein)
        .put("fat", fat)
        .put("carbs", carbs)
        .put("otherProtein", otherProtein)
        .put("otherFat", otherFat)
        .put("otherCarbs", otherCarbs)

    companion object {
        fun fromJson(json: JSONObject) = WelcomeDraft(
            step = json.optInt("step", 1).coerceIn(1, 4),
            language = AppLanguage.entries.firstOrNull { it.name == json.optString("language") },
            sex = Sex.entries.firstOrNull { it.name == json.optString("sex") },
            age = json.optString("age"),
            height = json.optString("height"),
            weight = json.optString("weight"),
            activity = json.optDouble("activity").takeIf(Double::isFinite),
            calories = json.optString("calories"),
            water = json.optString("water"),
            macroMode = MacroMode.entries.firstOrNull { it.name == json.optString("macroMode") } ?: MacroMode.GRAMS,
            protein = json.optString("protein"),
            fat = json.optString("fat"),
            carbs = json.optString("carbs"),
            otherProtein = json.optString("otherProtein"),
            otherFat = json.optString("otherFat"),
            otherCarbs = json.optString("otherCarbs"),
        )
    }
}

private fun number(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf(Double::isFinite)

private fun positiveNumber(text: String): Double? = number(text)?.takeIf { it > 0 }
