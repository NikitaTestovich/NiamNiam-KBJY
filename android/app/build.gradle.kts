import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    sourceSets.getByName("androidTest").assets.srcDir("../../data/catalog-acceptance")
    namespace = "com.niamniam.kbjy"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        applicationId = providers.gradleProperty("deviceTestApplicationId").getOrElse("com.niamniam.kbjy")
        manifestPlaceholders["appLabel"] = if (applicationId == "com.niamniam.kbjy") "NiamNiam KBJY" else "NiamNiam QA"
        minSdk = 26
        targetSdk = 37
        versionCode = providers.gradleProperty("appVersionCode").get().toInt()
        versionName = providers.gradleProperty("appVersionName").get()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["notAnnotation"] = "com.niamniam.kbjy.DemoDataCommand"
        val intake = providers.gradleProperty("catalogIntakeUrl").getOrElse("")
        require(intake.isEmpty() || intake.matches(Regex("https://script\\.google\\.com/macros/s/[A-Za-z0-9_-]+/exec")))
        buildConfigField("String", "CATALOG_INTAKE_URL", "\"$intake\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    buildTypes {
        debug {
            enableUnitTestCoverage = true
            enableAndroidTestCoverage = true
        }
        release {
            ndk {
                abiFilters += setOf("arm64-v8a", "armeabi-v7a")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

val ocrArchive = file("libs/tesseract4android-${libs.tesseract.get().version}-png1.6.59.aar")
val ocrSha256 = MessageDigest.getInstance("SHA-256").digest(ocrArchive.readBytes())
    .joinToString("") { "%02x".format(it) }
check(ocrSha256 == "ed4d86cb0e4bb784f7678d5b76b0759ab9ae67a97079ec7f8fbe83a5b202c6e2") {
    "Unexpected OCR archive. See docs/native-ocr-0.73.md"
}

dependencies {
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.exif)
    implementation(libs.mlkit.barcode)
    implementation(libs.zxing.core)
    implementation(files(ocrArchive))
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.work.testing)
    androidTestImplementation(libs.androidx.test.espresso)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Resolve AGP's own runner classpath without executing instrumentation or pinning a second JUnit version.
tasks.register("prepareAndroidRunner") {
    group = "verification"
    val runner = tasks.named("connectedDebugAndroidTest")
    doLast {
        val files = runner.get().inputs.files.files
        val launcher = files.firstOrNull { it.name.startsWith("junit-platform-launcher-") && it.isFile }
        checkNotNull(launcher) { "JUnit Platform launcher missing from Android test inputs" }
        logger.lifecycle("Resolved Android runner with ${launcher.name}")
    }
}

// Measured unit-test baseline for hand-written, Android-independent source files.
// These are counts of uncovered lines/branches, not a claimed whole-app target.
tasks.register("verifyUnitCoverageBaseline") {
    group = "verification"
    description = "Fails if pure-logic unit coverage regresses from the measured baseline."
    dependsOn("createDebugUnitTestCoverageReport")
    doLast {
        val baseline = mapOf(
            "com.niamniam.kbjy/DisplayNumbers.kt" to (0 to 0),
            "com.niamniam.kbjy/GoalCalculator.kt" to (0 to 8),
            "com.niamniam.kbjy/PortionCalculator.kt" to (0 to 14),
            "com.niamniam.kbjy/DiaryTotals.kt" to (0 to 0),
            "com.niamniam.kbjy/CaloriesPeriod.kt" to (0 to 0),
            "com.niamniam.kbjy/CalorieTicks.kt" to (0 to 0),
            "com.niamniam.kbjy/FoodSourceLabel.kt" to (0 to 1),
            "com.niamniam.kbjy.scanner/CodeSelection.kt" to (0 to 3),
            "com.niamniam.kbjy.profile/CurrentWeight.kt" to (0 to 0),
            "com.niamniam.kbjy.profile/ProfileGoals.kt" to (2 to 6),
            "com.niamniam.kbjy.scanner/PhotoSampling.kt" to (0 to 0),
            "com.niamniam.kbjy.scanner/CropGeometry.kt" to (0 to 0),
            "com.niamniam.kbjy.scanner/LabelQuality.kt" to (0 to 0),
            "com.niamniam.kbjy.scanner/LabelConsensus.kt" to (0 to 4),
            "com.niamniam.kbjy.scanner/LabelGrid.kt" to (0 to 4),
            "com.niamniam.kbjy.scanner/LabelHeaderRecovery.kt" to (0 to 0),
            "com.niamniam.kbjy.scanner/LabelTableRows.kt" to (0 to 8),
            "com.niamniam.kbjy.scanner/LabelLineRecovery.kt" to (0 to 4),
            "com.niamniam.kbjy.scanner/LabelCells.kt" to (0 to 6),
            "com.niamniam.kbjy.scanner/RuledLabel.kt" to (0 to 10),
            "com.niamniam.kbjy.scanner/LabelParser.kt" to (0 to 4),
            "com.niamniam.kbjy.scanner/LabelOcrFallback.kt" to (0 to 4),
            "com.niamniam.kbjy.reports/DailyReport.kt" to (2 to 11),
            "com.niamniam.kbjy.reports/XlsxExporter.kt" to (2 to 10),
            "com.niamniam.kbjy.update/DownloadAddress.kt" to (0 to 3),
            "com.niamniam.kbjy.update/ReleaseSelection.kt" to (0 to 9),
            "com.niamniam.kbjy.update/UpdatePayload.kt" to (0 to 3),
            "com.niamniam.kbjy.update/UpdateValidation.kt" to (0 to 3),
            "com.niamniam.kbjy.update/UpdateDownloader.kt" to (1 to 2),
        )
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "")
            setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
        }
        val report = factory.newDocumentBuilder().parse(layout.buildDirectory.file("reports/coverage/test/debug/report.xml").get().asFile)
        val observed = mutableSetOf<String>()
        val packages = report.getElementsByTagName("package")
        for (i in 0 until packages.length) {
            val pkg = packages.item(i) as org.w3c.dom.Element
            val files = pkg.getElementsByTagName("sourcefile")
            for (j in 0 until files.length) {
                val source = files.item(j) as org.w3c.dom.Element
                val key = pkg.getAttribute("name").replace('/', '.') + "/" + source.getAttribute("name")
                val limits = baseline[key] ?: continue
                val counters = source.getElementsByTagName("counter")
                val values = (0 until counters.length).associate { index ->
                    val counter = counters.item(index) as org.w3c.dom.Element
                    counter.getAttribute("type") to counter.getAttribute("missed").toInt()
                }
                check(values.containsKey("LINE")) { "Missing line counter for $key" }
                val lines = values.getValue("LINE")
                val branches = values["BRANCH"] ?: 0
                check(lines <= limits.first && branches <= limits.second) {
                    "Coverage regression in $key: $lines missed lines / $branches missed branches; baseline ${limits.first} / ${limits.second}. Add meaningful tests."
                }
                observed += key
            }
        }
        check(observed == baseline.keys) { "Coverage report is missing files: ${baseline.keys - observed}" }
        logger.lifecycle("Unit coverage baseline passed for ${observed.size} pure-logic source files.")
    }
}
