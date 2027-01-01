package com.niamniam.kbjy

import android.content.Intent
import android.os.Bundle
import com.niamniam.kbjy.data.isWaterEntry
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.room.withTransaction
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.DiaryEntry
import com.niamniam.kbjy.data.DiaryDao
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.data.FoodSource
import com.niamniam.kbjy.data.favoriteKey
import com.niamniam.kbjy.data.isSavedCopyOf
import com.niamniam.kbjy.data.StarterCatalog
import com.niamniam.kbjy.data.SearchHistory
import com.niamniam.kbjy.data.RegionalFood
import com.niamniam.kbjy.data.RegionalSource
import com.niamniam.kbjy.data.WATER_MEAL
import com.niamniam.kbjy.scanner.ManualFoodScreen
import com.niamniam.kbjy.scanner.ManualFoodUnit
import com.niamniam.kbjy.scanner.LabelCaptureScreen
import com.niamniam.kbjy.scanner.LabelReviewPhoto
import com.niamniam.kbjy.scanner.rememberLabelPhotoSession
import com.niamniam.kbjy.scanner.ParsedLabel
import com.niamniam.kbjy.scanner.BarcodeScreen
import com.niamniam.kbjy.data.DuplicateBarcodeException
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.AppLanguage
import com.niamniam.kbjy.profile.NiamNiamTheme
import com.niamniam.kbjy.profile.ThemePreview
import com.niamniam.kbjy.profile.ProfileOverview
import com.niamniam.kbjy.profile.ProfileSection
import com.niamniam.kbjy.profile.ProfileScreen
import com.niamniam.kbjy.profile.ProfileStore
import com.niamniam.kbjy.profile.WelcomeSetup
import com.niamniam.kbjy.profile.ProfileDataException
import com.niamniam.kbjy.profile.WeightDatabase
import com.niamniam.kbjy.profile.WeightScreen
import com.niamniam.kbjy.profile.WeightMeasurement
import com.niamniam.kbjy.profile.currentWeight
import com.niamniam.kbjy.profile.RecipeScreen
import com.niamniam.kbjy.profile.ExistingRecipe
import com.niamniam.kbjy.profile.goalForDate
import com.niamniam.kbjy.diary.HistoryScreen
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.text.style.TextAlign
import com.niamniam.kbjy.diary.DiaryEntryEditor
import com.niamniam.kbjy.reports.ReportScreen
import com.niamniam.kbjy.update.UpdatesScreen
import com.niamniam.kbjy.update.CatalogUpdatesContent
import com.niamniam.kbjy.update.catalogAlerts
import com.niamniam.kbjy.update.catalogIntent
import com.niamniam.kbjy.privacy.PrivacyScreen
import com.niamniam.kbjy.privacy.TemporaryFiles
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private var catalogRequest by mutableIntStateOf(0)

    private fun openCatalogNotice(intent: Intent) {
        if (intent.component == catalogIntent(this).component && catalogAlerts(this).enabled) catalogRequest++
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openCatalogNotice(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("catalogRequest", catalogRequest)
        super.onSaveInstanceState(outState)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openCatalogNotice(intent)
        else catalogRequest = savedInstanceState.getInt("catalogRequest")
        val database = DiaryDatabase.get(this)
        val dao = database.diaryDao()
        val profileStore = ProfileStore(this)
        val weightDao = WeightDatabase.get(this).weightDao()
        val applicationContext = applicationContext
        setContent {
            LaunchedEffect(Unit) {
                if (savedInstanceState == null) withContext(Dispatchers.IO) {
                    TemporaryFiles(applicationContext.cacheDir).clear()
                }
            }
            val loadedProfile = remember { runCatching { profileStore.load() } }
            var profileState by remember { mutableStateOf(loadedProfile.getOrNull()) }
            var theme by remember { mutableStateOf(profileState?.profile?.theme ?: AppTheme.LIGHT) }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = theme == AppTheme.LIGHT
                    isAppearanceLightNavigationBars = theme == AppTheme.LIGHT
                }
            }
            NiamNiamTheme(theme) {
                var date by remember { mutableStateOf(LocalDate.now().toString()) }
                LaunchedEffect(Unit) {
                    while (true) {
                        date = LocalDate.now().toString()
                        delay(1_000)
                    }
                }
                val dayFlow = remember(date) { dao.observeDay(date) }
                val entries by key(date) { dayFlow.collectAsState(initial = emptyList()) }
                val foodsFlow = remember { dao.observeFoods() }
                val foods by foodsFlow.collectAsState(initial = emptyList())
                val downloadedIds by remember { database.downloadedCatalogDao().observeDownloadedFoodIds() }
                    .collectAsState(initial = emptyList())
                val sharedFoodIds = remember(downloadedIds) { downloadedIds.toSet() }
                var originalFoods by remember { mutableStateOf<List<Food>>(emptyList()) }
                var regionalFoods by remember { mutableStateOf<Map<RegionalSource, List<RegionalFood>>>(emptyMap()) }
                val formerNames = remember(originalFoods) { StarterCatalog.formerNames(originalFoods) }
                val starterFoods = remember(originalFoods, regionalFoods) {
                    StarterCatalog.currentFoods(originalFoods, regionalFoods.values)
                }
                LaunchedEffect(Unit) {
                    val loaded = withContext(Dispatchers.IO) { StarterCatalog.load(applicationContext) }
                    regionalFoods = withContext(Dispatchers.IO) {
                        RegionalSource.entries.associateWith { StarterCatalog.loadRegional(applicationContext, it) }
                    }
                    originalFoods = loaded
                }
                val scope = rememberCoroutineScope()
                val manualFoodState = rememberSaveableStateHolder()
                val myFoodsState = rememberSaveableStateHolder()
                val profileFormState = rememberSaveableStateHolder()
                var screen by rememberSaveable { mutableStateOf(if (loadedProfile.isFailure) "profile_error" else if (profileState == null) "onboarding" else "today") }
                var goalOrigin by rememberSaveable { mutableStateOf<String?>(null) }
                var weightReturnScreen by rememberSaveable { mutableStateOf("today") }
                var weightMeasurements by remember { mutableStateOf<List<WeightMeasurement>?>(null) }
                LaunchedEffect(weightDao) { weightDao.observeAll().collect { weightMeasurements = it } }
                var selected by rememberSaveable(stateSaver = selectedFoodSaver) { mutableStateOf<Food?>(null) }
                var proposalFood by rememberSaveable(stateSaver = selectedFoodSaver) { mutableStateOf<Food?>(null) }
                var foodPendingDelete by rememberSaveable(stateSaver = selectedFoodSaver) { mutableStateOf<Food?>(null) }
                var meal by rememberSaveable { mutableStateOf("lunch") }
                var editingRecipe by remember { mutableStateOf<ExistingRecipe?>(null) }
                var editingRecipeId by rememberSaveable { mutableStateOf<Long?>(null) }
                var editingFood by rememberSaveable(stateSaver = selectedFoodSaver) { mutableStateOf<Food?>(null) }
                var savingToMyFoods by rememberSaveable { mutableStateOf(false) }
                var manualFoodChanged by rememberSaveable { mutableStateOf(false) }
                var confirmManualExit by rememberSaveable { mutableStateOf(false) }
                fun finishFoodForm(diaryDestination: String): String {
                    if (!savingToMyFoods) return diaryDestination
                    savingToMyFoods = false
                    editingFood = null
                    return "my-foods"
                }
                var historyDateText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
                val historyDate = LocalDate.parse(historyDateText)
                var chartStart by rememberSaveable { mutableStateOf<String?>(null) }
                var chartEnd by rememberSaveable { mutableStateOf<String?>(null) }
                var entryDate by rememberSaveable { mutableStateOf<String?>(null) }
                var choosingMeal by rememberSaveable { mutableStateOf(false) }
                var scannedCode by rememberSaveable { mutableStateOf<String?>(null) }
                var scannedAlternate by rememberSaveable { mutableStateOf<String?>(null) }
                var duplicate by rememberSaveable(stateSaver = selectedFoodSaver) { mutableStateOf<Food?>(null) }
                var scanError by remember { mutableStateOf(false) }
                var waterDate by rememberSaveable { mutableStateOf<String?>(null) }
                var todayEditingId by rememberSaveable { mutableStateOf<Long?>(null) }
                var todayDeleteId by rememberSaveable { mutableStateOf<Long?>(null) }
                var recognizedLabel by remember { mutableStateOf<ParsedLabel?>(null) }
                val labelSession = if (screen == "new" || screen == "label") rememberLabelPhotoSession(this@MainActivity) else null
                var saving by remember { mutableStateOf(false) }
                var saveError by remember { mutableStateOf(false) }
                val saveDate = entryDate ?: date
                var suggestedName by rememberSaveable { mutableStateOf("") }
                val searchContext = when (screen) {
                    "new", "label", "recipe", "scan" -> "foods"
                    else -> screen
                }
                var foodQuery by rememberSaveable(searchContext, meal, saveDate) { mutableStateOf("") }
                var lastAdded by rememberSaveable(screen, meal, saveDate) { mutableStateOf<String?>(null) }
                val historyFlow = remember(historyDate) { dao.observeDay(historyDate.toString()) }
                val historyEntries by key(historyDate) { historyFlow.collectAsState(initial = emptyList()) }
                val language = profileState?.profile?.language ?: AppLanguage.RUSSIAN
                val english = language == AppLanguage.ENGLISH
                if (catalogRequest != 0) key(catalogRequest) {
                    CatalogUpdatesContent(english, closeNotification = { catalogRequest = 0 })
                }
                val favoritesDao = remember { database.favoriteDao() }
                val pinned by remember { favoritesDao.observeKeys() }.collectAsState(initial = emptyList())
                fun updateFavorites(action: suspend () -> Unit) {
                    scope.launch {
                        try { action() }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { saveError = true }
                    }
                }
                val favorites = remember(pinned) {
                    val keys = pinned.toSet()
                    FavoriteControls(keys) { food ->
                        food.favoriteKey()?.let { key -> updateFavorites { favoritesDao.setPinned(key, key !in keys) } }
                    }
                }
                LaunchedEffect(screen, editingRecipeId) {
                    val id = editingRecipeId
                    if (screen == "recipe" && id != null && editingRecipe == null) {
                        val food = dao.findFood(id)
                        val recipe = database.recipeDao().observeRecipe(id).first()
                        val ingredients = database.recipeDao().observeIngredients(id).first()
                        if (food != null && recipe != null) {
                            editingRecipe = ExistingRecipe(food, recipe.cookedWeight, ingredients.map { it.toIngredient() })
                        } else {
                            editingRecipeId = null
                            screen = finishFoodForm("today")
                        }
                    }
                }
                LaunchedEffect(screen) {
                    if (screen != "new" && screen != "label") suggestedName = ""
                }
                fun closeManualFood(): String {
                    if (manualFoodChanged) {
                        confirmManualExit = true
                        return "new"
                    }
                    manualFoodState.removeState("manual-food")
                    scannedCode = null
                    recognizedLabel = null
                    return finishFoodForm("foods")
                }
                BackHandler(enabled = screen != "today" && screen != "profile_error" && profileState != null) {
                    screen = when (screen) {
                        "new" -> closeManualFood()
                        "label" -> "new"
                        "scan" -> "foods"
                        "foods" -> if (choosingMeal) "choose-meal" else if (entryDate == null) "today" else "history"
                        "recipe" -> {
                            editingRecipeId = null
                            editingRecipe = null
                            finishFoodForm("foods")
                        }
                        "profile", "report", "updates" -> {
                            theme = profileState?.profile?.theme ?: AppTheme.LIGHT
                            (goalOrigin ?: "settings").also { goalOrigin = null }
                        }
                        "licenses", "themes", "privacy", "catalog" -> "settings"
                        "weight" -> weightReturnScreen
                        else -> {
                            val destination = if (entryDate != null) "history" else "today"
                            entryDate = null
                            choosingMeal = false
                            scannedCode = null
                            recognizedLabel = null
                            theme = profileState?.profile?.theme ?: AppTheme.LIGHT
                            destination
                        }
                    }
                }
                Scaffold(bottomBar = {
                    if (profileState != null && screen in setOf("today", "history", "settings")) {
                        PrimaryNavigation(screen, english, enabled = !saving) { destination ->
                            manualFoodState.removeState("manual-food")
                            selected = null
                            editingFood = null
                            editingRecipe = null
                            editingRecipeId = null
                            savingToMyFoods = false
                            scannedCode = null
                            scanError = false
                            recognizedLabel = null
                            entryDate = null
                            choosingMeal = false
                            screen = destination
                        }
                    }
                }) { insets ->
                  Surface(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) {
                    when (screen) {
                        "label" -> LabelCaptureScreen(checkNotNull(labelSession), english) { label, failed ->
                            recognizedLabel = label
                            scanError = failed
                            screen = "new"
                        }
                        "scan" -> BarcodeScreen(
                            english = english,
                            onBack = { scannedCode = null; recognizedLabel = null; screen = "foods" },
                            onManual = { scannedCode = null; screen = "new" },
                            onCode = { code ->
                                val food = if (code.ambiguousQrNumber) null else dao.lookupCode(code.value, code.alternate)
                                val accepted = food != null || !code.informationalQr
                                if (accepted && screen == "scan") {
                                    if (food == null) {
                                        scannedCode = code.value
                                        scannedAlternate = code.alternate
                                        screen = "new"
                                    } else {
                                        scannedCode = null
                                        selected = food
                                        screen = "foods"
                                    }
                                }
                                accepted
                            },
                        )
                        "profile_error" -> Text("Не удалось прочитать сохранённый профиль. Данные сохранены на устройстве.", modifier = Modifier.padding(24.dp))
                        "history" -> Column {
                            HistoryScreen(
                                date = historyDate,
                                entries = historyEntries,
                                onDateSelected = { historyDateText = it.toString() },
                                onDelete = { id -> dao.delete(id) },
                                onAdd = { selectedDate ->
                                    entryDate = selectedDate.toString()
                                    choosingMeal = true
                                    screen = "choose-meal"
                                },
                                onUpdate = { entry -> dao.update(entry) },
                                english = language == AppLanguage.ENGLISH,
                                chartCalories = collectChartCalories(dao, CaloriesPeriod.lastWeek(historyDate)),
                                goal = goalForDate(profileState?.goals.orEmpty(), historyDate),
                                onSetGoals = { goalOrigin = screen; screen = "profile" },
                            )
                        }
                        "weight" -> WeightScreen(dao = weightDao, language = language, profileWeight = profileState?.profile?.weightKg,
                            onBack = { screen = weightReturnScreen })
                        "recipe" -> if (editingRecipeId != null && editingRecipe == null) {
                            Text(if (english) "Loading recipe…" else "Загрузка рецепта…")
                        } else RecipeScreen(dao = dao, date = saveDate, meal = meal, language = language,
                            initialRecipe = editingRecipe,
                            allowDiaryEntry = !savingToMyFoods,
                            onDelete = editingRecipe?.food?.takeIf { savingToMyFoods }?.let { food ->
                                { foodPendingDelete = food }
                            },
                            starterFoods = starterFoods + regionalFoods.values.flatten().map { it.food },
                            formerNames = formerNames,
                            onSaved = {
                                editingRecipeId = null; editingRecipe = null
                                screen = finishFoodForm(if (entryDate == null) "today" else "history")
                                entryDate = null
                            },
                            onBack = { editingRecipeId = null; editingRecipe = null; screen = finishFoodForm("foods") },
                            saveRecipe = { food, weight, ingredients, entry ->
                                database.withTransaction {
                                    val id = if (food.id == 0L) dao.insertFood(food) else {
                                        dao.updateFood(food)
                                        food.id
                                    }
                                    database.recipeDao().replaceComposition(id, weight, ingredients)
                                    if (entry != null) dao.insert(entry)
                                }
                            })
                        "my-foods" -> myFoodsState.SaveableStateProvider("my-foods") {
                            val recipeIdsFlow = remember { database.recipeDao().observeRecipeFoodIds() }
                            val recipeIds by recipeIdsFlow.collectAsState(initial = null)
                            MyFoodsScreen(foods.filterNot { it.id in sharedFoodIds || it.source == FoodSource.SHARED_CATALOG },
                                english, favorites = favorites, database = database,
                                onBack = {
                                    myFoodsState.removeState("my-foods")
                                    screen = "today"
                                },
                                onNewFood = {
                                    scannedCode = null
                                    recognizedLabel = null
                                    scanError = false
                                    savingToMyFoods = true
                                    screen = "new"
                                },
                                onNewRecipe = {
                                    editingRecipe = null
                                    editingRecipeId = null
                                    savingToMyFoods = true
                                    screen = "recipe"
                                },
                                recipeIds = recipeIds?.toSet(),
                                onEditRecipe = { id ->
                                    editingRecipe = null
                                    editingRecipeId = id
                                    savingToMyFoods = true
                                    screen = "recipe"
                                },
                                onEditFood = { food ->
                                    scannedCode = null
                                    recognizedLabel = null
                                    scanError = false
                                    editingFood = food
                                    savingToMyFoods = true
                                    screen = "new"
                                },
                                onSuggest = { proposalFood = it },
                                onDelete = { foodPendingDelete = it },
                            )
                        }
                        "settings" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (english) "Settings" else "Настройки", style = MaterialTheme.typography.headlineLarge)
                            Text(if (english) "Diary" else "Дневник", style = MaterialTheme.typography.titleMedium)
                            SettingsLink(if (english) "Profile" else "Профиль", null, icon = R.drawable.ic_pref_profile) { screen = "profile" }
                            SettingsLink(if (english) "Weight" else "Вес", null, icon = R.drawable.ic_pref_weight) {
                                weightReturnScreen = "settings"
                                screen = "weight"
                            }
                            SettingsLink(if (english) "Reports" else "Отчёт", "XLSX", icon = R.drawable.ic_pref_report) { screen = "report" }
                            SettingsLink(if (english) "Products" else "Продукты", null, icon = R.drawable.ic_food_recipe) { screen = "catalog" }
                            Text(if (english) "App" else "Приложение", style = MaterialTheme.typography.titleMedium)
                            SettingsLink(if (english) "Theme" else "Тема", themeTitle(theme, english), icon = R.drawable.ic_pref_theme) { screen = "themes" }
                            SettingsLink(if (english) "Updates" else "Обновления", null, icon = R.drawable.ic_pref_updates) { screen = "updates" }
                            SettingsLink(if (english) "Privacy and storage" else "Приватность и хранение", null, icon = R.drawable.ic_pref_privacy) { screen = "privacy" }
                            SettingsLink(if (english) "Sources and licenses" else "Источники и лицензии", null, icon = R.drawable.ic_catalog_notice) { screen = "licenses" }
                        }
                        "themes" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            BackButton(english, onClick = { screen = "settings" })
                            Text(if (english) "Themes" else "Темы", style = MaterialTheme.typography.headlineMedium)
                            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppTheme.entries.forEach { option ->
                                val title = themeTitle(option, english)
                                val applyTheme = {
                                    profileState?.profile?.let { profile ->
                                        profileStore.save(profile.copy(theme = option), null)
                                        profileState = profileStore.load()
                                        theme = option
                                    }
                                    Unit
                                }
                                Surface(
                                    modifier = Modifier.fillMaxWidth().selectable(theme == option, role = Role.RadioButton, onClick = applyTheme),
                                    shape = MaterialTheme.shapes.medium,
                                    border = BorderStroke(1.dp, if (theme == option) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                    color = if (theme == option) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                ) { Row(
                                    Modifier.heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    ThemePreview(option, Modifier.size(width = 76.dp, height = 60.dp))
                                    Spacer(Modifier.width(12.dp))
                                    val detail = when (option) {
                                        AppTheme.LIGHT -> if (english) "Light background, green accents" else "Светлый фон и зелёные акценты"
                                        AppTheme.DARK -> if (english) "Dark background, lavender accents" else "Тёмный фон и лавандовые акценты"
                                        AppTheme.FOREST -> if (english) "Pine green and amber" else "Хвойный фон и янтарные акценты"
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(title, style = MaterialTheme.typography.titleMedium)
                                        Text(detail, style = MaterialTheme.typography.bodySmall)
                                    }
                                    RadioButton(selected = theme == option, onClick = null)
                                } }
                            }
                            }
                        }
                        "choose-meal" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            BackButton(english, onClick = {
                                screen = if (entryDate == null) "today" else "history"
                                entryDate = null
                                choosingMeal = false
                            })
                            Text(if (english) "Choose a meal" else "Выберите приём пищи", style = MaterialTheme.typography.headlineSmall)
                            Text(formatDiaryDate(LocalDate.parse(saveDate), english), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            diaryMeals.forEach { item ->
                                SettingsLink(mealName(item, english), null) { meal = item; screen = "foods" }
                            }
                            SettingsLink(if (english) "Add water" else "Добавить воду", null) { waterDate = saveDate }
                        }
                        "report" -> ReportScreen(dao = dao, language = language, onBack = { screen = "settings" })
                        "updates" -> {
                            val count = remember(starterFoods, regionalFoods) {
                                if (regionalFoods.isEmpty()) null
                                else StarterCatalog.builtInCount(starterFoods, regionalFoods.values)
                            }
                            UpdatesScreen(english = english, onBack = { screen = "settings" }, builtInCount = count)
                        }
                        "privacy" -> PrivacyScreen(english, onBack = { screen = "settings" })
                        "licenses" -> ThirdPartyNoticesScreen(
                            english = english,
                            onBack = { screen = "settings" },
                        )
                        "profile", "onboarding" -> if (profileState == null) {
                            WelcomeSetup(profileStore) { profile, goal ->
                                profileStore.save(profile, goal)
                                profileState = profileStore.load()
                                theme = profile.theme
                                screen = "today"
                            }
                        } else if (weightMeasurements == null) {
                            Text(if (english) "Loading weight…" else "Загрузка веса…")
                        } else profileFormState.SaveableStateProvider("profile-form") {
                            val savedProfile = checkNotNull(profileState)
                            var section by rememberSaveable { mutableStateOf<ProfileSection?>(null) }
                            val weight = currentWeight(weightMeasurements.orEmpty(), savedProfile.profile.weightKg, LocalDate.parse(date))
                            fun finishSection() {
                                section = null
                                goalOrigin?.let { screen = it }
                                goalOrigin = null
                            }
                            if (section == null && goalOrigin == null) {
                                ProfileOverview(savedProfile, weight, onEdit = { section = it },
                                    onManageWeight = { weightReturnScreen = "profile"; screen = "weight" },
                                    onBack = { screen = "settings" })
                            } else key(section) { ProfileScreen(
                            initial = savedProfile,
                            currentWeight = weight,
                            section = section ?: ProfileSection.GOALS,
                            onManageWeight = { weightReturnScreen = "profile"; screen = "weight" },
                            onBack = ::finishSection,
                            onSave = { profile, goal ->
                                val originalWeight = profileState?.profile?.weightKg
                                val measured = profileState?.profile?.let { currentWeight(weightMeasurements.orEmpty(), it.weightKg, LocalDate.parse(date)).measurementDate != null } == true
                                profileStore.save(if (measured && originalWeight != null) profile.copy(weightKg = originalWeight) else profile, goal)
                                profileState = profileStore.load()
                                theme = profile.theme
                                finishSection()
                            },
                            ) }
                        }
                        "new" -> manualFoodState.SaveableStateProvider("manual-food") { Column {
                            BackButton(english, onClick = { screen = closeManualFood() })
                            if (scanError) Text(if (english) "Recognition failed. Enter values manually." else "Распознать не удалось. Введите значения вручную.")
                            ManualFoodScreen(suggestedName = suggestedName,
                                scannedFoodActions = scannedCode?.let { code ->
                                    {
                                        LinkScannedFood(database, code, english, manualFoodChanged) { food ->
                                            manualFoodChanged = false
                                            scannedAlternate = null
                                            scanError = false
                                            screen = closeManualFood()
                                            selected = food
                                        }
                                    }
                                },
                                onReadLabel = {
                                    if (labelSession?.review != null) labelSession.retake()
                                    screen = "label"
                                },
                                labelPreview = if (labelSession?.review != null) {
                                    { LabelReviewPhoto(labelSession, english) { screen = "label" } }
                                } else null,
                                onSave = { input ->
                                if (saving) return@ManualFoodScreen
                                saving = true
                                val unit = if (input.unit == ManualFoodUnit.GRAMS) "г" else "мл"
                                val originalSource = editingFood?.takeIf {
                                    !input.fromLabel && displayUnit(it.unit, false) == unit && it.caloriesPer100 == input.caloriesPer100 &&
                                        it.proteinPer100 == input.proteinPer100 && it.fatPer100 == input.fatPer100 &&
                                        it.carbohydratePer100 == input.carbsPer100
                                }
                                val food = Food(id = editingFood?.id ?: 0, name = input.name, unit = unit, caloriesPer100 = input.caloriesPer100,
                                    proteinPer100 = input.proteinPer100, fatPer100 = input.fatPer100,
                                    carbohydratePer100 = input.carbsPer100, defaultPortion = input.portion, defaultIsDrink = input.isDrink,
                                    source = originalSource?.source ?: if (input.fromLabel) FoodSource.LOCAL_LABEL else FoodSource.LOCAL_MANUAL,
                                    sourceRecordId = originalSource?.sourceRecordId ?: scannedCode.takeIf { input.fromLabel })
                                scope.launch {
                                    try {
                                        if (food.id != 0L) {
                                            dao.updateFood(food)
                                        } else if (savingToMyFoods) {
                                            dao.insertFood(food)
                                        } else {
                                            dao.saveNewFoodAndEntry(food, food.entry(saveDate, input.portion, meal, if (input.isDrink) input.portion else 0.0),
                                                scannedCode, scannedAlternate)
                                        }
                                        manualFoodState.removeState("manual-food")
                                        scannedCode = null
                                        recognizedLabel = null
                                        scanError = false
                                        screen = finishFoodForm(if (entryDate == null) "today" else "history")
                                        entryDate = null
                                    } catch (e: DuplicateBarcodeException) {
                                        if (screen == "new") duplicate = e.existing
                                    } catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { saveError = true }
                                    finally { saving = false }
                                }
                            }, english = english, recognized = recognizedLabel, catalogOnly = savingToMyFoods, initialFood = editingFood,
                                onDelete = editingFood?.takeIf { savingToMyFoods && !saving }?.let { food ->
                                    { foodPendingDelete = food }
                                },
                                onRecognitionApplied = { recognizedLabel = null },
                                onChanged = { manualFoodChanged = it })
                        } }
                        "foods", "catalog" -> Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val browseOnly = screen == "catalog"
                            val searchFocus = androidx.compose.ui.platform.LocalFocusManager.current
                            val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                            var previewFood by rememberSaveable(stateSaver = selectedFoodSaver) { mutableStateOf<Food?>(null) }
                            val catalogList = androidx.compose.foundation.lazy.rememberLazyListState()
                            val query = foodQuery
                            var collection by rememberSaveable { mutableStateOf<FoodCollection?>(null) }
                            fun toggleCollection(next: FoodCollection) {
                                collection = if (collection == next) null else next
                            }
                            val favoriteFoods = remember(pinned, foods, originalFoods, regionalFoods) {
                                if (pinned.isEmpty()) emptyList() else {
                                    val cards = foods.asSequence() + originalFoods.asSequence() +
                                        regionalFoods.values.asSequence().flatten().map { it.food }
                                    val index = cards.filter { it.favoriteKey() in favorites.keys }.associateBy { it.favoriteKey() }
                                    pinned.mapNotNull { index[it] }
                                }
                            }
                            fun openPortion(food: Food) {
                                scannedCode = null
                                searchFocus.clearFocus()
                                keyboard?.hide()
                                if (browseOnly) previewFood = food else selected = food
                            }
                            fun startManual(name: String) {
                                suggestedName = name
                                scannedCode = null
                                recognizedLabel = null
                                scanError = false
                                screen = "new"
                            }
                            var browseDishes by rememberSaveable { mutableStateOf(false) }
                            previewFood?.let { food ->
                                BackHandler { previewFood = null }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    BackButton(english, onClick = { previewFood = null })
                                    Text(if (english) "Food details" else "Карточка продукта",
                                        style = MaterialTheme.typography.titleLarge)
                                }
                                FoodNutritionCard(food, english)
                                return@Column
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BackButton(english, onClick = {
                                    screen = if (browseOnly) "settings" else if (choosingMeal) "choose-meal" else if (entryDate == null) "today" else "history"
                                    if (!choosingMeal) entryDate = null
                                    scannedCode = null
                                    recognizedLabel = null
                                })
                                val title = if (browseOnly) {
                                    if (english) "Food catalog" else "Каталог продуктов"
                                } else mealName(meal, english) + (entryDate?.let { " · ${formatDiaryDate(LocalDate.parse(it), english)}" } ?: "")
                                Text(title, style = MaterialTheme.typography.titleLarge)
                            }
                            DiaryField(query, { foodQuery = it; lastAdded = null }, if (english) "Search" else "Поиск")
                            if (!browseOnly) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).testTag("food-tools"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FoodTool(R.drawable.ic_diary_add, if (english) "Create" else "Создать") { startManual("") }
                                FoodTool(R.drawable.ic_food_scan, if (english) "Scan" else "Сканировать") {
                                    scanError = false; scannedCode = null; screen = "scan"
                                }
                                FoodTool(R.drawable.ic_food_recipe, if (english) "Recipe" else "Рецепт") {
                                    editingRecipe = null; editingRecipeId = null; screen = "recipe"
                                }
                            }
                            val search = remember(query, formerNames) { StarterCatalog.Search(query, formerNames) }
                            val barcodeIds = search.codeFragment?.let { digits ->
                                key(digits) {
                                    val ids by remember(dao, digits) { dao.observeBarcodeMatches(digits) }
                                        .collectAsState(initial = emptyList())
                                    remember(ids) { ids.toSet() }
                                }
                            }.orEmpty()
                            val savedMatches = remember(foods, search, browseDishes, sharedFoodIds, barcodeIds) {
                                foods.filter { (query.isNotBlank() || browseDishes == (it.id in sharedFoodIds)) &&
                                    (it.id in barcodeIds || search.matches(it)) }
                            }
                            val usage = if (query.isBlank()) emptyList() else
                                remember(dao) { dao.observeSearchUsage() }.collectAsState(initial = emptyList()).value
                            val history = remember(usage) { SearchHistory(usage) }
                            val ordering = remember(search, history, barcodeIds) { search.order(history, barcodeIds) }
                            val available = remember(starterFoods, ordering, browseDishes) {
                                when {
                                    query.isNotBlank() -> starterFoods.filter { search.matches(it.name) }.sortedWith(ordering).take(100)
                                    browseDishes -> starterFoods.filter(StarterCatalog::isPreparedDish)
                                    else -> starterFoods.filterNot(StarterCatalog::isPreparedDish).take(36)
                                }
                            }
                            val regionalMatches = remember(regionalFoods, ordering, browseDishes) {
                                regionalFoods.mapValues { (_, entries) ->
                                    search.regionalResults(entries, browseDishes, ordering)
                                }
                            }
                            val unsaved = remember(savedMatches, available) {
                                StarterCatalog.uniqueResults(savedMatches + available).filter { it.id == 0L }
                            }
                            val ranked = remember(ordering, savedMatches, available, regionalMatches) {
                                if (query.isBlank()) emptyList() else {
                                    val results = savedMatches + available + regionalMatches.values.flatten().map { it.food }
                                    StarterCatalog.uniqueResults(results).sortedWith(ordering)
                                }
                            }
                            lastAdded?.let {
                                Text(if (english) "Added: $it" else "Добавлено: $it", color = MaterialTheme.colorScheme.primary,
                                    maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                            LazyColumn(Modifier.weight(1f), state = catalogList, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (query.isBlank()) {
                                    favoriteFoodsSection(favoriteFoods, english, collection == FoodCollection.FAVORITES,
                                        { toggleCollection(FoodCollection.FAVORITES) }, ::openPortion,
                                        { key, delta -> updateFavorites { favoritesDao.move(key, delta) } }, favorites.toggle,
                                        saved = if (!browseDishes && savedMatches.isNotEmpty()) ({
                                            TextButton(modifier = Modifier.fillMaxWidth(), onClick = { toggleCollection(FoodCollection.SAVED) }) {
                                                val title = if (english) "My foods" else "Мои блюда"
                                                Text("$title (${savedMatches.size})")
                                                CollectionChevron(collection == FoodCollection.SAVED, english)
                                            }
                                        }) else null)
                                    if (!browseDishes && collection == FoodCollection.SAVED) {
                                        items(savedMatches, key = { "saved-${it.id}" }) { food ->
                                            CatalogItemLink(food, english, favorites, if (english) "My foods" else "Мои блюда") { openPortion(food) }
                                        }
                                    }
                                }
                                if (!browseOnly && query.isBlank()) item {
                                    MealShortcuts(dao, saveDate, meal, mealName(meal, english), english) {
                                        screen = if (entryDate == null) "today" else "history"
                                        entryDate = null
                                        choosingMeal = false
                                    }
                                }
                                if (query.isBlank()) item {
                                    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        DiaryChoice(if (english) "Products" else "Продукты", !browseDishes,
                                            modifier = Modifier.weight(1f)) { browseDishes = false }
                                        DiaryChoice(if (english) "Prepared dishes" else "Готовые блюда", browseDishes,
                                            modifier = Modifier.weight(1f)) { browseDishes = true }
                                    }
                                }
                                if (query.isNotBlank() && savedMatches.isEmpty() &&
                                    available.isEmpty() && regionalMatches.values.all { it.isEmpty() }) item {
                                        if (!browseOnly) TextButton(onClick = { startManual(query.trim()) }) {
                                            Text(if (english) "Create food" else "Создать продукт")
                                        }
                                        Text(if (english) "No matches" else "Ничего не найдено",
                                            style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 12.dp))
                                }
                                if (query.isNotBlank()) {
                                    items(ranked) { food ->
                                        val detail = when {
                                            food.id in sharedFoodIds -> if (english) "Shared catalog" else "Общий каталог"
                                            food.id > 0L -> if (english) "My foods" else "Мои блюда"
                                            food.source == FoodSource.NIAMNIAM_REFERENCE_RECIPE -> recipeEstimate(food, english)
                                            else -> "${formatDecimal(food.caloriesPer100, english)} " +
                                                (if (english) "kcal per 100 " else "ккал на 100 ") + displayUnit(food.unit, english)
                                        }
                                        CatalogItemLink(food, english, favorites, detail) { openPortion(food) }
                                    }
                                    return@LazyColumn
                                }

                                if (browseDishes) items(savedMatches, key = { "saved-${it.id}" }) { food ->
                                    CatalogItemLink(food, english, favorites, if (english) "Shared catalog" else "Общий каталог") { openPortion(food) }
                                }
                                if (query.isBlank() && !browseDishes && available.isNotEmpty()) item {
                                    Text(if (english) "Basic foods" else "Базовые продукты", style = MaterialTheme.typography.titleMedium)
                                }
                                items(unsaved) { food ->
                                    CatalogItemLink(food, english, favorites) { openPortion(food) }
                                }
                                regionalMatches.forEach { (source, availableRegional) ->
                                    items(availableRegional, key = { "${source.name}-${it.id}" }) { entry ->
                                        val card = foods.firstOrNull { it.isSavedCopyOf(entry.food) } ?: entry.food
                                        CatalogItemLink(card, english, favorites) { openPortion(card) }
                                    }
                                }
                            }
                        }
                        else -> {
                          Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                          Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val dateLocale = if (english) java.util.Locale.ENGLISH else java.util.Locale.forLanguageTag("ru")
                            val displayDate = LocalDate.parse(date).format(java.time.format.DateTimeFormatter.ofPattern(if (english) "EEE, MMM d" else "EEE, d MMMM", dateLocale))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (english) "Today" else "Сегодня", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                                Text(displayDate.replaceFirstChar { it.titlecase(dateLocale) }, Modifier.weight(1.3f),
                                    textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
                            }
                            val goal = goalForDate(profileState?.goals.orEmpty(), LocalDate.parse(date))
                            TodaySummary(DiaryItem(entries.sumOf { it.calories }, entries.sumOf { it.protein },
                                entries.sumOf { it.fat }, entries.sumOf { it.carbohydrate }, entries.sumOf { it.drinkMl }),
                                goal, english, emptyDay = entries.all { it.isWaterEntry() }, onSetGoals = { goalOrigin = screen; screen = "profile" })
                            TodayLog(date, entries, goal?.waterMl, english,
                                onAddWater = { waterDate = date }, onMyFoods = { screen = "my-foods" },
                                onAddMeal = { meal = it; entryDate = null; choosingMeal = false; screen = "foods" },
                                onEdit = { todayEditingId = it }, onDelete = { todayDeleteId = it })
                            val today = LocalDate.parse(date)
                            val period = chartStart?.let {
                                CaloriesPeriod(LocalDate.parse(it), LocalDate.parse(requireNotNull(chartEnd)))
                            } ?: CaloriesPeriod.lastWeek(today)
                            CaloriesChart(today, period, collectChartCalories(dao, period), english) {
                                val custom = it.takeUnless { selected -> selected == CaloriesPeriod.lastWeek(today) }
                                chartStart = custom?.start?.toString()
                                chartEnd = custom?.end?.toString()
                            }
                            entries.firstOrNull { it.id == todayEditingId }?.let { entry ->
                                DiaryEntryEditor(entry, english, onDismiss = { todayEditingId = null }, onUpdate = dao::update)
                            }
                            entries.firstOrNull { it.id == todayDeleteId }?.let { entry ->
                                DiarySheet(
                                    onDismissRequest = { todayDeleteId = null },
                                    title = { Text(if (english) "Delete entry?" else "Удалить запись?") },
                                    text = { Text(StarterCatalog.displayName(entry.name, english)) },
                                    dismissButton = { DiaryAction(secondary = true, onClick = { todayDeleteId = null }) { Text(if (english) "Cancel" else "Отмена") } },
                                    confirmButton = {
                                        DiaryAction(destructive = true, onClick = {
                                            todayDeleteId = null
                                            scope.launch {
                                                try { dao.delete(entry.id) }
                                                catch (exception: CancellationException) { throw exception }
                                                catch (_: Exception) { saveError = true }
                                            }
                                        }) {
                                            Text(if (english) "Delete entry" else "Удалить запись")
                                        }
                                    },
                                )
                            }
                          }
                            DiaryAction(onClick = {
                                entryDate = null
                                choosingMeal = true
                                screen = "choose-meal"
                            }) {
                                Text(if (english) "Add entry" else "Добавить запись")
                            }
                          }
                        }
                    }
                  }
                }
                duplicate?.let { existing ->
                    DiarySheet(
                        onDismissRequest = { duplicate = null },
                        title = { Text(if (english) "Code already in use" else "Код уже используется") },
                        text = { Text(if (english) "This code belongs to “${existing.name}”. Opening it discards your draft."
                            else "Этот код уже привязан к «${existing.name}». При переходе введённые данные будут потеряны.") },
                        dismissButton = { DiaryAction(secondary = true, onClick = { duplicate = null }) {
                            Text(if (english) "Keep editing" else "Продолжить ввод")
                        } },
                        confirmButton = { DiaryAction(onClick = {
                            duplicate = null
                            manualFoodChanged = false
                            screen = closeManualFood()
                            selected = existing
                        }) { Text(if (english) "Open saved product" else "Открыть сохранённый продукт") } },
                    )
                }
                if (screen == "new" && confirmManualExit) {
                    DiarySheet(
                        onDismissRequest = { confirmManualExit = false },
                        title = { Text(if (english) "Discard your changes?" else "Выйти без сохранения?") },
                        text = { Text(if (english) "The values you entered will be lost." else "Введённые значения будут потеряны.") },
                        dismissButton = { DiaryAction(secondary = true, onClick = { confirmManualExit = false }) {
                            Text(if (english) "Keep editing" else "Продолжить ввод")
                        } },
                        confirmButton = { DiaryAction(destructive = true, onClick = {
                            confirmManualExit = false
                            manualFoodChanged = false
                            screen = closeManualFood()
                        }) { Text(if (english) "Leave without saving" else "Выйти без сохранения") } },
                    )
                }
                if (saveError) {
                    AlertDialog(
                        onDismissRequest = { saveError = false },
                        title = { Text(if (english) "Could not save" else "Не удалось сохранить") },
                        text = { Text(if (english) "Check available storage and try again." else "Проверьте свободное место и попробуйте ещё раз.") },
                        confirmButton = { TextButton(onClick = { saveError = false }) { Text("OK") } },
                    )
                }
                waterDate?.let { targetDate ->
                    var waterAmount by rememberSaveable { mutableStateOf("") }
                    var savingWater by remember { mutableStateOf(false) }
                    var waterError by remember { mutableStateOf(false) }
                    val water = waterAmount.trim().replace(',', '.').toDoubleOrNull()
                        ?.takeIf { it.isFinite() && it > 0 }
                    DiarySheet(
                        busy = savingWater,
                        onDismissRequest = { if (!savingWater) waterDate = null },
                        title = { Text(if (english) "Add water" else "Добавить воду") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                DiaryField(waterAmount, { waterAmount = it }, enabled = !savingWater,
                                    error = if (waterAmount.isNotBlank() && water == null) (if (english) "Enter a positive volume." else "Введите объём больше нуля.") else null,
                                    label = if (english) "Amount, ml" else "Объём, мл",
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    for (preset in listOf(150, 250, 500)) {
                                        DiaryChoice("$preset ${displayUnit("ml", english)}", selected = water == preset.toDouble(),
                                            enabled = !savingWater, modifier = Modifier.weight(1f)) { waterAmount = preset.toString() }
                                    }
                                }
                                Text(if (english) "Water will be logged for this day." else "Запись появится в дневнике за этот день.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (waterError) Text(if (english) "Could not save the water entry. Try again." else "Не удалось записать воду. Попробуйте ещё раз.",
                                    color = MaterialTheme.colorScheme.error)
                            }
                        },
                        confirmButton = {
                            DiaryAction(enabled = water != null && !savingWater, onClick = {
                                if (savingWater) return@DiaryAction
                                val volume = water ?: return@DiaryAction
                                savingWater = true
                                waterError = false
                                scope.launch {
                                    try {
                                        dao.insert(DiaryEntry(date = targetDate, meal = WATER_MEAL,
                                            name = if (english) "Water" else "Вода", amount = volume, unit = "мл",
                                            calories = 0.0, protein = 0.0, fat = 0.0, carbohydrate = 0.0, drinkMl = volume))
                                        waterDate = null
                                        if (screen == "choose-meal") {
                                            screen = if (entryDate == null) "today" else "history"
                                            entryDate = null
                                            choosingMeal = false
                                        }
                                    } catch (exception: CancellationException) { throw exception }
                                    catch (_: Exception) { waterError = true }
                                    finally { savingWater = false }
                                }
                            }) { Text(if (english) "Log water" else "Записать воду") }
                        },
                        dismissButton = { DiaryAction(secondary = true, enabled = !savingWater, onClick = { waterDate = null }) { Text(if (english) "Cancel" else "Отмена") } },
                    )
                }
                foodPendingDelete?.let { food ->
                    DeleteSavedFoodDialog(food, english,
                        onDismiss = { foodPendingDelete = null },
                        delete = { id -> check(database.deletePersonalFood(id)) },
                        onDeleted = {
                            foodPendingDelete = null
                            if (screen == "new" || screen == "recipe") {
                                manualFoodState.removeState("manual-food")
                                recognizedLabel = null
                                scannedCode = null
                                scanError = false
                                editingRecipeId = null
                                editingRecipe = null
                                screen = finishFoodForm("my-foods")
                            }
                        },
                    )
                }
                proposalFood?.let { food ->
                    SavedCatalogProposalDialog(food, database, english, onDismiss = { proposalFood = null })
                }
                selected?.let { food ->
                    val defaultPortion = food.defaultPortion ?: 100.0
                    val displayedPortion = formatDecimal(defaultPortion, english)
                    var amount by rememberSaveable(food) { mutableStateOf(displayedPortion) }
                    var portions by rememberSaveable(food) { mutableStateOf("1") }
                    var saveDefault by rememberSaveable(food) { mutableStateOf(false) }
                    var countAsDrink by rememberSaveable(food) { mutableStateOf(food.defaultIsDrink) }
                    var drinkVolume by rememberSaveable(food) { mutableStateOf("") }
                    fun invalidNumber(number: Double?): String? =
                        if (number != null && number.isFinite() && number > 0) null
                        else if (english) "Enter a number greater than zero." else "Введите число больше нуля."
                    val unitWeight = if (amount == displayedPortion) defaultPortion else amount.replace(',', '.').toDoubleOrNull()
                    val count = portions.replace(',', '.').toDoubleOrNull()
                    val value = if (unitWeight != null && count != null) unitWeight * count else null
                    val volume = if (!countAsDrink) 0.0 else if (food.unit == "мл" || food.unit == "ml") value
                        else drinkVolume.replace(',', '.').toDoubleOrNull()
                    val recipe by database.recipeDao().observeRecipe(food.id).collectAsState(initial = null)
                    val ingredients by database.recipeDao().observeIngredients(food.id).collectAsState(initial = emptyList())
                    if (proposalFood == null) DiarySheet(
                        busy = saving,
                        onDismissRequest = { selected = null; scannedCode = null },
                        title = {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(StarterCatalog.displayName(food.name, english), Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium)
                                TextButton(enabled = !saving, onClick = { selected = null; scannedCode = null }) {
                                    Text(if (english) "Cancel" else "Отмена")
                                }
                            }
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.weight(1f)) {
                                        DiaryField(portions, { portions = it },
                                            error = invalidNumber(count), label = if (english) "Portions" else "Порций",
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                                    }
                                    Box(Modifier.weight(1f)) {
                                        DiaryField(amount, { amount = it },
                                            error = invalidNumber(unitWeight),
                                            label = (if (english) "Portion" else "Порция") + ", " + displayUnit(food.unit, english),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                                    }
                                }
                                if (value != null && value.isFinite() && value > 0) {
                                    val total = formatDecimal(value, english)
                                    val calories = formatDecimal(food.caloriesPer100 * (value / 100), english)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("$total ${displayUnit(food.unit, english)}", style = MaterialTheme.typography.titleSmall)
                                        Text(if (english) "$calories kcal" else "$calories ккал", style = MaterialTheme.typography.titleSmall)
                                    }
                                    MacroColumns(listOf(food.proteinPer100, food.fatPer100, food.carbohydratePer100)
                                        .map { it * (value / 100) }, null, english)
                                }
                                Row(Modifier.fillMaxWidth().toggleable(saveDefault, role = Role.Checkbox) { saveDefault = it },
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = saveDefault, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                                    Text(if (english) "Save as usual portion" else "Сохранить обычный вес порции")
                                }
                                Row(Modifier.fillMaxWidth().toggleable(countAsDrink, role = Role.Checkbox) { countAsDrink = it },
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = countAsDrink, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                                    Text(if (english) "Count as a drink" else "Учесть как напиток")
                                }
                                if (countAsDrink && food.unit != "мл" && food.unit != "ml") {
                                    DiaryField(drinkVolume, { drinkVolume = it }, error = invalidNumber(volume),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        label = if (english) "Total volume, ml" else "Общий объём, мл")
                                }
                            }
                        },
                        confirmButton = {
                            val valid = !saving && unitWeight != null && unitWeight.isFinite() && unitWeight > 0 &&
                                count != null && count.isFinite() && count > 0 && value != null && value.isFinite() && value > 0 &&
                                volume != null && volume.isFinite() && (if (countAsDrink) volume > 0 else volume == 0.0)
                            fun addPortion(keepOpen: Boolean) {
                                if (saving || !valid) return
                                saving = true
                                scope.launch {
                                    try {
                                        database.withTransaction {
                                            if (food.id == 0L) {
                                                val saved = food.copy(
                                                    defaultPortion = if (saveDefault) unitWeight else food.defaultPortion,
                                                    defaultIsDrink = countAsDrink,
                                                )
                                                dao.saveNewFoodAndEntry(saved, food.entry(saveDate, value!!, meal, volume!!), scannedCode)
                                            } else {
                                                if (saveDefault || food.defaultIsDrink != countAsDrink) {
                                                    dao.updateFood(food.copy(
                                                        defaultPortion = if (saveDefault) unitWeight else food.defaultPortion,
                                                        defaultIsDrink = countAsDrink,
                                                    ))
                                                }
                                                dao.insert(food.entry(saveDate, value!!, meal, volume!!))
                                            }
                                        }
                                        scannedCode = null
                                        selected = null
                                        if (keepOpen) {
                                            foodQuery = ""
                                            lastAdded = StarterCatalog.displayName(food.name, english)
                                        } else {
                                            screen = if (entryDate == null) "today" else "history"
                                            entryDate = null
                                            choosingMeal = false
                                        }
                                    } catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { saveError = true }
                                    finally { saving = false }
                                }
                            }
                            DiaryAction(enabled = valid, secondary = true, onClick = { addPortion(true) }) {
                                Text(if (english) "Add and continue" else "Добавить и продолжить")
                            }
                            DiaryAction(enabled = valid, onClick = { addPortion(false) }) {
                                Text(addToMealLabel(meal, english))
                            }
                        },
                        dismissButton = {
                            if (food.id > 0L && food.id !in sharedFoodIds) {
                                TextButton(onClick = { proposalFood = food }, enabled = !saving) {
                                    Text(catalogProposalLabel(english))
                                }
                            }
                            if (recipe != null && ingredients.isNotEmpty()) {
                                TextButton(enabled = !saving, onClick = {
                                    editingRecipe = ExistingRecipe(food, recipe!!.cookedWeight, ingredients.map { it.toIngredient() })
                                    editingRecipeId = food.id
                                    selected = null
                                    screen = "recipe"
                                }) { Text(if (english) "Edit recipe" else "Изменить рецепт") }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun collectChartCalories(dao: DiaryDao, period: CaloriesPeriod): Map<LocalDate, Double>? {
    val totalsFlow = remember(dao, period) {
        dao.observeDailyCalories(period.start.toString(), period.end.toString())
    }
    val totals by key(period, dao) { totalsFlow.collectAsState(initial = null) }
    return remember(totals) {
        totals?.associate { LocalDate.parse(it.date) to it.calories }
    }
}

@Composable
internal fun DiaryAddButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilledTonalIconButton(onClick = onClick, modifier = modifier.size(48.dp)) {
        Icon(painterResource(R.drawable.ic_diary_add), contentDescription = label)
    }
}

@Composable
private fun PrimaryNavigation(current: String, english: Boolean, enabled: Boolean, onNavigate: (String) -> Unit) {
    val destinations = listOf(
        Triple("today", if (english) "Home" else "Главная", R.drawable.ic_nav_home),
        Triple("history", if (english) "History" else "История", R.drawable.ic_nav_history),
        Triple("settings", if (english) "Settings" else "Настройки", R.drawable.ic_nav_settings),
    )
    NavigationBar {
        for ((route, title, icon) in destinations) {
            NavigationBarItem(
                selected = current == route,
                onClick = { if (current != route) onNavigate(route) },
                enabled = enabled,
                modifier = Modifier.testTag("navigation-$route"),
                icon = { Icon(painterResource(icon), contentDescription = null) },
                label = { Text(title) },
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.FoodTool(icon: Int, title: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.weight(1f).fillMaxHeight(),
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(painterResource(icon), contentDescription = null)
            Text(title, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun CatalogItemLink(
    food: Food, english: Boolean, favorites: FavoriteControls? = null,
    detail: String? = if (food.source == FoodSource.NIAMNIAM_REFERENCE_RECIPE) recipeEstimate(food, english) else null,
    onClick: () -> Unit,
) {
    val nutrition = formatDecimal(food.caloriesPer100, english) +
        (if (english) " kcal per 100 " else " ккал на 100 ") + displayUnit(food.unit, english)
    SettingsLink(StarterCatalog.displayName(food.name, english), if (food.id > 0L && detail != null) "$detail · $nutrition" else detail ?: nutrition,
        trailing = favorites?.let { { it.Star(food, english) } }, onClick = onClick)
}

private fun recipeEstimate(food: Food, english: Boolean): String {
    val value = formatDecimal(food.caloriesPer100, english)
    return if (english) "Estimate · ≈ $value kcal per 100 g" else "По рецепту · ≈ $value ккал на 100 г"
}

@Composable
private fun SettingsLink(
    title: String, detail: String?, icon: Int? = null, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit,
) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        ListItem(
            headlineContent = { Text(title) },
            leadingContent = icon?.let { { Icon(painterResource(it), contentDescription = null, tint = MaterialTheme.colorScheme.primary) } },
            supportingContent = if (icon == null && detail != null) ({ Text(detail) }) else null,
            trailingContent = trailing ?: {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (icon != null && detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium)
                    Icon(painterResource(R.drawable.ic_nav_next), contentDescription = null)
                }
            },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
        )
    }
}

internal fun displayUnit(unit: String, english: Boolean): String = when (unit) {
    "г", "g" -> if (english) "g" else "г"
    "мл", "ml" -> if (english) "ml" else "мл"
    else -> unit
}

internal val diaryMeals = listOf("breakfast", "lunch", "dinner", "snack")
private val diaryActionSize = Modifier.fillMaxWidth().heightIn(min = 52.dp)

internal fun mealName(meal: String, english: Boolean): String = when (meal) {
    "breakfast" -> if (english) "Breakfast" else "Завтрак"
    "lunch" -> if (english) "Lunch" else "Обед"
    "dinner" -> if (english) "Dinner" else "Ужин"
    else -> if (english) "Snack" else "Перекус"
}

internal fun addToMealLabel(meal: String, english: Boolean): String = if (english) {
    "Add to ${mealName(meal, true).lowercase()}"
} else when (meal) {
    "breakfast" -> "Добавить на завтрак"
    "lunch" -> "Добавить на обед"
    "dinner" -> "Добавить на ужин"
    else -> "Добавить перекус"
}

internal val selectedFoodSaver = Saver<Food?, Bundle>(
    save = { food -> food?.let {
        Bundle().apply {
            putLong("id", it.id)
            putString("name", it.name)
            putString("unit", it.unit)
            putDouble("calories", it.caloriesPer100)
            putDouble("protein", it.proteinPer100)
            putDouble("fat", it.fatPer100)
            putDouble("carbs", it.carbohydratePer100)
            it.defaultPortion?.let { portion -> putDouble("portion", portion) }
            putBoolean("drink", it.defaultIsDrink)
            putString("source", it.source.name)
            putString("sourceRecordId", it.sourceRecordId)
        }
    } },
    restore = { saved ->
        Food(
            id = saved.getLong("id"),
            name = requireNotNull(saved.getString("name")),
            unit = requireNotNull(saved.getString("unit")),
            caloriesPer100 = saved.getDouble("calories"),
            proteinPer100 = saved.getDouble("protein"),
            fatPer100 = saved.getDouble("fat"),
            carbohydratePer100 = saved.getDouble("carbs"),
            defaultPortion = if (saved.containsKey("portion")) saved.getDouble("portion") else null,
            defaultIsDrink = saved.getBoolean("drink"),
            source = FoodSource.entries.firstOrNull { it.name == saved.getString("source") } ?: FoodSource.LEGACY_UNKNOWN,
            sourceRecordId = saved.getString("sourceRecordId"),
        )
    },
)

internal fun Food.entry(date: String, amount: Double, meal: String, volume: Double = if (unit == "мл" || unit == "ml") amount else 0.0): DiaryEntry = DiaryEntry(
    date = date, meal = meal, name = name, amount = amount, unit = unit,
    calories = PortionCalculator.scale(caloriesPer100, amount),
    protein = PortionCalculator.scale(proteinPer100, amount),
    fat = PortionCalculator.scale(fatPer100, amount),
    carbohydrate = PortionCalculator.scale(carbohydratePer100, amount),
    drinkMl = volume,
)

private fun themeTitle(option: AppTheme, english: Boolean) = when (option) {
    AppTheme.LIGHT -> if (english) "Light" else "Светлая"
    AppTheme.DARK -> if (english) "Dark" else "Тёмная"
    AppTheme.FOREST -> if (english) "Forest" else "Лесная"
}
