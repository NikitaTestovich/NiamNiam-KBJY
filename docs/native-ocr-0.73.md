# Локальная сборка распознавания для 0.73

Для обычной сборки нужен только файл [tesseract4android-4.9.0-png1.6.59.aar](../android/app/libs/tesseract4android-4.9.0-png1.6.59.aar). Gradle сверяет SHA-256 `ed4d86cb0e4bb784f7678d5b76b0759ab9ae67a97079ec7f8fbe83a5b202c6e2`. Отсутствие файла или несовпадение блокирует сборку. Обновление версии обёртки в каталоге зависимостей потребует повторной проверки.

## Происхождение

| Вход | Фиксированная версия |
|---|---|
| Tesseract4Android, исходники C++ и JNI | adaptech-cz/Tesseract4Android 4.9.0, `15c534717b1cb58261b58d4e4c1200c7f81f668c` |
| Tesseract, Leptonica, libjpeg | 5.5.1, 1.85.0, 9f из дерева обёртки |
| libpng | pnggroup/libpng v1.6.59, `cd952f49f95bb27154ae77dbb103032d95f6e580` |
| Исходный AAR | cz.adaptech.tesseract4android:tesseract4android:4.9.0, SHA-256 `bce5d6413a1a5ae3d7240033fbbc851ba3217d0a08d9769400e17a077f42cb2a` |
| Среда | Windows x64, Android NDK 27.2.12479018, CMake 3.22.1, Ninja из SDK, PowerShell 7, Git, tar и Python 3 |

Исходный AAR содержит libpng 1.6.48. [Авторы libpng](https://www.libpng.org/pub/png/libpng.html) указывают, что в 1.6.59 исправлена CVE-2026-46675. Перед следующим обновлением снова проверить бюллетени. Маркер версии сам по себе не подтверждает отсутствие уязвимостей.

## Повторная сборка

1. Разместить локальные копии репозиториев с указанными коммитами в `.android/073/native/wrapper` и `.android/073/native/png`. Подготовить исходный AAR из проверенного кэша Gradle. Указать Android SDK в `ANDROID_HOME`.
2. В корне выполнить в PowerShell команду ниже. Скрипт работает без сети, создаёт новый каталог `rebuild-*` и не заменяет файл приложения.

```powershell
$aar = Get-ChildItem "$HOME/.gradle/caches/modules-2/files-2.1/cz.adaptech.tesseract4android/tesseract4android/4.9.0" -Filter *.aar -Recurse
./scripts/build_ocr.ps1 -UpstreamAar $aar.FullName -Jobs 8
```

3. Git archive берёт исходники из зафиксированных коммитов. Для libpng сохраняется CMakeLists.txt обёртки и используется pnglibconf.h.prebuilt новой версии. Для каждой архитектуры CMake собирает Release с android-21 и ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON. Скрипт [pack_ocr.py](../scripts/ci/pack_ocr.py) сохраняет содержимое AAR за исключением каталога jni, очищает символы через llvm-strip, проверяет ELF и версию libpng, добавляет 16 новых библиотек.
4. Сравнить SHA-256 и содержимое архивов. При расхождении проверить пути компиляции, инструменты, классы, состав JNI и отдельные ELF до замены контрольной суммы. Новый хеш автоматически не принимается. Лицензия libpng берётся из файла LICENSE выбранного тега.
5. В android запустить `./gradlew.bat :app:assembleRelease :app:assembleDebug :app:verifyUnitCoverageBaseline :app:lintDebug --dependency-verification strict`. Из корня выполнить `python scripts/ci/native_versions.py` с путём к каждому APK. В release ожидаются arm64-v8a и armeabi-v7a, в debug также x86 и x86_64. Проверить zipalign с параметрами `-c -P 16 4`, идентификатор и код версии через verify_release_apk.py.
6. На NiamNiamTest проверить LabelRecognizerTest, BarcodeTest и ThirdPartyNoticesTest. Для сравнения двух сборок запустить PackagingCorpusTest на одинаковом наборе фото в отдельном пакете regression073. Сверить имена файлов, значения, основания и предупреждения. Время оценивать отдельно при сопоставимой нагрузке.
