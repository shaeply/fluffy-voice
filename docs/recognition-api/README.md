# Recognition API — распознавание речи для сторонних приложений

Оффлайн-API «Говоруна»: стороннее приложение передаёт PCM-звук по Binder и получает
распознанный текст. Всё распознавание выполняется на устройстве (GigaAM RNN-T,
ONNX Runtime), аудио не сохраняется и никуда не отправляется. Приложению «Говорун»
для работы этого API не нужен интернет.

- Протокол: AIDL, пакет `com.govorun.api.v1`, текущая версия протокола — **2**.
- AIDL-файлы: [aidl/](aidl/) — скопируйте их в свой проект (пакет менять нельзя).
- Рабочий пример клиента: [SampleClient.kt](SampleClient.kt).

## Содержание

1. [Подключение](#подключение)
2. [Авторизация](#авторизация)
3. [Возможности и версия протокола](#возможности-и-версия-протокола)
4. [Аудио](#аудио)
5. [Разовое распознавание: recognize / recognizeTimed](#разовое-распознавание)
6. [Прогресс: recognizeWithProgress](#прогресс)
7. [Состояние движка: getEngineStatus](#состояние-движка)
8. [Потоковое распознавание: recognizeContinuous](#потоковое-распознавание)
9. [Отмена и жизненный цикл](#отмена-и-жизненный-цикл)
10. [Кнопка громкости на экране блокировки (SCOPE_VOLUME_KEY)](#кнопка-громкости)
11. [Коды ошибок](#коды-ошибок)
12. [Ограничения и лимиты](#ограничения-и-лимиты)
13. [История версий протокола](#история-версий)

## Подключение

```kotlin
val intent = Intent(RecognitionApi.SERVICE_ACTION).setPackage("com.govorun.lite")
val binder = context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
// в onServiceConnected:
val service = IRecognitionService.Stub.asInterface(binder)
val version = service.protocolVersion          // 2
if (version < RecognitionApi.PROTOCOL_VERSION) {
    // старая версия «Говоруна»: новые методы могут отсутствовать,
    // работайте через getProtocolVersion и возможности (getCapabilities)
}
```

Привязка работает только к action `com.govorun.api.RECOGNITION_SERVICE` у пакета
`com.govorun.lite` (debug-сборка: `com.govorun.lite.debug`). Запускать сервис через
`startService` бессмысленно: API bind-only, «Говорун» сам останавливает такие вызовы.

## Авторизация

Перед первым `recognize*` пользователь должен явно разрешить вашему приложению
распознавание в «Говоруне»:

```kotlin
when (service.getAuthorizationStatus(context.packageName)) {
    RecognitionApi.AUTHORIZATION_GRANTED -> startSession()
    RecognitionApi.AUTHORIZATION_REQUIRED -> {
        // вернёт PendingIntent активити-диалога «Разрешить распознавание?»;
        // запустите его через activity.launchIntentSenderRequest(...)
        val pending = service.createAuthorizationRequest(context.packageName)
    }
}
```

`createAuthorizationRequest` бросает `SecurityException`, если `clientPackage` не
совпадает с UID вызывающего процесса. Неавторизованный вызов `recognize*` возвращает
`ERROR_UNAUTHORIZED` и не расходует сессию.

## Возможности и версия протокола

```kotlin
val caps = service.capabilities
val canTimed = caps and RecognitionApi.CAPABILITY_WORD_TIMESTAMPS != 0
```

| Флаг | Значение |
|---|---|
| `CAPABILITY_CONTINUOUS_PROFILES` | `recognizeContinuousWithProfile`, профили `TASK_FLOW` / `FILE` |
| `CAPABILITY_PRIMARY_APP_PREEMPTION` | сессии сторонних приложений вытесняются диктовкой «Говоруна» |
| `CAPABILITY_LONG_FORM_FILES` | длинные файлы распознаются по частям автоматически |
| `CAPABILITY_WORD_TIMESTAMPS` | метки времени слов (`recognizeTimed`, `CONTINUOUS_FLAG_WORD_TIMESTAMPS`) |
| `CAPABILITY_SHARED_ENGINE` | несколько одновременных сессий делят движок |
| `CAPABILITY_DICTATION_SIGNAL` | поток может «пережить» диктовку «Говоруна» (`CONTINUOUS_FLAG_DICTATION_SIGNAL`) |
| `CAPABILITY_FILE_AUDIO_COVERAGE` | файловый профиль гарантирует покрытие всего аудио |
| `CAPABILITY_FILE_SPEECH_FILTER` | `CONTINUOUS_FLAG_FILE_SPEECH_FILTER` для разреженных записей |
| `CAPABILITY_ENGINE_STATUS` | `getEngineStatus()` (протокол 2) |
| `CAPABILITY_RECOGNITION_PROGRESS` | `recognizeWithProgress` / `recognizeTimedWithProgress` (протокол 2) |

Проверяйте возможности перед использованием новых методов: старая сборка «Говоруна»
не объявит их в `getCapabilities()`.

## Аудио

Только PCM: **16 кГц, mono, 16 bit** (little-endian). Всё остальное —
`ERROR_INVALID_AUDIO`. Звук передаётся через `ParcelFileDescriptor`: приложение
отдаёт чтение своего файла/канала, «Говорун» закрывает дескриптор по завершении
сессии (включая ошибки и отмену).

## Разовое распознавание

`recognize` принимает готовую запись и возвращает весь текст одним `onFinalResult`;
`recognizeTimed` дополнительно отдаёт метки слов в `onFinalResultTimed` — три
параллельных массива (начала, концы, слова), время в миллисекундах от начала записи.
Требует `CAPABILITY_WORD_TIMESTAMPS`.

Файлы длиннее ~30 секунд движок режет по паузам и распознаёт по частям
(`CAPABILITY_LONG_FORM_FILES`) — для клиента это прозрачно: результат всё равно
один финальный callback. Промежуточных гипотез разовое API не присылает.

## Прогресс

Протокол 2. Для длинных записей можно получать, сколько аудио уже скормлено движку:

```kotlin
service.recognizeTimedWithProgress(
    context.packageName, sessionId, pcm, 16_000, 1, 16,
    object : IRecognitionCallback.Stub() { /* onFinalResultTimed / onError */ },
    object : IRecognitionProgressCallback.Stub() {
        override fun onProgress(sessionId: String?, processedMs: Long, totalMs: Long) {
            progressBar.progress = (processedMs * 100 / totalMs.coerceAtLeast(1)).toInt()
        }
    },
)
```

`onProgress` — oneway и best-effort: короткий клип, влезающий в один проход движка,
передаётся целиком, и отдельных отчётов может не быть вовсе. `processedMs`
монотонно растёт и не превышает `totalMs`; `totalMs` оценивается по размеру
дескриптора и постоянен в рамках сессии. Прогресс показывает подачу аудио:
последний инференс после `processedMs == totalMs` может ещё занять несколько секунд.
Требует `CAPABILITY_RECOGNITION_PROGRESS`; у обычных `recognize`/`recognizeTimed`
этого callback нет — можно спокойно передавать один и тот же `IRecognitionCallback`.

## Состояние движка

```kotlin
when (service.engineStatus) {
    RecognitionApi.ENGINE_STATUS_READY -> startSession()
    RecognitionApi.ENGINE_STATUS_LOADING -> retryLater()   // модель распаковывается/грузится
    RecognitionApi.ENGINE_STATUS_UNAVAILABLE -> showWaitingForFirstLaunch()
}
```

Модель встроена в APK и распаковывается при первом запуске «Говоруна», поэтому
`UNAVAILABLE` — временное состояние первого запуска (или сломанная установка).
Проверка не инициализирует движок и ничего не весит; требует
`CAPABILITY_ENGINE_STATUS`. Не заменяет обработку `ERROR_MODEL_UNAVAILABLE`.

## Потоковое распознавание

`recognizeContinuous` читает PCM-поток по мере поступления и присылает готовые
фразы по одной (`onFinalResult` с монотонным `sequence`). Профили:

- `CONTINUOUS_PROFILE_DEFAULT` — паузa фразы берётся из диктовки «Говоруна»;
- `CONTINUOUS_PROFILE_TASK_FLOW` — короткие задачи, быстрые фразы (пауза 0.5 с);
- `CONTINUOUS_PROFILE_FILE` — готовая запись: фразы ждут за живыми потоками.

Метки слов в потоке — флаг `CONTINUOUS_FLAG_WORD_TIMESTAMPS` в параметре `profile`
(`recognizeContinuousWithProfile`), приходят в `onFinalResultTimed`.

Диктовка «Говоруна» (птичка) вытесняет поток: без флага — `ERROR_PREEMPTED`;
с `CONTINUOUS_FLAG_DICTATION_SIGNAL` поток получает `onPrimaryDictation(active, …)`,
аудио диктовки в поток не попадает, сессия остаётся открытой.

Сегментация живого потока работает по VAD: части без речи не транскрибируются,
`onSpeechStateChanged(active)` сообщает о начале и конце речи. Для разреженных
записей (паузы длиннее фраз) полезен файловый профиль с
`CONTINUOUS_FLAG_FILE_SPEECH_FILTER`.

## Отмена и жизненный цикл

- `cancel(clientPackage, sessionId)` останавливает сессию и возвращает
  `ERROR_CANCELED` через callback.
- Закрытие Binder-соединения (смерть клиента) останавливает сессию молча.
- Не открывайте вторую сессию с тем же `sessionId`, пока первая не завершилась:
  `ERROR_BUSY`. При `CAPABILITY_SHARED_ENGINE` параллельные сессии разрешены,
  но живые потоки приоритетнее файлов.
- Один `sessionId` — одна логическая задача; используйте UUID.

## Кнопка громкости

Отдельная интеграция, не связанная с распознаванием: «Говорун» (у него есть
accessibility) может отдавать удержание «громкости−» на заблокированном экране
вашему приложению. Приложение публикует активити с action
`com.govorun.api.VOLUME_KEY_RECORD`, защищённой собственным разрешением
`<packageName>.permission.VOLUME_KEY`; пользователь включает переключатель в
«Говоруне» (`RecognitionApiControl`/«API для приложений»). Активити получает
`EXTRA_VOLUME_KEY_EVENT` со значениями `start`/`stop` и сама пишет звук.
Разрешение `SCOPE_VOLUME_KEY` никогда не выдаётся вместе с распознаванием.

## Коды ошибок

| Код | Значение |
|---|---|
| `ERROR_UNAUTHORIZED` | пользователь не выдал доступ (см. Авторизация) |
| `ERROR_BUSY` | сессия с таким id уже открыта или слот занят без `CAPABILITY_SHARED_ENGINE` |
| `ERROR_MODEL_UNAVAILABLE` | модель ещё не готова (первый запуск) — повторите позже |
| `ERROR_INVALID_AUDIO` | не PCM 16 кГц/mono/16 bit, пустой или повреждённый поток |
| `ERROR_RECOGNITION_FAILED` | речь не распознана или сбой движка |
| `ERROR_UNSUPPORTED_VERSION` | протокол несовместим |
| `ERROR_CANCELED` | отмена (cancel, смерть клиента) |
| `ERROR_LIMIT_EXCEEDED` | запись не удалось обработать безопасно, итог слишком велик |
| `ERROR_PREEMPTED` | поток вытеснен диктовкой «Говоруна» (без `CONTINUOUS_FLAG_DICTATION_SIGNAL`) |

`safeMessage` в `onError` — готовая нечувствительная строка для показа человеку.

## Ограничения и лимиты

- Частота дискретизации фиксирована: 16 кГц mono 16 bit.
- Один проход движка — до 30 с аудио; длиннее — автоматическая нарезка.
- Финальный текст ограничен ~400 000 символов (Binder-лимит one-way callback).
- `MAX_TIMED_RESULT_WORDS` — 10 000 слов в одном timed-результате.
- API не отправляет звук и текст в сеть; единственный источник ошибок `Http` —
  отсутствует: все коды локальные.

## История версий

- **1** — getProtocolVersion, авторизация, recognize, recognizeTimed,
  recognizeContinuous(+WithProfile), recognizeTimed-флаги, getCapabilities, cancel.
- **2** — добавлены `getEngineStatus()`, `recognizeWithProgress`,
  `recognizeTimedWithProgress` и возможности `CAPABILITY_ENGINE_STATUS`,
  `CAPABILITY_RECOGNITION_PROGRESS`. Все методы версии 1 без изменений;
  клиенты v1 продолжают работать.
