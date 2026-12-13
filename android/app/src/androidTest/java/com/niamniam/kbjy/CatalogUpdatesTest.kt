package com.niamniam.kbjy

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.DiaryEntry
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.update.fetchSignedCatalog
import com.niamniam.kbjy.update.verifyCatalog
import java.io.IOException
import java.net.URL
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection
import com.niamniam.kbjy.update.CatalogTrustException
import com.niamniam.kbjy.update.CatalogChangedException
import com.niamniam.kbjy.update.CatalogUpdates
import com.niamniam.kbjy.update.parseCatalogSnapshot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogUpdatesTest {
    private val card = """{"id":"3f6edd03-b4e0-4765-86fe-56f925e36a96","name":"Суп","unit":"g","kcal":70,"protein":2,"fat":1,"carbs":12}"""

    private fun snapshot(cards: String = card, version: Int = 1) =
        """{"schemaVersion":1,"revision":$version,"cards":[$cards]}"""

    // Optional offline transport check. Only a disposable database and test key are used.
    @Test
    fun signedModerationFixtureImportsWithoutReinstall() = runBlocking {
        val args = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        val fixture = args.getString("moderatedCatalog")
        val key = args.getString("moderationKey")
        val signature = args.getString("moderationSignature")
        val decoder = java.util.Base64.getDecoder()
        val payload = if (fixture == null) {
            val pair = java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val bytes = snapshot().encodeToByteArray()
            val signed = java.security.Signature.getInstance("SHA256withRSA").run {
                initSign(pair.private)
                update(bytes)
                sign()
            }
            val encoder = java.util.Base64.getEncoder()
            verifyCatalog(bytes, encoder.encodeToString(signed), encoder.encodeToString(pair.public.encoded))
        } else {
            verifyCatalog(decoder.decode(fixture), requireNotNull(signature), requireNotNull(key))
        }
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java).build()
        try {
            val client = CatalogUpdates(db) { payload }
            val update = requireNotNull(client.check())
            assertEquals(1, update.newCount)
            assertEquals(1, client.download(update))
            val id = db.downloadedCatalogDao().observeDownloadedFoodIds().first().single()
            val food = requireNotNull(db.diaryDao().findFood(id))
            assertEquals("Суп", food.name)
            assertEquals("3f6edd03-b4e0-4765-86fe-56f925e36a96", food.sourceRecordId)
            assertEquals(listOf(70.0, 2.0, 1.0, 12.0),
                listOf(food.caloriesPer100, food.proteinPer100, food.fatPer100, food.carbohydratePer100))
            assertEquals(null, client.check())
        } finally {
            db.close()
        }
    }

    @Test
    fun rejectsDuplicatesInvalidNutritionAndFutureSchema() {
        assertThrows(IllegalArgumentException::class.java) { parseCatalogSnapshot(snapshot("$card,$card")) }
        assertThrows(IllegalArgumentException::class.java) { parseCatalogSnapshot(snapshot(card.replace("70", "-70"))) }
        assertThrows(IllegalArgumentException::class.java) { parseCatalogSnapshot(snapshot().replace("schemaVersion\":1", "schemaVersion\":2")) }
    }

    @Test
    fun sharedDishesImportOnceAndDoNotChangeExistingData() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java).build()
        try {
            val diary = db.diaryDao()
            val personal = Food(name = "Домашнее блюдо", unit = "g", caloriesPer100 = 87.0, proteinPer100 = 3.0,
                fatPer100 = 2.0, carbohydratePer100 = 14.0)
            val personalId = diary.insertFood(personal)
            val date = "2026-11-29"
            val entry = DiaryEntry(date = date, meal = "lunch", name = personal.name, amount = 100.0, unit = "g",
                calories = 87.0, protein = 3.0, fat = 2.0, carbohydrate = 14.0)
            val entryId = diary.insert(entry)
            val client = CatalogUpdates(db) { snapshot() }
            val update = client.check()!!
            assertEquals(1, update.newCount)
            assertEquals(1, client.download(update))
            assertEquals(0, client.download(update))
            assertEquals(null, client.check())
            val sharedId = db.downloadedCatalogDao().observeDownloadedFoodIds().first().single()
            assertEquals("Суп", diary.findFood(sharedId)?.name)
            assertEquals(personal.copy(id = personalId), diary.findFood(personalId))
            assertEquals(entry.copy(id = entryId), diary.observeDay(date).first().single())
        } finally {
            db.close()
        }
    }

    @Test fun correctionsPreserveDiaryAndPortionAndRejectRollback() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java).build()
        try {
            var body = snapshot()
            val client = CatalogUpdates(db) { body }
            client.download(client.check()!!)
            val dao = db.diaryDao()
            val original = dao.observeFoods().first().single().copy(defaultPortion = 220.0)
            dao.updateFood(original)
            val date = "2026-12-10"
            val entry = DiaryEntry(date = date, meal = "lunch", name = original.name, amount = 100.0,
                unit = "g", calories = 70.0, protein = 2.0, fat = 1.0, carbohydrate = 12.0)
            dao.insert(entry)
            body = snapshot(card.replace("70,", "78,"), 2)
            val update = client.check()!!
            assertEquals(0, update.newCount)
            assertEquals(1, update.changedCount)
            assertEquals(1, client.download(update))
            assertEquals(null, client.check())
            assertEquals(original.copy(caloriesPer100 = 78.0), dao.observeFoods().first().single())
            assertEquals(70.0, dao.observeDay(date).first().single().calories, 0.0)
            for (old in listOf(snapshot(), snapshot(version = 2))) {
                body = old
                assertEquals(true, runCatching { client.check() }.exceptionOrNull() is CatalogTrustException)
            }
        } finally { db.close() }
    }

    private class Response(url: URL, val status: Int, val body: ByteArray) : HttpsURLConnection(url) {
        var closed = false
        override fun getResponseCode(): Int {
            check(!instanceFollowRedirects && !useCaches && connectTimeout > 0 && readTimeout > 0)
            return status
        }
        override fun getInputStream() = body.inputStream().also { check(status == 200) }
        override fun disconnect() { closed = true }
        override fun connect() = Unit
        override fun usingProxy() = false
        override fun getCipherSuite() = ""
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
    }

    private fun fetch(key: String, vararg responses: Pair<Int, ByteArray>): String {
        val opened = mutableListOf<Response>()
        try {
            return fetchSignedCatalog(key) { url ->
                val expected = if (opened.isEmpty()) "public-catalog.json" else "public-catalog.json.sig"
                assertEquals("https", url.protocol)
                assertEquals("/NikitaTestovich/NiamNiam-KBJY/main/catalog/$expected", url.path)
                val (code, body) = responses[opened.size]
                Response(url, code, body).also { opened.add(it) }
            }
        } finally {
            assertEquals(responses.size, opened.size)
            check(opened.all { it.closed })
        }
    }

    @Test fun rejectsRedirectMissingSignatureAndOversizedResponses() {
        val data = snapshot().encodeToByteArray()
        assertThrows(IOException::class.java) { fetch("", 302 to data) }
        assertThrows(CatalogTrustException::class.java) { fetch("", 200 to data, 404 to data) }
        assertThrows(IOException::class.java) { fetch("", 200 to ByteArray(2_000_001)) }
        val error = assertThrows(IOException::class.java) { fetch("", 200 to data, 200 to ByteArray(1025)) }
        check(error !is CatalogTrustException)
    }

    @Test fun detachedSignatureCoversExactBytes() {
        val pair = java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val key = java.util.Base64.getEncoder().encodeToString(pair.public.encoded)
        val data = snapshot().encodeToByteArray()
        val signature = java.security.Signature.getInstance("SHA256withRSA").run {
            initSign(pair.private)
            update(data)
            java.util.Base64.getEncoder().encodeToString(sign())
        }
        val signed = 200 to signature.encodeToByteArray()
        assertEquals(snapshot(), fetch(key, 200 to data, signed))
        assertThrows(CatalogTrustException::class.java) { fetch(key, 200 to (data + 1.toByte()), signed) }
        assertEquals(snapshot(), verifyCatalog(data, signature, key))
        assertThrows(CatalogTrustException::class.java) { verifyCatalog(data + 1.toByte(), signature, key) }
        assertThrows(CatalogTrustException::class.java) { verifyCatalog(data, "", key) }
    }

    @Test
    fun failedOrChangedDownloadAppliesNothing() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java).build()
        try {
            val dao = db.diaryDao()
            var body: String? = snapshot()
            val client = CatalogUpdates(db) { body ?: throw java.io.IOException("offline") }
            val update = client.check()!!
            body = null
            assertEquals(true, runCatching { client.download(update) }.exceptionOrNull() is java.io.IOException)
            body = snapshot(version = 2)
            assertEquals(true, runCatching { client.download(update) }.exceptionOrNull() is CatalogChangedException)
            assertEquals(emptyList<Food>(), dao.observeFoods().first())
        } finally {
            db.close()
        }
    }
}
