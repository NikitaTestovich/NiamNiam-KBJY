# Актуальность библиотек · 12 декабря 2026

## Исходное состояние до обновления

Проверены прямые зависимости и плагины модуля Android с явно заданной версией. Для UI, Material 3 и Compose Test проверяем единый [Compose BOM](https://developer.android.com/develop/ui/compose/bom/bom-mapping). Использованы find-docs и метаданные Maven по ссылкам в таблице. Числовые версии сравниваются по компонентам, предварительные выпуски исключены.

| Модуль | В проекте | Стабильная в реестре | Статус |
|---|---|---|---|
| [androidx.activity:activity-compose](https://dl.google.com/dl/android/maven2/androidx/activity/activity-compose/maven-metadata.xml) | 1.11.0 | 1.13.0 | обновление |
| [androidx.compose:compose-bom](https://dl.google.com/dl/android/maven2/androidx/compose/compose-bom/maven-metadata.xml) | 2025.11.01 | 2026.12.00 | обновление |
| [androidx.core:core-ktx](https://dl.google.com/dl/android/maven2/androidx/core/core-ktx/maven-metadata.xml) | 1.17.0 | 1.19.1 | обновление |
| [androidx.room:room-compiler](https://dl.google.com/dl/android/maven2/androidx/room/room-compiler/maven-metadata.xml) | 2.8.1 | 2.8.5 | обновление |
| [androidx.room:room-ktx](https://dl.google.com/dl/android/maven2/androidx/room/room-ktx/maven-metadata.xml) | 2.8.1 | 2.8.5 | обновление |
| [androidx.room:room-runtime](https://dl.google.com/dl/android/maven2/androidx/room/room-runtime/maven-metadata.xml) | 2.8.1 | 2.8.5 | обновление |
| [androidx.test.espresso:espresso-core](https://dl.google.com/dl/android/maven2/androidx/test/espresso/espresso-core/maven-metadata.xml) | 3.7.0 | 3.7.0 | совпадает |
| [androidx.test.ext:junit](https://dl.google.com/dl/android/maven2/androidx/test/ext/junit/maven-metadata.xml) | 1.3.0 | 1.3.0 | совпадает |
| [androidx.test:runner](https://dl.google.com/dl/android/maven2/androidx/test/runner/maven-metadata.xml) | 1.7.0 | 1.7.0 | совпадает |
| [com.android.tools.build:gradle](https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/maven-metadata.xml) | 9.4.0 | 9.5.3 | обновление |
| [com.google.devtools.ksp:symbol-processing-gradle-plugin](https://repo.maven.apache.org/maven2/com/google/devtools/ksp/symbol-processing-gradle-plugin/maven-metadata.xml) | 2.3.6 | 2.3.15 | обновление |
| [com.google.mlkit:barcode-scanning](https://dl.google.com/dl/android/maven2/com/google/mlkit/barcode-scanning/maven-metadata.xml) | 17.3.0 | 17.3.0 | совпадает |
| [com.google.zxing:core](https://repo.maven.apache.org/maven2/com/google/zxing/core/maven-metadata.xml) | 3.5.3 | 3.5.4 | обновление |
| [cz.adaptech.tesseract4android:tesseract4android](https://jitpack.io/cz/adaptech/tesseract4android/tesseract4android/maven-metadata.xml) | 4.9.0 | 4.9.0 | совпадает |
| [junit:junit](https://repo.maven.apache.org/maven2/junit/junit/maven-metadata.xml) | 4.13.2 | 4.13.2 | совпадает |
| [org.jetbrains.kotlin:compose-compiler-gradle-plugin](https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/compose-compiler-gradle-plugin/maven-metadata.xml) | 2.2.21 | 2.5.0 | обновление |

## Порядок проверки перед выпуском

1. Из корня проекта выполнить `python -X utf8 scripts/ci/check_library_versions.py` на Python 3.11+. Шаг требует сети. Сохранить результат с датой проверки, ошибки реестров перепроверить вручную. Не считать пропуск подтверждением актуальности.
2. Для доступных обновлений через find-docs сверить официальные заметки, требования к SDK и совместимость инструментов. Проверить [Room](https://developer.android.com/jetpack/androidx/releases/room), [Core](https://developer.android.com/jetpack/androidx/releases/core), [Activity](https://developer.android.com/jetpack/androidx/releases/activity), [ML Kit](https://developers.google.com/ml-kit/vision/barcode-scanning/android).
3. Начать с трёх модулей Room вместе и тестов миграции всех поддерживаемых схем. Отдельно проверить ZXing в тестах. Обновлять Activity и Core с проверкой навигации и камеры. Для Compose BOM повторить визуальные проверки. AGP, Gradle Wrapper, Kotlin Compose и KSP проверять на совместимость в отдельном проходе.
4. Из android выполнить `gradlew.bat --dependency-verification strict :app:dependencies --configuration releaseRuntimeClasspath` и `gradlew.bat --dependency-verification strict :app:lintDebug :app:verifyUnitCoverageBaseline :app:assembleDebug`. Изменения контрольных сумм разбирать отдельно. Повторить тесты Android.
5. Перед релизом отдельно проверить известные уязвимости разрешённых транзитивных зависимостей и нативных компонентов OCR. Данный отчёт не проверяет CVE, новые версии Gradle Wrapper и содержимое нативных библиотек. Сравнение версий выполняется до изменения зависимостей.

## Изменения в 0.67

| Модуль | Было | Стало | Сравнение с исходной ведомостью |
|---|---|---|---|
| androidx.activity:activity-compose | 1.11.0 | 1.13.0 | совпадает |
| androidx.compose:compose-bom | 2025.11.01 | 2026.09.00 | ограничение SDK 37.0 |
| androidx.core:core-ktx | 1.17.0 | 1.19.1 | совпадает |
| androidx.room:room-compiler | 2.8.1 | 2.8.5 | совпадает |
| androidx.room:room-ktx | 2.8.1 | 2.8.5 | совпадает |
| androidx.room:room-runtime | 2.8.1 | 2.8.5 | совпадает |
| com.android.tools.build:gradle | 9.4.0 | 9.5.3 | совпадает |
| com.google.devtools.ksp:symbol-processing-gradle-plugin | 2.3.6 | 2.3.15 | совпадает |
| com.google.zxing:core | 3.5.3 | 3.5.4 | совпадает |
| org.jetbrains.kotlin:compose-compiler-gradle-plugin | 2.2.21 | 2.5.0 | совпадает |

Все 16 записей проверены по сохранённой ведомости 12 декабря. Девять обновлённых и шесть ранее актуальных версий совпадают с ней. Для Compose BOM 2026.12.00 компоненты UI и Foundation 1.13.1 потребовали compileSdk 37.1. Используем BOM 2026.09.00 с UI 1.12.1 на SDK 37.0. Повторить проверку актуального BOM после установки платформы 37.1 и сверки окружения CI. minSdk 26 и targetSdk 37 не менялись.

Gradle Wrapper 9.8.2 сохранён. Проверены [требования AGP 9.5](https://developer.android.com/build/releases/agp-9-5-0-release-notes). При сравнении XML все 949 прежних SHA-256 сохранены. 344 новых сверены с файлами кеша Gradle. Такая сверка подтверждает соответствие локальным артефактам, независимая проверка происхождения и аудит известных уязвимостей выполняются отдельно.

## Проверка известных уязвимостей · 12 декабря 2026

По результату разрешения Gradle `releaseRuntimeClasspath` проверены 139 уникальных координат Maven, включая транзитивные зависимости и BOM. В [OSV](https://osv.dev/) через `POST /v1/querybatch` отправлены только публичные имена group:artifact и версии. Получено 139 результатов без совпадений и продолжения выдачи. Для повторной проверки после изменения сборки заново выгрузить список из Gradle, сверить число ответов, обработать все страницы и разобрать каждое совпадение до выпуска.

Проверка по координатам не охватывает сборочные плагины, тестовые зависимости и содержимое нативных файлов внутри AAR. В APK обнаружены libandroidx.graphics.path.so, libbarhopper_v3.so, libjpeg.so, libleptonica.so, libpngx.so и libtesseract.so. Для них требуется отдельная сверка происхождения и версий.

<details>
<summary>Проверенные координаты Maven</summary>

```text
androidx.activity:activity-compose:1.13.0
androidx.activity:activity-ktx:1.13.0
androidx.activity:activity:1.13.0
androidx.annotation:annotation-experimental:1.5.0
androidx.annotation:annotation-jvm:1.10.0
androidx.annotation:annotation:1.10.0
androidx.appcompat:appcompat-resources:1.6.1
androidx.appcompat:appcompat:1.6.1
androidx.arch.core:core-common:2.2.0
androidx.arch.core:core-runtime:2.2.0
androidx.autofill:autofill:1.0.0
androidx.collection:collection-jvm:1.5.0
androidx.collection:collection-ktx:1.5.0
androidx.collection:collection:1.5.0
androidx.compose.animation:animation-android:1.12.1
androidx.compose.animation:animation-core-android:1.12.1
androidx.compose.animation:animation-core:1.12.1
androidx.compose.animation:animation:1.12.1
androidx.compose.foundation:foundation-android:1.12.1
androidx.compose.foundation:foundation-layout-android:1.12.1
androidx.compose.foundation:foundation-layout:1.12.1
androidx.compose.foundation:foundation:1.12.1
androidx.compose.material3:material3-android:1.4.0
androidx.compose.material3:material3:1.4.0
androidx.compose.material:material-ripple-android:1.12.1
androidx.compose.material:material-ripple:1.12.1
androidx.compose.runtime:runtime-android:1.12.1
androidx.compose.runtime:runtime-annotation-android:1.12.1
androidx.compose.runtime:runtime-annotation:1.12.1
androidx.compose.runtime:runtime-retain-android:1.12.1
androidx.compose.runtime:runtime-retain:1.12.1
androidx.compose.runtime:runtime-saveable-android:1.12.1
androidx.compose.runtime:runtime-saveable:1.12.1
androidx.compose.runtime:runtime:1.12.1
androidx.compose.ui:ui-android:1.12.1
androidx.compose.ui:ui-geometry-android:1.12.1
androidx.compose.ui:ui-geometry:1.12.1
androidx.compose.ui:ui-graphics-android:1.12.1
androidx.compose.ui:ui-graphics:1.12.1
androidx.compose.ui:ui-text-android:1.12.1
androidx.compose.ui:ui-text:1.12.1
androidx.compose.ui:ui-unit-android:1.12.1
androidx.compose.ui:ui-unit:1.12.1
androidx.compose.ui:ui-util-android:1.12.1
androidx.compose.ui:ui-util:1.12.1
androidx.compose.ui:ui:1.12.1
androidx.compose:compose-bom:2026.09.00
androidx.concurrent:concurrent-futures:1.1.0
androidx.core:core-ktx:1.19.1
androidx.core:core-viewtree:1.0.0
androidx.core:core:1.19.1
androidx.cursoradapter:cursoradapter:1.0.0
androidx.customview:customview-poolingcontainer:1.0.0
androidx.customview:customview:1.0.0
androidx.drawerlayout:drawerlayout:1.0.0
androidx.emoji2:emoji2-views-helper:1.4.0
androidx.emoji2:emoji2:1.4.0
androidx.exifinterface:exifinterface:1.4.2
androidx.fragment:fragment:1.3.6
androidx.graphics:graphics-path:1.0.1
androidx.interpolator:interpolator:1.0.0
androidx.lifecycle:lifecycle-common-java8:2.10.0
androidx.lifecycle:lifecycle-common-jvm:2.10.0
androidx.lifecycle:lifecycle-common:2.10.0
androidx.lifecycle:lifecycle-livedata-core-ktx:2.10.0
androidx.lifecycle:lifecycle-livedata-core:2.10.0
androidx.lifecycle:lifecycle-livedata:2.10.0
androidx.lifecycle:lifecycle-process:2.10.0
androidx.lifecycle:lifecycle-runtime-android:2.10.0
androidx.lifecycle:lifecycle-runtime-compose-android:2.10.0
androidx.lifecycle:lifecycle-runtime-compose:2.10.0
androidx.lifecycle:lifecycle-runtime-ktx-android:2.10.0
androidx.lifecycle:lifecycle-runtime-ktx:2.10.0
androidx.lifecycle:lifecycle-runtime:2.10.0
androidx.lifecycle:lifecycle-viewmodel-android:2.10.0
androidx.lifecycle:lifecycle-viewmodel-ktx:2.10.0
androidx.lifecycle:lifecycle-viewmodel-savedstate-android:2.10.0
androidx.lifecycle:lifecycle-viewmodel-savedstate:2.10.0
androidx.lifecycle:lifecycle-viewmodel:2.10.0
androidx.loader:loader:1.0.0
androidx.navigationevent:navigationevent-android:1.0.0
androidx.navigationevent:navigationevent-compose-android:1.0.0
androidx.navigationevent:navigationevent-compose:1.0.0
androidx.navigationevent:navigationevent:1.0.0
androidx.profileinstaller:profileinstaller:1.4.0
androidx.resourceinspection:resourceinspection-annotation:1.0.1
androidx.room:room-common-jvm:2.8.5
androidx.room:room-common:2.8.5
androidx.room:room-ktx:2.8.5
androidx.room:room-runtime-android:2.8.5
androidx.room:room-runtime:2.8.5
androidx.savedstate:savedstate-android:1.4.0
androidx.savedstate:savedstate-compose-android:1.4.0
androidx.savedstate:savedstate-compose:1.4.0
androidx.savedstate:savedstate-ktx:1.4.0
androidx.savedstate:savedstate:1.4.0
androidx.sqlite:sqlite-android:2.6.2
androidx.sqlite:sqlite-framework-android:2.6.2
androidx.sqlite:sqlite-framework:2.6.2
androidx.sqlite:sqlite:2.6.2
androidx.startup:startup-runtime:1.1.1
androidx.tracing:tracing:1.2.0
androidx.vectordrawable:vectordrawable-animated:1.1.0
androidx.vectordrawable:vectordrawable:1.1.0
androidx.versionedparcelable:versionedparcelable:1.1.1
androidx.viewpager:viewpager:1.0.0
androidx.window:window-core-android:1.5.0
androidx.window:window-core:1.5.0
androidx.window:window:1.5.0
com.google.android.datatransport:transport-api:2.2.1
com.google.android.datatransport:transport-backend-cct:2.3.3
com.google.android.datatransport:transport-runtime:2.2.6
com.google.android.gms:play-services-base:18.5.0
com.google.android.gms:play-services-basement:18.4.0
com.google.android.gms:play-services-mlkit-barcode-scanning:18.3.1
com.google.android.gms:play-services-tasks:18.2.0
com.google.android.odml:image:1.0.0-beta1
com.google.firebase:firebase-annotations:16.0.0
com.google.firebase:firebase-components:16.1.0
com.google.firebase:firebase-encoders-json:17.1.0
com.google.firebase:firebase-encoders:16.1.0
com.google.guava:listenablefuture:1.0
com.google.mlkit:barcode-scanning-common:17.0.0
com.google.mlkit:barcode-scanning:17.3.0
com.google.mlkit:common:18.11.0
com.google.mlkit:vision-common:17.3.0
com.google.mlkit:vision-interfaces:16.3.0
cz.adaptech.tesseract4android:tesseract4android:4.9.0
javax.inject:javax.inject:1
org.jetbrains.kotlin:kotlin-stdlib:2.5.0
org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0
org.jetbrains.kotlinx:kotlinx-coroutines-bom:1.9.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.9.0
org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0
org.jetbrains.kotlinx:kotlinx-serialization-bom:1.7.3
org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.7.3
org.jetbrains.kotlinx:kotlinx-serialization-core:1.7.3
org.jetbrains:annotations:23.0.0
org.jspecify:jspecify:1.0.0
```

</details>

### Нативный OCR · замечание перед выпуском

В обоих ARM-вариантах релизного APK файл libpngx.so побайтно совпал с файлом из Tesseract4Android 4.9.0. В библиотеке указана версия libpng 1.6.48. Она входит в диапазон [CVE-2025-64720](https://nvd.nist.gov/vuln/detail/CVE-2025-64720). Исправление этой конкретной ошибки вышло в 1.6.51. Наличие перенесённого исправления в составе AAR не установлено.

В LabelRecognizer.kt приложение передаёт распознавателю Android Bitmap. По байткоду AAR далее вызываются ReadFile.readBitmap и nativeReadBitmap. По этому пути обработка внешнего PNG уязвимой функцией не подтверждена. Проверка не доказывает отсутствие других путей вызова.

Перед выпуском проверить сборку OCR с актуальной исправленной libpng либо подтверждение переноса исправлений от поставщика. Повторить проверку содержимого APK для обеих ARM-архитектур, тесты распознавания на русском и английском языках и проверку камеры на телефоне. Не подменять отдельный бинарный файл без проверки совместимости.

### Источники файлов в ARM APK

Проверка 12 декабря выявила 12 совпадений из 12 при побайтном сравнении файлов APK с AAR из разрешённого Gradle графа. Для каждой строки проверены arm64-v8a и armeabi-v7a.

| AAR | Файлы |
|---|---|
| androidx.graphics:graphics-path:1.0.1 | libandroidx.graphics.path.so |
| com.google.mlkit:barcode-scanning:17.3.0 | libbarhopper_v3.so |
| cz.adaptech.tesseract4android:tesseract4android:4.9.0 | libjpeg.so, libleptonica.so, libpngx.so, libtesseract.so |

Версия AAR указывает поставщика и сборку. Для части компонентов, в частности libjpeg и Leptonica, точную версию исходников пока подтвердить не удалось.

### Уточнение после обновления ExifInterface

[Инструкция по ручному обновлению](manual-library-update-0.67.md). Прямых зависимостей с фиксированной версией и плагинов теперь 17. AndroidX ExifInterface 1.4.2 заменил транзитивный 1.0.0 и используется вместо android.media.ExifInterface. Из 139 разрешённых координат изменилась только эта. Повторная сверка OSV не дала совпадений. В Gradle сохранены все 1293 прежние суммы и добавлены две для ExifInterface.

Остались три предупреждения lint. Для Compose требуется новая платформа. Поддержка x86_64 в релизе не входит в выбранную поставку ARM. В ProfileStore синхронный commit проверяется на успех, а предлагаемое расширение edit не возвращает признак успеха. Для черновика применён KTX. Подавления предупреждений не добавлены.

Скрипт native_versions.py нашёл в обеих архитектурах одинаковые маркеры libjpeg 9f от 14 января 2024 года, Tesseract 5.5.1, libpng 1.6.48 и сборки Blaze 2024.07.30-1. Маркер Blaze не равнозначен версии Barhopper. Версии Leptonica и исходников libandroidx.graphics.path.so по маркерам не установлены. Родительский архив Graphics Path 1.0.1 подтверждён. Для уточнения нужен список компонентов от поставщика. Вывод скрипта не подтверждает наличие или отсутствие перенесённых исправлений.

## Контрольная проверка 0.73 · 22 декабря 2026

В локальном APK 0.73 (8) обе ARM-архитектуры содержат libpng 1.6.59 и Tesseract 5.5.1. Тестовый APK также проверен для x86 и x86_64. У прежнего APK с 1.6.48 проверка отклоняет все четыре архитектуры. SHA-256 повторной упаковки из тех же ELF совпал. Полный цикл компиляции с нуля повторно не запускался. [Происхождение и инструкция](native-ocr-0.73.md) и [сравнение на Redmi и эмуляторе](ocr-device-findings.md). ZXing Core обновлён до 3.6.0.
