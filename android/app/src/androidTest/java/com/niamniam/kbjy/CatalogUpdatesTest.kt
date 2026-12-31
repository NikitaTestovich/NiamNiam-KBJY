package com.niamniam.kbjy

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.DiaryEntry
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.data.FoodSource
import com.niamniam.kbjy.data.favoriteKey
import com.niamniam.kbjy.data.CatalogInstallInfo
import com.niamniam.kbjy.update.fetchSignedCatalog
import com.niamniam.kbjy.update.verifyCatalog
import com.niamniam.kbjy.data.movedTo
import com.niamniam.kbjy.reports.DailyReports
import com.niamniam.kbjy.reports.XlsxExporter
import java.time.LocalDate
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

    @Test fun v2RequiresStrictProductNumbersAndPreservesLegacyFields() {
        fun withCodes(codes: String) = card.dropLast(1) + ""","barcodes":$codes}"""
        fun v2(cards: String) = snapshot(cards).replace("schemaVersion\":1", "schemaVersion\":2")
        val good = withCodes("""["0797589001046","96385074","10012345000017"]""")
        val legacy = parseCatalogSnapshot(snapshot()).foods.single()
        val current = parseCatalogSnapshot(v2(good), 2).foods.single()
        assertEquals(legacy.copy(barcodes = listOf("0797589001046", "10012345000017", "96385074")), current)
        assertThrows(IllegalArgumentException::class.java) { parseCatalogSnapshot(v2(good)) }
        assertThrows(IllegalArgumentException::class.java) { parseCatalogSnapshot(snapshot(), 2) }
        val conflict = withCodes("""["797589001046"]""").replace("3f6edd03", "4f6edd03")
        for (invalid in listOf(card, "$good,$conflict", withCodes("null"), withCodes("[96385074]"),
            withCodes("""["96385075"]"""), withCodes("""["https://example.org"]"""),
            withCodes("""["00000000"]"""), withCodes("""[" 96385074"]"""))) {
            assertThrows(IllegalArgumentException::class.java) { parseCatalogSnapshot(v2(invalid), 2) }
        }
    }

    @Test fun sharedCodesRespectLocalLinksAndOnlyChangeAfterConsent() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java).build()
        try {
            val dao = db.diaryDao()
            val local = dao.insertFood(Food(0, "Local", "g", 50.0, 1.0, 2.0, 3.0))
            val upc = "797589001046"
            val ean = "0$upc"
            dao.insertBarcode(com.niamniam.kbjy.data.FoodBarcode(upc, local))
            var body = snapshot()
            val client = CatalogUpdates(db) { body }
            client.download(requireNotNull(client.check()))
            fun withCode(code: String, revision: Int) =
                snapshot(card.dropLast(1) + ""","barcodes":["$code"]}""", revision)
                    .replace("schemaVersion\":1", "schemaVersion\":2")
            body = withCode(ean, 1)
            val preview = requireNotNull(client.check())
            assertEquals(listOf(ean), preview.changes.single().newCodes)
            assertEquals(emptyList<String>(), db.downloadedCatalogDao().barcodes().map { it.code })
            assertEquals(1, client.download(preview))
            assertEquals(null, client.check())
            assertEquals(local, dao.lookupCode(ean, upc)?.id)
            assertEquals(listOf(local), dao.observeBarcodeMatches("7589").first())
            dao.removeBarcode(local, upc)
            assertEquals("Суп", dao.lookupCode(upc, ean)?.name)
            assertEquals("Суп", dao.lookupCode("0$ean", null)?.name)
            assertEquals(listOf(dao.lookupCode(ean, upc)?.id), dao.observeBarcodeMatches("7589").first())
            body = snapshot(version = 3)
            check(runCatching { client.check() }.exceptionOrNull() is CatalogTrustException)
            body = withCode("96385074", 1)
            check(runCatching { client.check() }.exceptionOrNull() is CatalogTrustException)
            body = withCode("96385074", 2)
            val changed = requireNotNull(client.check())
            assertEquals(listOf(ean), changed.changes.single().oldCodes)
            assertEquals(null, dao.lookupCode("96385074", null))
            client.download(changed)
            assertEquals(null, dao.lookupCode(upc, ean))
            assertEquals("Суп", dao.lookupCode("96385074", null)?.name)
            body = """{"schemaVersion":2,"revision":3,"cards":[]}"""
            client.download(requireNotNull(client.check()))
            assertEquals(null, dao.lookupCode("96385074", null))
            assertEquals(1, db.downloadedCatalogDao().installed().size)
        } finally { db.close() }
    }

    @Test fun createOfflineProposalFromSavedFood() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java).build()
        try {
            val dao = db.diaryDao()
            val id = dao.insertFood(Food(name = "Суп", unit = "г", caloriesPer100 = 70.0, proteinPer100 = 2.0,
                fatPer100 = 1.0, carbohydratePer100 = 12.0, source = FoodSource.LOCAL_MANUAL))
            val json = catalogProposal("3f6edd03-b4e0-4765-86fe-56f925e36a96",
                requireNotNull(dao.findFood(id)), null, emptyList())
            assertEquals("manual", json.getString("source"))
            assertEquals("g", json.getString("unit"))
            assertEquals(70, json.getInt("kcal"))
            val registry = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            registry.sendStatus(0, android.os.Bundle().apply { putString("testProposal", json.toString()) })
        } finally { db.close() }
    }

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
        args.getString("catalogV2")?.let { encoded ->
            val bytes = decoder.decode(encoded)
            val signed = verifyCatalog(bytes, requireNotNull(args.getString("signatureV2")), requireNotNull(key))
            val v2 = parseCatalogSnapshot(signed, 2)
            val v1 = parseCatalogSnapshot(payload)
            assertEquals(v1.revision, v2.revision)
            assertEquals(v1.foods.single().copy(barcodes = listOf("0797589001046")), v2.foods.single())
            val second = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java).build()
            try {
                val client = CatalogUpdates(second) {
                    com.niamniam.kbjy.update.fetchPreferredCatalog(key) { url ->
                        check(url.path.contains("public-catalog-v2.json"))
                        Response(url, 200, if (url.path.endsWith(".sig"))
                            requireNotNull(args.getString("signatureV2")).encodeToByteArray() else bytes)
                    }
                }
                client.download(requireNotNull(client.check()))
                assertEquals("Суп", second.diaryDao().lookupCode("0797589001046", null)?.name)
            } finally { second.close() }
        }
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java).build()
        try {
            var current = payload
            val client = CatalogUpdates(db) { current }
            val update = requireNotNull(client.check())
            assertEquals(1, update.newCount)
            assertEquals(1, client.download(update))
            val id = db.downloadedCatalogDao().observeDownloadedFoodIds().first().single()
            val food = requireNotNull(db.diaryDao().findFood(id))
            assertEquals("Суп", food.name)
            assertEquals(args.getString("expectedProposalId") ?: "3f6edd03-b4e0-4765-86fe-56f925e36a96", food.sourceRecordId)
            assertEquals(listOf(70.0, 2.0, 1.0, 12.0),
                listOf(food.caloriesPer100, food.proteinPer100, food.fatPer100, food.carbohydratePer100))
            assertEquals(null, client.check())
            val next = args.getString("correctedCatalog")
            if (next != null) {
                assertEquals(2L, db.downloadedCatalogDao().revision())
                val dao = db.diaryDao()
                val saved = food.copy(defaultPortion = 150.0)
                val favorite = requireNotNull(saved.favoriteKey())
                db.favoriteDao().setPinned(favorite, true)
                dao.updateFood(saved)
                val date = "2026-12-20"
                dao.insert(saved.entry(date, 150.0, "lunch"))
                current = verifyCatalog(decoder.decode(next), requireNotNull(args.getString("correctedSignature")), requireNotNull(key))
                val correction = requireNotNull(client.check())
                assertEquals(1, correction.changedCount)
                assertEquals(1, client.download(correction))
                assertEquals(null, client.check())
                val updated = dao.observeFoods().first().single { com.niamniam.kbjy.data.StarterCatalog.matches(it.name, "суп") }
                assertEquals(saved.copy(caloriesPer100 = 78.0), updated)
                assertEquals(listOf(favorite), db.favoriteDao().observeKeys().first())
                dao.insert(updated.entry(date, requireNotNull(updated.defaultPortion), "dinner"))
                val entries = dao.observeDay(date).first().associateBy { it.meal }
                assertEquals(105.0, entries.getValue("lunch").calories, 0.0)
                assertEquals(117.0, entries.getValue("dinner").calories, 0.0)
                for (entry in entries.values) {
                    assertEquals(listOf(3.0, 1.5, 18.0), listOf(entry.protein, entry.fat, entry.carbohydrate))
                }
                assertEquals(3L, db.downloadedCatalogDao().revision())
                android.util.Log.i("CatalogFixture", "Verified signed revisions 2 and 3, 150 g before and after correction")
            }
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

    @Test fun countsOnlyLinkedCatalogFoodsAndKeepsFavoritesAcrossCorrections() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java).build()
        try {
            val state = db.downloadedCatalogDao()
            val dao = db.diaryDao()
            val personal = Food(name = "Суп", unit = "g", caloriesPer100 = 80.0, proteinPer100 = 2.0,
                fatPer100 = 2.0, carbohydratePer100 = 10.0, source = FoodSource.LOCAL_MANUAL)
            dao.insertFood(personal)
            dao.insertFood(personal.copy(source = FoodSource.LOCAL_RECIPE, sourceRecordId = "42"))
            dao.insertFood(personal.copy(source = FoodSource.SHARED_CATALOG, sourceRecordId = "unlinked"))
            assertEquals(CatalogInstallInfo(0, null), state.observeInstallInfo().first())
            var body = snapshot()
            var now = 100L
            val client = CatalogUpdates(db, now = { now }) { body }
            client.download(requireNotNull(client.check()))
            val saved = state.installed().single().copy(defaultPortion = 150.0)
            dao.updateFood(saved)
            val key = requireNotNull(saved.favoriteKey())
            db.favoriteDao().setPinned(key, true)
            assertEquals(CatalogInstallInfo(1, 100L), state.observeInstallInfo().first())
            now = 200L
            body = snapshot(card.replace("70,", "78,"), 2)
            client.download(requireNotNull(client.check()))
            assertEquals(CatalogInstallInfo(1, 200L), state.observeInstallInfo().first())
            assertEquals(listOf(key), db.favoriteDao().observeKeys().first())
            assertEquals(saved.copy(caloriesPer100 = 78.0), state.installed().single())
        } finally { db.close() }
    }

    @Test fun movedDrinkAndCatalogCorrectionAgreeAcrossDiaryChartAndExport() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DiaryDatabase::class.java).build()
        try {
            val dao = db.diaryDao()
            val first = LocalDate.of(2026, 12, 19)
            val second = first.plusDays(1)
            val a = first.toString()
            val b = second.toString()
            var body = snapshot()
            val client = CatalogUpdates(db) { body }
            client.download(requireNotNull(client.check()))
            val saved = db.downloadedCatalogDao().installed().single()
            dao.insert(saved.entry(a, 150.0, "lunch"))
            val juice = Food(name = "Сок", unit = "ml", caloriesPer100 = 45.0, proteinPer100 = 0.5,
                fatPer100 = 0.0, carbohydratePer100 = 10.75).entry(a, 250.0, "breakfast")
            val id = dao.insert(juice)
            assertEquals(217.5, dao.observeDailyCalories(a, b).first().single().calories, 0.0)
            dao.update(juice.copy(id = id).movedTo(second, "snack"))

            body = snapshot(card.replace("70,", "78,"), 2)
            client.download(requireNotNull(client.check()))
            val updated = requireNotNull(dao.findFood(saved.id))
            dao.insert(updated.entry(b, 150.0, "dinner"))
            val rows = dao.entriesBetween(a, b)
            assertEquals(3, rows.size)
            assertEquals(dao.observeDay(a).first() + dao.observeDay(b).first(), rows)
            val report = DailyReports.create(first, second, rows)
            val chart = dao.observeDailyCalories(a, b).first().associate { it.date to it.calories }
            assertEquals(mapOf(a to 105.0, b to 229.5), chart)
            assertEquals(chart, report.days.associate { it.date.toString() to it.calories })
            assertEquals(listOf(null, 250.0), report.days.map { it.drinkMl })
            assertEquals(listOf(3.0, 4.25), report.days.map { it.protein })
            assertEquals(listOf(1.5, 1.5), report.days.map { it.fat })
            assertEquals(listOf(18.0, 44.875), report.days.map { it.carbohydrate })
            if (context.packageName == "com.niamniam.kbjy.visual072") {
                for (locale in listOf("ru", "en")) {
                    context.openFileOutput("review-$locale.xlsx", 0).use {
                        XlsxExporter.write(report, it, english = locale == "en")
                    }
                }
            }
        } finally { db.close() }
    }

    @Test fun failedInstallPreservesCatalogState() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java).build()
        try {
            val state = db.downloadedCatalogDao()
            var body = snapshot(version = 2)
            var failure: IOException? = null
            var now = 1000L
            val client = CatalogUpdates(db, now = { now }) { failure?.let { throw it } ?: body }
            assertEquals(null, state.lastAppliedAtMillis())
            val first = requireNotNull(client.check())
            client.download(first)
            val original = state.installed().single()
            val applied = requireNotNull(state.lastAppliedAtMillis())
            now = 2000L
            val corrected = card.replace("70,", "78,")
            val other = card.replace("3f6edd03", "4f6edd03").replace("Суп", "Борщ")
            body = snapshot("$corrected,$other", 3)
            val update = requireNotNull(client.check())
            suspend fun unchanged() {
                assertEquals(2L, state.revision())
                assertEquals(applied, state.lastAppliedAtMillis())
                assertEquals(listOf(original), state.installed())
                assertEquals(1, state.proposalIds().size)
                assertEquals(CatalogInstallInfo(1, applied), state.observeInstallInfo().first())
            }
            for (reason in listOf(CatalogTrustException(), IOException("offline"))) {
                failure = reason
                assertEquals(reason, runCatching { client.download(update) }.exceptionOrNull())
                unchanged()
            }
            failure = null
            body = snapshot()
            assertEquals(true, runCatching { client.check() }.exceptionOrNull() is CatalogTrustException)
            unchanged()
            body = snapshot(corrected, 3)
            assertEquals(true, runCatching { client.download(update) }.exceptionOrNull() is CatalogChangedException)
            unchanged()
            body = snapshot("$corrected,$other", 3)
            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER stop_second BEFORE INSERT ON foods WHEN NEW.name = 'Борщ' " +
                    "BEGIN SELECT RAISE(ABORT, 'test second card'); END"
            )
            val error = runCatching { client.download(update) }.exceptionOrNull()
            check(error?.message.orEmpty().contains("test second card")) { "Unexpected failure: $error" }
            unchanged()
            body = snapshot(corrected, 3)
            val correction = requireNotNull(client.check())
            assertEquals(1, client.download(correction))
            assertEquals(78.0, state.installed().single().caloriesPer100, 0.0)
            assertEquals(3L, state.revision())
            val changedAt = requireNotNull(state.lastAppliedAtMillis())
            assertEquals(2000L, changedAt)
            now = 3000L
            assertEquals(0, client.download(correction))
            body = snapshot(corrected, 4)
            assertEquals(null, client.check())
            assertEquals(4L, state.revision())
            assertEquals(changedAt, state.lastAppliedAtMillis())
        } finally { db.close() }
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

    @Test fun concurrentInstallRefreshesThePreviewWithoutApplyingUnexpectedChanges() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java).build()
        try {
            val corrected = card.replace("70,", "72,")
            val service = CatalogUpdates(db) { snapshot(corrected, 2) }
            val initial = requireNotNull(service.check())
            val earlier = CatalogUpdates(db) { snapshot() }
            earlier.download(requireNotNull(earlier.check()))
            val changed = runCatching { service.download(initial) }.exceptionOrNull() as CatalogChangedException
            val preview = requireNotNull(changed.preview)
            assertEquals(0, preview.newCount)
            assertEquals(1, preview.changedCount)
            assertEquals(70.0, db.downloadedCatalogDao().installed().single().caloriesPer100, 0.0)
            assertEquals(1, service.download(preview))
            assertEquals(72.0, db.downloadedCatalogDao().installed().single().caloriesPer100, 0.0)
        } finally { db.close() }
    }

    @Test fun signedPreviewMatchesCorrectionsAndRequiresFreshConsent() = runBlocking {
        val pair = java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val key = java.util.Base64.getEncoder().encodeToString(pair.public.encoded)
        fun signed(body: String): Pair<ByteArray, String> {
            val data = body.encodeToByteArray()
            val signature = java.security.Signature.getInstance("SHA256withRSA").run {
                initSign(pair.private)
                update(data)
                java.util.Base64.getEncoder().encodeToString(sign())
            }
            return data to signature
        }
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java).build()
        try {
            val dao = db.downloadedCatalogDao()
            val first = signed(snapshot())
            var response = first
            fun client() = CatalogUpdates(db) { verifyCatalog(response.first, response.second, key) }
            val service = client()
            val initial = requireNotNull(service.check())
            assertEquals(emptyList<Food>(), dao.installed())
            assertEquals(1, service.download(initial))
            val original = dao.installed().single()
            val corrected = card.replace("Суп", "Суп с лапшой").replace("70,", "72.5,")
            val other = card.replace("3f6e", "4f6e").replace("Суп", "Борщ")
            val second = signed(snapshot("$corrected,$other", 2))
            response = second
            val preview = requireNotNull(service.check())
            assertEquals(1, preview.newCount)
            assertEquals(1, preview.changedCount)
            val correction = preview.changes.single { it.before != null }
            assertEquals(original.sourceRecordId, correction.id)
            assertEquals(original, correction.before)
            assertEquals(original.copy(name = "Суп с лапшой", caloriesPer100 = 72.5), correction.after)
            assertEquals("Борщ", preview.changes.single { it.before == null }.after.name)
            response = second.first to first.second
            check(runCatching { service.check() }.exceptionOrNull() is CatalogTrustException)
            check(runCatching { service.download(preview) }.exceptionOrNull() is CatalogTrustException)
            response = signed(snapshot(corrected, 3))
            val changed = runCatching { service.download(preview) }.exceptionOrNull() as CatalogChangedException
            val replacement = requireNotNull(changed.preview)
            assertEquals(listOf(correction), replacement.changes)
            assertEquals(listOf(original), dao.installed())
            assertEquals(1L, dao.revision())
            assertEquals(1, service.download(replacement))
            assertEquals(null, client().check())
            assertEquals(0, client().download(replacement))
            response = second
            check(runCatching { service.check() }.exceptionOrNull() is CatalogTrustException)
            assertEquals(listOf(correction.after), dao.installed())
        } finally { db.close() }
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
        val fallback = com.niamniam.kbjy.update.fetchPreferredCatalog(key) { url ->
            when (url.path.substringAfterLast('/')) {
                "public-catalog-v2.json" -> Response(url, 404, byteArrayOf())
                "public-catalog.json" -> Response(url, 200, data)
                "public-catalog.json.sig" -> Response(url, 200, signed.second)
                else -> error("Unexpected catalog request")
            }
        }
        assertEquals(snapshot(), fallback)
        assertThrows(CatalogTrustException::class.java) {
            com.niamniam.kbjy.update.fetchPreferredCatalog(key) { url ->
                check(url.path.contains("public-catalog-v2.json"))
                if (url.path.endsWith(".sig")) Response(url, 404, byteArrayOf()) else Response(url, 200, data)
            }
        }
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
