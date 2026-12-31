package com.niamniam.kbjy.update

import android.content.Context
import androidx.room.withTransaction
import com.niamniam.kbjy.data.CatalogState
import com.niamniam.kbjy.data.CatalogBarcode
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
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

internal data class SharedCatalogFood(val id: String, val food: Food, val barcodes: List<String> = emptyList())
internal data class CatalogSnapshot(val revision: Long, val foods: List<SharedCatalogFood>, val schema: Int = 1)
internal data class CatalogChange(val id: String, val before: Food?, val after: Food,
    val oldCodes: List<String> = emptyList(), val newCodes: List<String> = emptyList())
internal class AvailableCatalog(val snapshot: CatalogSnapshot, val changes: List<CatalogChange>) {
    val newCount = changes.count { it.before == null }
    val changedCount = changes.size - newCount
}

internal class CatalogChangedException(val preview: AvailableCatalog?) : IOException()

internal fun parseCatalogSnapshot(body: String, expectedSchema: Int = 1): CatalogSnapshot {
    val json = JSONObject(body)
    require(json.keys().asSequence().toSet() == setOf("schemaVersion", "revision", "cards"))
    require(expectedSchema in 1..2 && json.get("schemaVersion") == expectedSchema)
    val fields = if (expectedSchema == 2) publicCardKeys + "barcodes" else publicCardKeys
    val barcodeKeys = mutableSetOf<String>()
    val revision = json.get("revision")
    require(revision is Int || revision is Long)
    val revisionNumber = (revision as Number).toLong()
    require(revisionNumber > 0)
    val cards = json.getJSONArray("cards")
    require(cards.length() <= MAX_CATALOG_CARDS)
    val ids = mutableSetOf<String>()
    return CatalogSnapshot(revisionNumber, List(cards.length()) { index ->
        val card = cards.getJSONObject(index)
        require(card.keys().asSequence().toSet() == fields)
        val codes = if (expectedSchema == 1) emptyList() else {
            val array = card.get("barcodes") as? org.json.JSONArray
                ?: throw IllegalArgumentException("Invalid product codes")
            require(array.length() <= 8)
            List(array.length()) { i ->
                val code = array.get(i)
                require(code is String && com.niamniam.kbjy.scanner.validCatalogBarcode(code))
                require(barcodeKeys.add(code.padStart(14, '0')))
                code
            }
        }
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
        ), codes.sorted())
    }, expectedSchema)
}

private fun JSONObject.nutrition(key: String, max: Double): Double {
    val value = get(key) as? Number ?: throw IllegalArgumentException("Invalid nutrition")
    return value.toDouble().also { require(it in 0.0..max) }
}

internal class CatalogTrustException : IOException()

internal fun verifyCatalog(bytes: ByteArray, signature: String, key: String): String {
    try {
        val decoder = Base64.getDecoder()
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(decoder.decode(key.trim())))
        val verifier = Signature.getInstance("SHA256withRSA")
        verifier.initVerify(publicKey)
        verifier.update(bytes)
        if (!verifier.verify(decoder.decode(signature.trim()))) throw CatalogTrustException()
        return bytes.decodeToString(throwOnInvalidSequence = true)
    } catch (_: Exception) {
        throw CatalogTrustException()
    }
}

