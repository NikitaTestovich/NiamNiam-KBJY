# Как обновить библиотеки вручную · NiamNiam 0.67

## Что сейчас нужно сделать

Для устранения замечания по libpng нужна новая сборка Tesseract4Android с исправленной библиотекой внутри. В проверенной версии 4.9.0 обе ARM-сборки содержат libpng 1.6.48. Не меняйте отдельные файлы .so и не скачивайте их со случайных сайтов. Если доступна только 4.9.0 и поставщик не подтвердил перенос исправления, оставьте версию без изменений. Это повод отложить выпуск до решения вопроса.

## 1. Подготовка

1. Откройте в Android Studio через **File → Open** папку проекта с окончанием `CalorieDiary-Android\android`.
2. В окне **Project** перейдите в режим **Project** и найдите [gradle/libs.versions.toml](../android/gradle/libs.versions.toml). В нём теперь собраны номера версий, включая `ocr`, `exif`, `zxing`, `mlkitBarcode` и `composeBom`.
3. Откройте PowerShell 7 в корне **CalorieDiary-Android**. На рабочем компьютере владельца можно вставить блок ниже. Он проверяет пути и копирует две настройки в новую локальную папку без замены прежних копий.

```powershell
# Выполняйте из корня проекта. При необходимости укажите свои пути к JDK и SDK.
if (!$env:JAVA_HOME) { $env:JAVA_HOME = "$env:ProgramFiles\Android\Android Studio\jbr" }
if (!$env:ANDROID_HOME) { $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk" }
$python = "$env:USERPROFILE\.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe"
if (!(Test-Path $python)) { $python = 'python' }
& $python -c "import sys; assert sys.version_info >= (3,11); print(sys.version)"
if ($LASTEXITCODE) { throw 'Нужен Python 3.11 или новее' }
$backup = New-Item -ItemType Directory -Path ('.android\before-libs-' + (Get-Date -Format yyyyMMdd-HHmmss)) -ErrorAction Stop
Copy-Item android\gradle\libs.versions.toml,android\gradle\verification-metadata.xml -Destination $backup.FullName
$backup.FullName
```

Команды ниже выполняйте в том же окне. Используйте текущую рабочую копию без сброса других правок.

## 2. Выбор новой версии OCR

1. Запустите из корня `& $python -X utf8 scripts/ci/check_library_versions.py`. Нужен интернет. Скрипт читает реестры Google Maven, Maven Central и JitPack. Найдите строку `cz.adaptech.tesseract4android:tesseract4android`. Если метаданные недоступны, результат не подтверждён.
2. Если в реестре появился стабильный номер выше 4.9.0, проверьте у поставщика версию вложенной libpng и поддержку arm64-v8a, armeabi-v7a и x86_64 для эмулятора. Для [CVE-2025-64720](https://nvd.nist.gov/vuln/detail/CVE-2025-64720) исправление вышло в 1.6.51. Сверьте также [последующие исправления libpng](https://www.libpng.org/pub/png/libpng.html). Версия 1.6.51 сама по себе не является гарантией безопасности.
3. Измените только `ocr = "4.9.0"` на подтверждённый номер. Сохраните файл. Не меняйте minSdk и ключи подписи. Если новой версии нет, запросите у поставщика исправленный AAR с данными о сборке и контрольной суммой. Не подставляйте вымышленный номер.

## 3. Проверка зависимостей и сборка

При первом обновлении Gradle скачает новые файлы. Сначала сформируйте список контрольных сумм.

```powershell
Push-Location android
try {
    .\gradlew.bat --write-verification-metadata sha256 :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease
    if ($LASTEXITCODE) { throw 'Сборка остановилась. Проверьте первую ошибку Gradle.' }
} finally { Pop-Location }
git diff --no-index -- "$($backup.FullName)\verification-metadata.xml" android/gradle/verification-metadata.xml
```

Для git diff код 1 означает наличие отличий. Сверьте новые SHA-256 с доверенными данными поставщика. При изменении хеша уже известной версии, удалении старых записей или неожиданных библиотеках остановитесь. Автоматически записанные хеши ещё не подтверждают происхождение файлов. Затем нажмите **Sync Project with Gradle Files** и выполните проверку.

```powershell
Push-Location android
try {
    .\gradlew.bat --offline --dependency-verification strict :app:verifyUnitCoverageBaseline :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease
    if ($LASTEXITCODE) { throw 'Проверка Gradle не прошла' }
} finally { Pop-Location }
& $python scripts/ci/native_versions.py android/app/build/outputs/apk/release/app-release-unsigned.apk
```

Ожидайте BUILD SUCCESSFUL, затем найдите две строки libpngx.so в отчёте. На текущей 4.9.0 проверка намеренно возвращает код 2. Если версия не определена, запросите у поставщика список компонентов сборки (SBOM). Не закрывайте замечание по одному имени файла или номеру родительской библиотеки.

## 4. Проверка камеры

В **Device Manager** запустите существующий **NiamNiamTest**. В Android Studio выберите именно его. В `app/src/androidTest/java/com/niamniam/kbjy` по очереди запустите через зелёный треугольник CameraOrientationTest, CaptureScreenTest, LabelRecognizerTest и BarcodeTest. Убедитесь, что проходят русские и английские этикетки, поворот снимка, QR и EAN-13. На телефоне используйте отдельную тестовую копию и проверьте мелкий шрифт на упаковке. Не устанавливайте неподписанный release APK.

## 5. Compose и платформа

Переход на Compose BOM 2026.12.00 требует compileSdk 37.1. Если решите обновить, в Android Studio откройте **Tools → SDK Manager → SDK Platforms → Show Package Details** и проверьте наличие Android SDK Platform 37.1. Если платформа доступна, установите её через Apply. Если Windows блокирует установку, не отключайте защиту. Сохраните действующий BOM 2026.09.00 и вернитесь к задаче после разрешения установки. Одной установки SDK недостаточно. Переход на минорную платформу требует совместимой конфигурации compileSdk в Gradle и той же платформы в CI. Выполняйте это отдельно от OCR.

## 6. Возврат к предыдущему состоянию

Если после создания копии вы меняли только эти два файла, закройте редактор этих файлов и в том же PowerShell выполните следующий блок. При наличии других правок восстановите только нужные строки через сравнение файлов.

```powershell
Copy-Item -LiteralPath "$($backup.FullName)\libs.versions.toml" -Destination android\gradle\libs.versions.toml
Copy-Item -LiteralPath "$($backup.FullName)\verification-metadata.xml" -Destination android\gradle\verification-metadata.xml
```

Повторите синхронизацию и строгую проверку. Эти действия не меняют GitHub, данные на телефоне и ключи.
