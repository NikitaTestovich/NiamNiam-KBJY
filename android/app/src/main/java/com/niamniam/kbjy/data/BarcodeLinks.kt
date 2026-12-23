package com.niamniam.kbjy.data

import androidx.room.withTransaction

internal const val PERSONAL_PRODUCT = """
    foods.id > 0 AND foods.source NOT IN ('SHARED_CATALOG', 'LOCAL_RECIPE')
    AND NOT EXISTS (SELECT 1 FROM downloaded_catalog_foods WHERE foodId = foods.id)
    AND NOT EXISTS (SELECT 1 FROM recipes WHERE foodId = foods.id)
"""

internal sealed interface BarcodeChange {
    data object Saved : BarcodeChange
    data object AlreadyLinked : BarcodeChange
    data object Stale : BarcodeChange
    data class Conflict(val owner: Food) : BarcodeChange
}

internal suspend fun DiaryDatabase.changeBarcode(
    foodId: Long, oldCode: String?, newCode: String?, confirmedOwner: Long? = null,
): BarcodeChange = withTransaction {
    val dao = diaryDao()
    if (dao.personalProduct(foodId) == null) return@withTransaction BarcodeChange.Stale
    if (oldCode != null && dao.findByBarcode(oldCode)?.id != foodId) return@withTransaction BarcodeChange.Stale
    if (newCode == null) {
        if (oldCode == null || confirmedOwner != null) return@withTransaction BarcodeChange.Stale
        check(dao.removeBarcode(foodId, oldCode) == 1)
        return@withTransaction BarcodeChange.Saved
    }
    if (newCode.isBlank()) return@withTransaction BarcodeChange.Stale

    // Both representations share one owner. Never guess which of two legacy rows to move.
    val links = dao.barcodeLinks(newCode, StarterCatalog.alternateBarcode(newCode))
    if (links.size > 1) return@withTransaction BarcodeChange.Stale
    val current = links.singleOrNull()
    if (confirmedOwner != null && current?.foodId != confirmedOwner) return@withTransaction BarcodeChange.Stale
    if (current != null) {
        if (current.foodId == foodId) return@withTransaction BarcodeChange.AlreadyLinked
        val owner = dao.personalProduct(current.foodId) ?: return@withTransaction BarcodeChange.Stale
        if (confirmedOwner == null) return@withTransaction BarcodeChange.Conflict(owner)
        check(dao.removeBarcode(current.foodId, current.code) == 1)
    }
    if (oldCode != null) check(dao.removeBarcode(foodId, oldCode) == 1)
    dao.insertBarcode(FoodBarcode(newCode, foodId))
    BarcodeChange.Saved
}
