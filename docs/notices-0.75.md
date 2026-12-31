# Источники и лицензии · проверка 0.75 (9)

Сверены состав встроенных JSON, модели, нативные библиотеки, дерево releaseRuntimeClasspath, метаданные POM, уведомления из локальных JAR и AAR и файлы QA APK. Ниже перечислены все пункты экрана. Это проверка содержимого сборки.

## Пункты экрана

| Документ | Решение | Основание |
|---|---|---|
| Об источниках и компонентах | Оставить и обновить | В одном месте перечислены данные, алгоритмы и поставщики. Исправлены версии и ссылки, уточнён состав рецептов и библиотек. |
| Apache License 2.0 | Оставить | Используют AndroidX, Kotlin, ZXing, Tesseract и другие компоненты. [Оригинал Apache](https://www.apache.org/licenses/LICENSE-2.0). |
| Leptonica 1.85.0 | Оставить | В нативной сборке распознавания присутствует libleptonica.so. Сохранено собственное уведомление Leptonica. |
| libjpeg 9f | Оставить | В сборке есть libjpeg.so. Сохранены текст IJG и упоминание Independent JPEG Group в обзоре. |
| libpng 1.6.59 | Оставить | Фактическая версия в локально пересобранном AAR, в APK присутствует libpngx.so. [Происхождение и хеш](native-ocr-0.73.md). |
| libyuv · BSD-3-Clause | Добавить отдельную строку | POM Camera Core 1.7.0 прямо указывает включение libyuv. [Описание Camera Core в AndroidX](https://android.googlesource.com/platform/frameworks/support.git/%2B/HEAD/camera/camera-core/build.gradle). Текст скопирован из уведомления libyuv в barcode-scanning 17.3.0. Он также остаётся в исходном наборе Google SDK. |
| Лицензии компонентов Google SDK | Оставить | Из 15 AAR с реестром уведомлений получена 471 запись. В существующем документе найдены все 49 различных текстов после нормализации переводов строк и все названия компонентов. |
| Checker Framework 3.43.0 · MIT | Добавить | Точный текст META-INF/LICENSE.txt из checker-qual 3.43.0. Общая лицензия Apache его не заменяет. |
| Jakarta Inject 2.0.1 · NOTICE | Добавить | META-INF/NOTICE.md из jakarta.inject-api 2.0.1 доступен в интерфейсе. Сам модуль использует Apache 2.0. |

## Состав обзора

| Источник или компонент | Что проверено |
|---|---|
| USDA FoodData Central и FNDDS 2021–2023 | 5 431 запись и 55 ингредиентов. Для сухой гречки использована одна запись [USDA Standard Reference 28](https://www.ars.usda.gov/northeast-area/beltsville-md-bhnrc/beltsville-human-nutrition-research-center/methods-and-application-of-food-composition-laboratory/mafcl-site-pages/sr11-sr28) под номером 20009. 75 базовых позиций ссылаются на эти источники. Русские переводы указаны отдельно. Добавлены ссылка на таблицу ингредиентов и [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/). [Пояснение USDA о данных](https://fdc.nal.usda.gov/api-guide/). |
| Расчётные блюда NiamNiam | 1 157 блюд с массой смеси и 9 с выходом после приготовления. Для всех блюд используются только USDA FNDDS и FNDDS ingredients. [Методика и скрытая карточка](../data/CATALOG-SOURCES.md). |
| Open Food Facts, ODbL и DbCL | Не возвращать в список для этой поставки. Данных прежней базы во встроенной выборке нет. |
| ZXing Core 3.6.0 | Оставить. Модуль есть в релизном дереве зависимостей. |
| Tesseract4Android 4.9.0, Tesseract 5.5.1, tessdata_fast 4.1.0 | Оставить. AAR проверяется по SHA-256, в APK только eng и rus. |
| ML Kit Barcode Scanning 17.3.0, Barcode Scanning Common, ML Kit Common, Vision Common и Interfaces, Play services ML Kit | Оставить условия [ML Kit](https://developers.google.com/ml-kit/terms) и пояснение о возможной телеметрии. |
| Play services Base, Basement, Tasks и ODML Image | Оставить ссылку на [условия Android SDK](https://developer.android.com/studio/terms.html) согласно POM. |
| AndroidX и CameraX 1.7.0 | Оставить. В обзоре явно указаны также WorkManager, ExifInterface, Lifecycle, Media3 и SQLite. Для Camera Core дополнительно учтён libyuv. |
| Kotlin и JetBrains | Исправлены Kotlin Stdlib 2.2.21 → 2.5.0 и Coroutines 1.8.1 → 1.9.0. Добавлен AtomicFU 0.28.0. Подтверждены Annotations 23.0.0 и Serialization Core 1.7.3. |
| Google DataTransport и Firebase | Версии API 2.2.1, CCT 2.3.3, Runtime 2.2.6, Annotations 16.0.0, Components и Encoders 16.1.0, Encoders JSON 17.1.0 совпали. |
| Guava | Удалено устаревшее указание ListenableFuture 1.0. Реализация поставляется в Guava 33.3.1-android. Также есть FailureAccess 1.0.2. Отдельный модуль listenablefuture имеет версию-заглушку 9999.0-empty-to-avoid-conflict-with-guava. |
| Внедрение зависимостей и аннотации | Оставлены javax.inject 1 и JSpecify 1.0.0. Добавлены Dagger 2.59, Jakarta Inject 2.0.1, Auto Value Annotations 1.6.3, Error Prone Annotations 2.28.0, J2ObjC Annotations 3.0.0, JSR 305 3.0.2 и checker-qual 3.43.0. |

## Повторная проверка перед выпуском

Получить дерево командой `gradlew.bat :app:dependencies --configuration releaseRuntimeClasspath --offline --dependency-verification strict`. Если поменялись версии, проверить POM и встроенные уведомления заново. Сверить файлы assets/licenses и ресурсы каталога с подписанным APK. Тестовые библиотеки, плагины сборки и инструменты подготовки каталога не включены в перечень исполняемых компонентов приложения.
