package com.niamniam.kbjy

import com.niamniam.kbjy.data.FoodSource

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.profile.RecipeIngredientRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

private fun proposalUnit(unit: String) = if (unit == "мл" || unit == "ml") "ml" else "g"

private fun proposalSource(food: Food, cooked: Double?) = when {
    cooked != null && food.source in setOf(FoodSource.LOCAL_RECIPE, FoodSource.LEGACY_UNKNOWN) -> "recipe"
    cooked != null -> null
    food.source == FoodSource.LOCAL_LABEL -> "label"
    food.source == FoodSource.LOCAL_MANUAL -> "manual"
    else -> null
}

private fun proposalNumber(value: Double): Double =
    BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()

internal fun catalogProposal(id: String, food: Food, cookedGrams: Double?, ingredients: List<RecipeIngredientRecord>): JSONObject {
    require(food.unit in setOf("g", "г", "ml", "мл"))
    val source = requireNotNull(proposalSource(food, cookedGrams))
    return JSONObject().put("id", id).put("name", food.name.trim())
        .put("unit", proposalUnit(food.unit)).put("kcal", proposalNumber(food.caloriesPer100))
        .put("protein", proposalNumber(food.proteinPer100)).put("fat", proposalNumber(food.fatPer100))
        .put("carbs", proposalNumber(food.carbohydratePer100)).put("source", source).apply {
            if (cookedGrams != null) {
                require(ingredients.size in 1..40 && proposalNumber(cookedGrams) > 0)
                put("cookedGrams", proposalNumber(cookedGrams))
                put("ingredients", JSONArray(ingredients.map {
                    require(it.unit in setOf("g", "г", "ml", "мл") && proposalNumber(it.amount) > 0)
                    JSONObject().put("name", it.name.trim()).put("amount", proposalNumber(it.amount)).put("unit", proposalUnit(it.unit))
                }))
            }
        }
}

private fun sendCatalogProposal(endpoint: String, body: JSONObject): JSONObject {
    fun connect(url: URL) = (url.openConnection() as HttpsURLConnection).apply {
        connectTimeout = 12_000
        readTimeout = 15_000
        instanceFollowRedirects = false
    }
    fun read(connection: HttpsURLConnection): JSONObject {
        check(connection.responseCode == 200)
        return connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            val buffer = CharArray(4097)
            val text = StringBuilder()
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                check(text.length + count <= 4096)
                text.append(buffer, 0, count)
            }
            JSONObject(text.toString())
        }
    }
    val post = connect(URL(endpoint))
    val redirect: URL
    try {
        post.requestMethod = "POST"
        post.doOutput = true
        post.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        post.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        if (post.responseCode !in listOf(302, 303)) return read(post)
        redirect = URL(checkNotNull(post.getHeaderField("Location")))
    } finally { post.disconnect() }
    // Apps Script ContentService returns the response at this host. The POST body stays with the intake.
    check(redirect.protocol == "https" && redirect.host == "script.googleusercontent.com" &&
        redirect.userInfo == null && redirect.port in listOf(-1, 443))
    val get = connect(redirect)
    try { return read(get) } finally { get.disconnect() }
}

internal fun catalogProposalLabel(english: Boolean): String =
    if (english) "Suggest to catalog" else "Предложить в каталог"

private data class ProposalRecipe(val cookedGrams: Double?, val ingredients: List<RecipeIngredientRecord>)

@Composable
internal fun SavedCatalogProposalDialog(food: Food, database: DiaryDatabase, english: Boolean, onDismiss: () -> Unit) {
    val snapshot by produceState<Result<ProposalRecipe>?>(null, food.id, database) {
        value = runCatching {
            database.withTransaction {
                val dao = database.recipeDao()
                val recipe = dao.observeRecipe(food.id).first()
                ProposalRecipe(recipe?.cookedWeight, if (recipe == null) emptyList() else dao.observeIngredients(food.id).first())
            }
        }.onFailure { if (it is CancellationException) throw it }
    }
    val details = snapshot?.getOrNull()
    if (details != null) {
        CatalogProposalDialog(food, details.cookedGrams, details.ingredients, english, onDismiss)
    } else {
        DiarySheet(
            onDismissRequest = onDismiss,
            title = { Text(catalogProposalLabel(english)) },
            text = {
                Text(if (snapshot == null) {
                    if (english) "Loading saved card…" else "Загрузка карточки…"
                } else {
                    if (english) "Could not load the saved card. Try again."
                    else "Не удалось открыть сохранённую карточку. Повторите попытку."
                })
            },
            confirmButton = { BackButton(english, onClick = onDismiss) },
        )
    }
}

