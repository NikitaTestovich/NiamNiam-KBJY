package com.niamniam.kbjy.update

import androidx.room.withTransaction
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.DownloadedCatalogFood
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.data.FoodSource
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val MAX_CATALOG_BYTES = 2_000_000
private const val MAX_CATALOG_CARDS = 5_000
private const val CATALOG_ADDRESS =
    "https://raw.githubusercontent.com/$RELEASE_REPOSITORY/main/catalog/public-catalog.json"

private val proposalId = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")
private val publicCardKeys = setOf("id", "name", "unit", "kcal", "protein", "fat", "carbs")

internal data class SharedCatalogFood(val id: String, val food: Food)
internal data class CatalogSnapshot(val revision: Long, val foods: List<SharedCatalogFood>)
internal data class AvailableCatalog(val snapshot: CatalogSnapshot, val newCount: Int)

internal class CatalogChangedException : IOException()

internal fun parseCatalogSnapshot(body: String): CatalogSnapshot {
    val json = JSONObject(body)
    require(json.keys().asSequence().toSet() == setOf("schemaVersion", "revision", "cards"))
    require(json.get("schemaVersion") == 1)
    val revision = json.get("revision")
    require(revision is Int || revision is Long)
    val revisionNumber = (revision as Number).toLong()
    require(revisionNumber > 0)
    val cards = json.getJSONArray("cards")
    require(cards.length() <= MAX_CATALOG_CARDS)
    val ids = mutableSetOf<String>()
    return CatalogSnapshot(revisionNumber, List(cards.length()) { index ->
        val card = cards.getJSONObject(index)
        require(card.keys().asSequence().toSet() == publicCardKeys)
        val id = card.get("id") as? String ?: throw IllegalArgumentException("Invalid proposal ID")
        require(proposalId.matches(id) && ids.add(id))
        val name = card.get("name") as? String ?: throw IllegalArgumentException("Invalid name")
        require(name.isNotBlank() && name.length <= 120 && name.none(Char::isISOControl))
        val unit = card.get("unit") as? String ?: throw IllegalArgumentException("Invalid unit")
        require(unit == "g" || unit == "ml")
        SharedCatalogFood(id, Food(
            name = name.trim(),
            unit = unit,
            caloriesPer100 = card.nutrition("kcal", 1000.0),
            proteinPer100 = card.nutrition("protein", 100.0),
            fatPer100 = card.nutrition("fat", 100.0),
            carbohydratePer100 = card.nutrition("carbs", 100.0),
            defaultIsDrink = unit == "ml",
            source = FoodSource.SHARED_CATALOG,
            sourceRecordId = id,
        ))
    })
}

private fun JSONObject.nutrition(key: String, max: Double): Double {
    val value = get(key) as? Number ?: throw IllegalArgumentException("Invalid nutrition")
    return value.toDouble().also { require(it in 0.0..max) }
}

internal class CatalogUpdates(
    private val database: DiaryDatabase,
    private val fetch: suspend () -> String = ::downloadPublicCatalog,
) {
    private val downloads = database.downloadedCatalogDao()

    suspend fun check(): AvailableCatalog? {
        val snapshot = load()
        val installed = downloads.proposalIds().toSet()
        val count = snapshot.foods.count { it.id !in installed }
        return if (count > 0) AvailableCatalog(snapshot, count) else null
    }

    suspend fun download(update: AvailableCatalog): Int {
        val snapshot = load()
        if (snapshot != update.snapshot) throw CatalogChangedException()
        return database.withTransaction {
            val installed = downloads.proposalIds().toSet()
            val newFoods = snapshot.foods.filterNot { it.id in installed }
            for ((id, food) in newFoods) {
                val foodId = database.diaryDao().insertFood(food)
                downloads.insertDownload(DownloadedCatalogFood(id, foodId))
            }
            newFoods.size
        }
    }

    private suspend fun load(): CatalogSnapshot {
        val content = fetch()
        return withContext(Dispatchers.Default) { parseCatalogSnapshot(content) }
    }
}

private suspend fun downloadPublicCatalog(): String = withContext(Dispatchers.IO) {
    val connection = URL(CATALOG_ADDRESS).openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        if (connection.responseCode != 200) throw IOException("Catalog unavailable")
        connection.inputStream.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > MAX_CATALOG_BYTES - output.size()) throw IOException("Catalog is too large")
                output.write(buffer, 0, count)
            }
            output.toString(Charsets.UTF_8.name())
        }
    } finally {
        connection.disconnect()
    }
}