internal class CatalogUpdates(
    private val database: DiaryDatabase,
    private val now: () -> Long = System::currentTimeMillis,
    private val fetch: suspend () -> String,
) {
    private val downloads = database.downloadedCatalogDao()

    private suspend fun saveRevision(snapshot: CatalogSnapshot, applied: Boolean) {
        val date = if (applied) now() else downloads.lastAppliedAtMillis()
        downloads.saveState(CatalogState(revision = snapshot.revision, lastAppliedAtMillis = date, catalogSchema = snapshot.schema))
    }

    suspend fun check(): AvailableCatalog? {
        val snapshot = load()
        return database.withTransaction {
            val changes = changes(snapshot)
            if (changes.isEmpty()) {
                saveRevision(snapshot, applied = false)
                null
            } else {
                AvailableCatalog(snapshot, changes)
            }
        }
    }

    private suspend fun changes(snapshot: CatalogSnapshot): List<CatalogChange> {
        val revision = downloads.revision() ?: 0L
        val schema = downloads.schema() ?: 1
        if (snapshot.revision < revision || snapshot.schema < schema) throw CatalogTrustException()
        val previous = downloads.barcodes().groupBy({ it.proposalId }, { it.code }).toMutableMap()
        val installed = downloads.installed().associateBy { it.sourceRecordId }
        val known = downloads.proposalIds().toSet()
        val changes = snapshot.foods.mapNotNull { card ->
            val codes = previous.remove(card.id).orEmpty()
            if (card.id !in known) return@mapNotNull CatalogChange(card.id, null, card.food, codes, card.barcodes)
            val old = installed[card.id] ?: return@mapNotNull null
            if (old.unit != card.food.unit) throw CatalogTrustException()
            val corrected = card.food.copy(id = old.id, defaultPortion = old.defaultPortion, defaultIsDrink = old.defaultIsDrink)
            if (old == corrected && codes == card.barcodes) null
            else CatalogChange(card.id, old, corrected, codes, card.barcodes)
        }.toMutableList()
        // A removed listing loses its public links, but its saved food remains available.
        for ((id, codes) in previous) {
            val old = installed[id] ?: continue
            changes.add(CatalogChange(id, old, old, codes))
        }
        if (snapshot.revision == revision && changes.any { schema == snapshot.schema || it.before != it.after }) {
            throw CatalogTrustException()
        }
        return changes
    }

    suspend fun download(update: AvailableCatalog): Int {
        val snapshot = load()
        if (snapshot.revision < update.snapshot.revision) throw CatalogTrustException()
        return database.withTransaction {
            val changes = changes(snapshot)
            if (snapshot != update.snapshot || (changes.isNotEmpty() && changes != update.changes)) {
                throw CatalogChangedException(if (changes.isEmpty()) null else AvailableCatalog(snapshot, changes))
            }
            val diary = database.diaryDao()
            for ((id, before, food) in changes) {
                if (before == null) {
                    downloads.insertDownload(DownloadedCatalogFood(id, diary.insertFood(food)))
                } else diary.updateFood(food)
            }
            if (changes.any { it.oldCodes != it.newCodes }) {
                val installed = downloads.installed().mapTo(mutableSetOf()) { it.sourceRecordId }
                downloads.clearBarcodes()
                downloads.insertBarcodes(snapshot.foods.filter { it.id in installed }.flatMap { item ->
                    item.barcodes.map { code -> CatalogBarcode(code.padStart(14, '0'), code, item.id) }
                })
            }
            saveRevision(snapshot, applied = changes.isNotEmpty())
            changes.size
        }
    }

    private suspend fun load(): CatalogSnapshot {
        val content = fetch()
        return withContext(Dispatchers.Default) {
            parseCatalogSnapshot(content, JSONObject(content).getInt("schemaVersion"))
        }
    }
}

internal suspend fun downloadPublicCatalog(context: Context): String = withContext(Dispatchers.IO) {
    val key = context.assets.open("catalog-public-key.txt").bufferedReader().use { it.readText() }
    fetchPreferredCatalog(key) { it.openConnection() as HttpsURLConnection }
}

private class MissingCatalog : IOException()

internal fun fetchPreferredCatalog(key: String, open: (URL) -> HttpsURLConnection): String =
    try { fetchSignedCatalog(key, 2, open) } catch (_: MissingCatalog) { fetchSignedCatalog(key, 1, open) }

internal fun fetchSignedCatalog(key: String, schema: Int = 1, open: (URL) -> HttpsURLConnection): String {
    val address = if (schema == 2) CATALOG_ADDRESS.removeSuffix(".json") + "-v2.json" else CATALOG_ADDRESS
    val bytes = downloadBytes(open(URL(address)), MAX_CATALOG_BYTES)
    val signature = downloadBytes(open(URL("$address.sig")), 1024).decodeToString()
    val body = verifyCatalog(bytes, signature, key)
    if (JSONObject(body).get("schemaVersion") != schema) throw CatalogTrustException()
    return body
}

private fun downloadBytes(connection: HttpsURLConnection, limit: Int): ByteArray {
    try {
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        if (connection.responseCode == 404 && connection.url.path.endsWith(".sig")) throw CatalogTrustException()
        if (connection.responseCode == 404) throw MissingCatalog()
        if (connection.responseCode != 200) throw IOException("Catalog unavailable")
        connection.inputStream.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > limit - output.size()) throw IOException("Catalog is too large")
                output.write(buffer, 0, count)
            }
            return output.toByteArray()
        }
    } finally {
        connection.disconnect()
    }
}
