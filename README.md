<p align="center">
  <img src="assets/hero.png" alt="Говорун для Android" width="100%">
</p>

## Что умеет Говорун 2

- **Диктовка на Android.** Обновили модель распознавания до GigaAM v4. Говорун лучше распознаёт русский и английский. Текст может появляться по ходу диктовки или после подтверждения.
- **Свой словарь.** Имена, термины и замены. Новые слова можно добавлять голосом.
- **Статистика.** Сколько слов надиктовано и сколько времени заняла диктовка. На Android отдельно видны показатели набора и свайпа.
- **Доступность.** Отдельные озвучиваемые действия для экранного диктора.
- **Recognition API для разработчиков.** Другие Android-приложения — заметки, планеры, дневники — могут распознавать речь через Говорун, без своей модели и интернета.

### Клавиатура Говоруна на Android

С клавиатурой Говоруна можно диктовать и сразу править текст или улучшать его нейросетью.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/android-keyboard/keyboard-voice-dark.png">
  <img src="assets/android-keyboard/keyboard-voice-light.png" width="100%" alt="Три экрана Говоруна на Android. Клавиатура для диктовки и правки, компактная панель и график за неделю с демонстрационными данными.">
</picture>

- **Компактная панель.** Клавиатуру можно свернуть до одной строки, чтобы освободить место для текста.
- **Набор и жесты.** Свайп на русском и английском, подсказки, автокоррекция и жесты для редактирования.
- **Внешний вид.** Светлая и тёмная темы, динамические цвета Android, настройки высоты клавиатуры и шрифта.

Для клавиатуры Говоруна специальные возможности не нужны.

Со своей клавиатурой можно диктовать в режиме совместимости через плавающую кнопку Говоруна (нужно включить специальные возможности Android).

Для свайпа используются FUTO Swipe, ExecuTorch и декодер Говоруна на Rust.

## Скачать

**Android**

- **[APK на GitHub](https://github.com/amidexe/govorun-lite/releases?q=Android&expanded=true).** Для Android 12 и новее, ARM64.
- **Obtainium.** Добавьте репозиторий `https://github.com/amidexe/govorun-lite` с настройками по умолчанию. Obtainium выберет выпуски с APK.

Контрольные суммы файлов — в `SHA256SUMS` каждого релиза.

[Ограниченные настройки Android](https://support.google.com/android/answer/12623953?hl=ru)

## Для разработчиков

### Recognition API

Приложения Android могут распознавать речь через Говорун. После разрешения пользователя они передают запись или PCM-поток и получают текст. Распознавание выполняется на устройстве. [Описание интерфейса (AIDL)](android/app/src/main/aidl/com/govorun/api/v1)

### Как устроен код

| Папка | Что внутри |
| --- | --- |
| [shared/core](shared/core) | Общая логика на Rust |
| [shared/jvm-bridge](shared/jvm-bridge) | Связь ядра с Android |
| [shared/schema](shared/schema) | Типы данных, сгенерированные из ядра |
| [android/app](android/app), [android/product-ui](android/product-ui) | Приложение для Android |
| [android/embedded-keyboard](android/embedded-keyboard) | Клавиатура Говоруна и декодер свайпа |

В Android-версии с клавиатурой речь распознаёт GigaAM v4. Границы речи определяет Silero VAD.

### Сборка из исходников

Модели и библиотеки скачиваются при подготовке, их контрольные суммы
проверяются. Свою сборку подписывайте своим ключом.

**Android.** Для сборки нужны JDK 17, Android SDK 37.1, NDK 28.2.13676358, Rust, Python 3.11 или новее, Bash и curl. Укажите путь к SDK в `ANDROID_HOME`. Gradle собирает приложение с клавиатурой и Rust-декодером. Словари набора и свайпа (17 файлов, ~88 МБ) скачиваются скриптом и упаковываются в APK.

```bash
rustup target add aarch64-linux-android
cd android
./scripts/download-sherpa-onnx.sh
./scripts/download-model.sh
./scripts/download-keyboard-data.sh
./scripts/download-runtime-assets.sh
./gradlew :app:assembleDebug
```

Готовый APK: `android/app/build/outputs/apk/debug/app-debug.apk`. Отладочная
сборка ставится рядом с обычной и не заменяет её.

Типы для Kotlin и TypeScript создаёт [генератор](shared/scripts/generate-boundary-models.py).

## Лицензии

Основной код Говоруна — [MIT](LICENSE). Код встроенной [клавиатуры Android](android/embedded-keyboard/LICENSE) и [декодера свайпа](android/embedded-keyboard/swipe/native/LICENSE) — GPL-3.0-only.

При распространении Android-сборки с клавиатурой действуют условия GPLv3, включая предоставление соответствующих исходников.

**Словари клавиатуры** подготовлены проектом «Говорун» на основе открытых источников. Авторы исходных данных, лицензии и наши доработки описаны в уведомлениях о [русских подсказках](android/embedded-keyboard/src/main/assets/licenses/russian-suggestions/NOTICE.txt), [русском свайпе](android/embedded-keyboard/swipe/dictionary-attribution.txt) и [английских подсказках](android/embedded-keyboard/src/main/assets/licenses/english-suggestions/NOTICE.txt).

**Модель свайпа для русского и английского.** Powered by FUTO Swipe technology. [Условия использования весов](android/embedded-keyboard/src/main/assets/licenses/swipe-ru/FUTO-model-LICENSE.txt).

Уведомления о сторонних библиотеках:
[Android](android/app/src/main/assets/third_party_licenses.txt).

### Благодарности

Говорун построен на работе замечательных открытых проектов. Спасибо их авторам:

- [GigaAM](https://github.com/salute-developers/GigaAM) — распознавание речи;
- [Silero VAD](https://github.com/snakers4/silero-vad) — определение речи и пауз;
- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) — обработка речи на Android.

Отдельное спасибо [amidexe](https://github.com/amidexe) — автору оригинального
«Говоруна»: этот проект основан на его коде ([govorun-lite](https://github.com/amidexe/govorun-lite)).