@Composable
internal fun CatalogProposalDialog(food: Food, cookedGrams: Double?, ingredients: List<RecipeIngredientRecord>,
                                   english: Boolean, onDismiss: () -> Unit,
                                   endpoint: String = BuildConfig.CATALOG_INTAKE_URL,
                                   submit: (String, JSONObject) -> JSONObject = ::sendCatalogProposal) {
    val scope = rememberCoroutineScope()
    val id = rememberSaveable { UUID.randomUUID().toString() }
    var busy by remember { mutableStateOf(false) }
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    fun tr(ru: String, en: String) = if (english) en else ru
    val payload = remember(id, food, cookedGrams, ingredients) {
        runCatching { catalogProposal(id, food, cookedGrams, ingredients) }.getOrNull()
    }
    val canSend = endpoint.isNotBlank() && payload != null
    DiarySheet(busy = busy, onDismissRequest = { if (!busy) onDismiss() }, title = { Text(catalogProposalLabel(english)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(payload?.getString("name") ?: food.name)
                if (payload != null) {
                    val source = when (payload.getString("source")) {
                        "label" -> tr("Этикетка", "Nutrition label")
                        "recipe" -> tr("Рецепт", "Recipe")
                        else -> tr("Ручной ввод", "Manual entry")
                    }
                    val unit = displayUnit(payload.getString("unit"), english)
                    Text(source)
                    Text(tr("Ккал / белки / жиры / углеводы на 100 $unit", "Calories / protein / fat / carbs per 100 $unit"))
                    Text(listOf("kcal", "protein", "fat", "carbs").joinToString(" / ") {
                        formatDecimal(payload.getDouble(it), english)
                    })
                    payload.optJSONArray("ingredients")?.let { rows ->
                        val weight = formatDecimal(payload.getDouble("cookedGrams"), english)
                        Text(tr("Вес готового блюда: $weight г", "Cooked weight: $weight g"))
                        for (index in 0 until rows.length()) {
                            val row = rows.getJSONObject(index)
                            Text("${row.getString("name")} · ${formatDecimal(row.getDouble("amount"), english)} ${displayUnit(row.getString("unit"), english)}")
                        }
                    }
                    Text(tr("Модератор получит данные выше и номер заявки. После одобрения название и КБЖУ станут общими. Состав рецепта увидит только модератор.",
                        "The moderator receives these details and a submission ID. Once approved, the name and nutrition become public. Only the moderator sees the ingredients."))
                }
                val message = if (endpoint.isBlank()) {
                    tr("Отправка предложений не настроена для этой сборки.", "Catalog submissions are not configured for this build.")
                } else if (payload == null) {
                    if (proposalSource(food, cookedGrams) == null)
                        tr("Можно отправить только свою карточку с подтверждённым источником или рецепт.",
                            "Only your own food with a known source or a recipe can be submitted.")
                    else tr("Проверьте единицы, вес и состав. Допустимо до 40 ингредиентов.",
                        "Check units, weight and ingredients. Up to 40 ingredients are allowed.")
                } else when (result) {
                    "paused" -> tr("Приём заявок приостановлен. Попробуйте позже.", "Submissions are paused. Try again later.")
                    "rate_limited" -> tr("Достигнут лимит заявок. Повторите позже.", "Submission limit reached. Try again later.")
                    "sent" -> tr("Заявка отправлена на проверку.", "Suggestion submitted for review.")
                    "invalid_submission" -> tr("Проверьте название, КБЖУ и состав блюда.", "Check the name, nutrition and recipe details.")
                    "unavailable" -> tr("Не удалось отправить заявку. Проверьте интернет и повторите попытку.", "Couldn't submit. Check your connection and try again.")
                    else -> null
                }
                message?.let {
                    Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (result == "sent") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            if (!canSend) DiaryAction(onClick = onDismiss) { Text(tr("Вернуться к карточке", "Back to food")) }
            else if (result == "sent") DiaryAction(onClick = onDismiss) { Text(tr("Готово", "Done")) }
            else DiaryAction(enabled = !busy, onClick = {
                if (busy) return@DiaryAction
                busy = true
                scope.launch {
                    try {
                        val response = withContext(Dispatchers.IO) {
                            submit(endpoint, checkNotNull(payload))
                        }
                        result = when {
                            response.optBoolean("ok") && response.optString("id") == id -> "sent"
                            response.optString("error") == "invalid_submission" -> "invalid_submission"
                            response.optString("error") in setOf("paused", "rate_limited") -> response.getString("error")
                            else -> "unavailable"
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        result = "unavailable"
                    } finally { busy = false }
                }
            }) { Text(if (busy) tr("Отправка…", "Sending…") else tr("Отправить", "Submit")) }
        },
        dismissButton = { if (canSend && result != "sent") BackButton(english, enabled = !busy, onClick = onDismiss) },
    )
}
