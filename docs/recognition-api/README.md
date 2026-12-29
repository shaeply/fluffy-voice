# Recognition API — распознавание речи для сторонних приложений

Оффлайн-API «Fluffy»: стороннее приложение передаёт PCM-звук по Binder и получает
распознанный текст. Всё распознавание выполняется на устройстве (GigaAM RNN-T,
ONNX Runtime), аудио не сохраняется и никуда не отправляется. Приложению «Fluffy»
для работы этого API не нужен интернет.

- Протокол: AIDL, пакет `com.govorun.api.v1`, текущая версия протокола — **3**.
- AIDL-файлы: [aidl/](aidl/) — скопируйте их в свой проект (пакет менять нельзя).
- Рабочий пример клиента: [SampleClient.kt](SampleClient.kt).
- Без AIDL-кодогенератора (Python/Rust/Flutter): [TRANSACTIONS.md](TRANSACTIONS.md) — таблицы транзакций и порядок полей в Parcel.

## Содержание

1. [Подключение](#подключение)
2. [Авторизация](#авторизация)
3. [Возможности и версия протокола](#возможности-и-версия-протокола)
4. [Аудио](#аудио)
5. [Разовое распознавание: recognize / recognizeTimed](#разовое-распознавание)
6. [Аудио с параметрами: recognizeAudio](#аудио-с-параметрами-recognizeaudio)
7. [Прогресс](#прогресс)
8. [Состояние движка: getEngineStatus](#состояние-движка)
9. [Диагностика: getServiceInfo, warmupModel, IPC-бенч](#диагностика-getserviceinfo-warmupmodel-ipc-бенч)
10. [Навигация в Fluffy: deep links](#навигация-в-Fluffy-deep-links)
11. [Потоковое распознавание: recognizeContinuous](#потоковое-распознавание)
12. [Отмена и жизненный цикл](#отмена-и-жизненный-цикл)
13. [Кнопка громкости на экране блокировки (SCOPE_VOLUME_KEY)](#кнопка-громкости)
14. [Коды ошибок](#коды-ошибок)
15. [Ограничения и лимиты](#ограничения-и-лимиты)
16. [Транзакции Parcel (без AIDL-кодогенератора)](#трансакции-parcel)
17. [История версий протокола](#история-версий)

## Подключение

```kotlin
val intent = Intent(RecognitionApi.SERVICE_ACTION).setPackage("app.fluffy.voice")
val binder = context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
// в onServiceConnected:
val service = IRecognitionService.Stub.asInterface(binder)
val version = service.protocolVersion          // 3
if (version < RecognitionApi.PROTOCOL_VERSION) {
    // старая версия «Fluffy»: новые методы могут отсутствовать,
    // работайте через getProtocolVersion и возможности (getCapabilities)
}
```

Привязка работает только к action `com.govorun.api.RECOGNITION_SERVICE` у пакета
`app.fluffy.voice` (debug-сборка: `app.fluffy.voice.debug`). Запускать сервис через
`startService` бессмысленно: API bind-only, «Fluffy» сам останавливает такие вызовы.

## Авторизация

Перед первым `recognize*` пользователь должен явно разрешить вашему приложению
распознавание в «Fluffy»:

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

**Android 14+:** `PendingIntent` диалога запускается из фона — при
запуске через `PendingIntent.getActivities`/`send` может потребоваться
`ActivityOptions.setPendingIntentBackgroundActivityStartMode(
MODE_BACKGROUND_ACTIVITY_START_ALLOWED)`. Если диалог не открывается —
вот это самая частая причина.

**Протокол 3 — без второго клика:** `createAuthorizationRequestWithCallback(pkg, callback)`
возвращает `PendingIntent` диалога **как и в v1** — клинт запускает его
сам из своего UI (background-activity-start безопасно), а
`IAuthCallback` доставляет результат сразу после ответа пользователя:

```kotlin
val pending = service.createAuthorizationRequestWithCallback(context.packageName, object : IAuthCallback.Stub() {
    override fun onAuthResult(nonce: String?, granted: Boolean, code: Int) {
        if (granted) startSession() else showDenied()
    }
})
// запустите диалог так же, как и в v1:
activity.launchIntentSenderRequest(pending.getIntentSender())
```

Коллбэк приходит и при отмене/устаревании запроса — клиент всегда
получает ответ и не просит пользователя повторять действие.
«Fluffy» не открывает диалог сам: запуск из фона (процесса Fluffy)
был бы заблокирован Android 14+ — поэтому запуск всегда со стороны
клиента.

## Возможности и версия протокола

```kotlin
val caps = service.capabilities
val canTimed = caps and RecognitionApi.CAPABILITY_WORD_TIMESTAMPS != 0
```

| Флаг | Значение |
|---|---|
| `CAPABILITY_CONTINUOUS_PROFILES` | `recognizeContinuousWithProfile`, профили `TASK_FLOW` / `FILE` |
| `CAPABILITY_PRIMARY_APP_PREEMPTION` | сессии сторонних приложений вытесняются диктовкой «Fluffy» |
| `CAPABILITY_LONG_FORM_FILES` | длинные файлы распознаются по частям автоматически |
| `CAPABILITY_WORD_TIMESTAMPS` | метки времени слов (`recognizeTimed`, `CONTINUOUS_FLAG_WORD_TIMESTAMPS`) |
| `CAPABILITY_SHARED_ENGINE` | несколько одновременных сессий делят движок |
| `CAPABILITY_DICTATION_SIGNAL` | поток может «пережить» диктовку «Fluffy» (`CONTINUOUS_FLAG_DICTATION_SIGNAL`) |
| `CAPABILITY_FILE_AUDIO_COVERAGE` | файловый профиль гарантирует покрытие всего аудио |
| `CAPABILITY_FILE_SPEECH_FILTER` | `CONTINUOUS_FLAG_FILE_SPEECH_FILTER` для разреженных записей |
| `CAPABILITY_ENGINE_STATUS` | `getEngineStatus()` (протокол 2) |
| `CAPABILITY_RECOGNITION_PROGRESS` | `recognizeWithProgress` / `recognizeTimedWithProgress` (протокол 2) |
| `CAPABILITY_SERVICE_INFO` | `getServiceInfo()` — описание сборки, модели, лимитов (протокол 3) |
| `CAPABILITY_NATIVE_BENCHMARK` | `runIpcPing`, `runSelfBenchmark` (протокол 3) |
| `CAPABILITY_WARMUP` | `warmupModel()` — предзагрузка модели (протокол 3) |
| `CAPABILITY_AUTH_CALLBACK` | `createAuthorizationRequestWithCallback(pkg, callback)` — коллбэк подтверждения (протокол 3) |
| `CAPABILITY_AUDIO_OPTIONS` | `recognizeAudio` / `recognizeAudioTimed` с Bundle параметров (протокол 3) |
| `CAPABILITY_PARTIAL_RESULTS` | `onPartialResult` — промежуточные гипотезы (протокол 3) |

Проверяйте возможности перед использованием новых методов: старая сборка «Fluffy»
не объявит их в `getCapabilities()`.

## Аудио

> Протокол 1+ · Базовый формат

Только PCM: **16 кГц, mono, 16 bit** (little-endian), без заголовка WAV.
Всё остальное — `ERROR_INVALID_AUDIO`. Звук передаётся через
`ParcelFileDescriptor`: приложение отдаёт чтение своего файла/канала,
«Fluffy» закрывает дескриптор по завершении сессии (включая ошибки и
отмену).

### Pipe: нюансы для клиентов

- Для потокового ввода используйте `ParcelFileDescriptor.createPipe()`:
  сторона записи — ваш процесс, сторона чтения — «Fluffy».
  Рекомендуемый буфер при записи — **32 КБ** (16 КБ также допустимо;
  очень маленькие буферы лишь добавляют циклы Binder, но не влияют
  на качество).
- **EOF на чтении — это конец записи, а не ошибка.** Закройте сторону
  записи (`writer.close()`), и «Fluffy» завершит сессию и пришлёт
  финальный коллбэк. Не закрывайте чтение до завершения `recognize*`.
- Binder дублирует дескриптор: после `transact()` клиент может
  закрывать свою копию descriptor'а (особенно для файлов). Свою
  сторону pipe закрывайте только после завершения сессии.
- Точная длительность не требуется: «Fluffy» оценивает размер по
  дескриптору (`statSize`); для pipe — по поданным данным.
- Дескриптор, переданный в `recognize*`, принадлежит сессии: не
  закрывайте его, пока не получите финальную ошибку/результат —
  иначе распознавание остановится на EOF.

## Разовое распознавание: `recognize` / `recognizeTimed`

> Протокол 1+ · `recognizeTimed` требует `CAPABILITY_WORD_TIMESTAMPS`

`recognize` принимает готовую запись и возвращает весь текст одним `onFinalResult`;
`recognizeTimed` дополнительно отдаёт метки слов в `onFinalResultTimed` — три
параллельных массива (начала, концы, слова), время в миллисекундах от начала записи.
Требует `CAPABILITY_WORD_TIMESTAMPS`.

Файлы длиннее ~30 секунд движок режет по паузам и распознаёт по частям
(`CAPABILITY_LONG_FORM_FILES`) — для клиента это прозрачно: результат всё равно
один финальный callback. Промежуточные гипотезы разового API присылаются,
если клиент запросил `CAPABILITY_PARTIAL_RESULTS` (см. `onPartialResult`):
каждый кусок длинного файла приходит в `onPartialResult` до того, как
полный текст придёт в `onFinalResult`. Клипы, влезающие в один проход
движка, partial-результатов не посылают.

## Аудио с параметрами: `recognizeAudio` (v3)

> Протокол 3+ · Требует `CAPABILITY_AUDIO_OPTIONS`

`recognizeAudio` / `recognizeAudioTimed` / `recognizeAudioWithProgress`
принимают аудио параметры и формат в Bundle, чтобы клиент не
преобразовывал звук сам:

| Ключ Bundle | Значение |
|---|---|
| `sampleRateHz` | частота входного PCM (по умолчанию 16 000) |
| `channelCount` | количество каналов (по умолчанию 1; стерео смешивается в моно) |
| `bitsPerSample` | глубина (по умолчанию 16) |
| `mimeType` | `"audio/raw"` или отсутствует — PCM; `"audio/ogg"`, `"audio/mp4"`, `"audio/mpeg"` — контейнер, который «Fluffy» декодирует через MediaCodec сам |
| `timestamps` | эквивалент `recognizeTimed` |
| `vadFilter` | `true` — Silero отсеивает тишину/музыку до прогона модели; остаётся только речь |
| `language` | `"ru"`, `"en"` или `"auto"` — проверяется против `supportedLanguages` из `getServiceInfo()`; unknown значение игнорируется (остаётся дефолт) |

```kotlin
val options = Bundle().apply {
    putInt(RecognitionApi.OPTION_SAMPLE_RATE_HZ, 48_000)
    putInt(RecognitionApi.OPTION_CHANNEL_COUNT, 2)
    putString(RecognitionApi.OPTION_MIME_TYPE, "audio/raw")
    putString(RecognitionApi.OPTION_LANGUAGE, "ru")
}
service.recognizeAudio(packageName, sessionId, pcm, options, callback)
```

Fluffy ресемплит и микширует raw PCM до 16 кГц mono; сжатые форматы
декодирует на устройстве (доступность кодека зависит от прошивки — иначе
`ERROR_UNSUPPORTED_FORMAT`). **Лимиты:** входное raw PCM ограничено ~4×30 с
(`ERROR_LIMIT_EXCEEDED` выше); сжатые форматы не имеют жёсткого лимита
входного размера — они декодируются полностью, а длиннее 30 с после
конвертации распознаются по частям (сегментация) — но это расходует
память, поэтому для длинных файлов лучше raw PCM или потоковый режим.
Требует `CAPABILITY_AUDIO_OPTIONS`.

`vadFilter=true`: «Fluffy» режет аудио Silero и кормит движок только
фрагментами с речью (экономия времени на длинных записях с тишиной/музыкой).
При этом **таймкоды слов (timed-вариант) относятся к отфильтрованному
аудио**, а не к исходному файлу. Если фильтрация не отрезает ничего
(всё — речь) — результат идентичен без фильтра.

## Прогресс: `recognizeWithProgress` (v2)

> Протокол 2+ · Требует `CAPABILITY_RECOGNITION_PROGRESS`

Для длинных записей можно получать, сколько аудио уже скормлено движку:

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

## Состояние движка: `getEngineStatus` (v2)

> Протокол 2+ · Требует `CAPABILITY_ENGINE_STATUS`

```kotlin
when (service.engineStatus) {
    RecognitionApi.ENGINE_STATUS_READY -> startSession()
    RecognitionApi.ENGINE_STATUS_LOADING -> retryLater()   // модель распаковывается/грузится
    RecognitionApi.ENGINE_STATUS_UNAVAILABLE -> showWaitingForFirstLaunch()
}
```

Модель встроена в APK и распаковывается при первом запуске «Fluffy», поэтому
`UNAVAILABLE` — временное состояние первого запуска (или сломанная установка).
Проверка не инициализирует движок и ничего не весит; требует
`CAPABILITY_ENGINE_STATUS`. Не заменяет обработку `ERROR_MODEL_UNAVAILABLE`.

## Диагностика: `getServiceInfo`, `warmupModel`, IPC-бенч (v3)

> Протокол 3+ · Требует `CAPABILITY_SERVICE_INFO` / `CAPABILITY_WARMUP` / `CAPABILITY_NATIVE_BENCHMARK`

Набор для показа реальной скорости и связи между приложениями —
всё на стороне «Fluffy», клиенту не нужно генерировать тестовые треки.

### getServiceInfo()

Возвращает Bundle с описанием сборки и лимитов (требует
`CAPABILITY_SERVICE_INFO`):

| Ключ | Значение |
|---|---|
| `protocolVersion` | версия протокола |
| `appVersion` | версия приложения |
| `modelName` / `modelQuantization` | модель и её квантование (`gigaam-v4`, `int8-encoder`) |
| `modelWarm` | модель уже загружена в RAM |
| `defaultLanguage` / `supportedLanguages` | языки |
| `maxPassSeconds`, `maxInMemoryAudioSeconds`, `maxInferenceMillis` | лимиты |
| `supportedIntentActions` | список deep-link действий, которые эта сборка поддерживает |

### warmupModel()

Предзагружает модель, чтобы первый `recognize*` начинался «тёплым».
**Асинхронно**: вызов возвращает `0` сразу, загрузка идёт в фоне — звать
можно с любого потока (ANR-безопасно). `ERROR_MODEL_UNAVAILABLE`, если
модель ещё не готова; `ERROR_BUSY`, если идёт расшифровка. Требует
`CAPABILITY_WARMUP`.

### runIpcPing(clientPackage)

Замеряет IPC-поверхность: `bindWarmMs` (время с момента привязки сервиса) и
`binderPingRttMs` (среднее время пустого вызова `ping()`, 20 итераций).
**Синхронный**, но быстрый (миллисекунды) — безопасен с любого потока.
Требует `CAPABILITY_NATIVE_BENCHMARK` и авторизованного клиента.

### runSelfBenchmark(clientPackage, callback)

Полный бенч: загрузка модели, холодный и тёплый прогон эталонной 11-секундной
фикстуры, длинная запись 71 секунда и IPC-замеры.

**Что приходит сразу, а что позже:** вызов возвращает Bundle с `sessionId`
и `accepted` (либо `errorCode` при отказе); измерения приходят позже в
`IBenchmarkCallback` — `onBenchmarkProgress` по этапам и
`onBenchmarkComplete` с итогами. Отмена через `cancelBenchmark(pkg, sessionId)`
— коллбэк получит `status="error"`, `errorCode=ERROR_CANCELED`.

```kotlin
val accepted = service.runSelfBenchmark(packageName, object : IBenchmarkCallback.Stub() {
    override fun onBenchmarkProgress(sessionId: String?, stage: Bundle?) {
        // stage: "fixtures", "model", "ipc", "cold", "warm", "long"
    }
    override fun onBenchmarkComplete(sessionId: String?, results: Bundle) {
        // EXTRA_SPEED — это строка "speedMultiplier" (скорость ×N)
        val speed = results.getDouble(RecognitionApi.EXTRA_SPEED)
        val rtf = results.getDouble(RecognitionApi.EXTRA_RTF)
        val inferenceMs = results.getLong(RecognitionApi.EXTRA_INFERENCE_MS)
    }
})
```

Ключи результата: `status` (`ok`/`error`), `errorCode`, `errorMessage`,
`bindWarmMs`, `binderPingRttMs`, `pipeTransferMs`, `pipeThroughputMbps`,
`modelLoadMs`, `coldInferenceMs`, `inferenceMs`, `longInferenceMs`,
`audioMs`, `rtf`, `speedMultiplier`, `backend`, `modelName`,
`modelQuantization`, `modelWarm`. Константа `EXTRA_SPEED` хранит именно
ключ `"speedMultiplier"`, `EXTRA_INFERENCE_MS` — `"inferenceMs"`.

Ограничения: только авторизованные клиенты, один бенч одновременно
(второй — `ERROR_BUSY`), бенч не запускается, если идёт диктовка.

### Telemetry в обычном распознавании

`onCompleted(sessionId, text, extras)` приходит после `onFinalResult` и
`onFinalResultTimed` (и после `onStopped` в потоковом режиме). Основные
числа: `audioMs`, `inferenceMs`, `queueWaitMs`, `modelWarm`. Позволяет
понять, что задержка — это холодный старт модели или очередь, а не
«висение». У `recognizeAudio*` добавляются: `decodeMs` (декод контейнера;
0 для raw PCM), `vadSpeechMs` (насколько речи осталось после `vadFilter`),
`vadFilterMs` и `language` (запрошенный/использованный язык).

## Навигация в Fluffy: deep links

Протокол 3. Если нужен нативный экран «Fluffy» (бенч, настройки доступа,
модели, диагностика), перекидывайте пользователя прямо на него — без
собственного UI-гайда:

| Action | Extra | Куда ведёт |
|---|---|---|
| `com.govorun.action.OPEN_BENCHMARK` | `EXTRA_AUTO_START` (bool), `EXTRA_CALLER_PACKAGE` | Нативный тест скорости; при `autoStart` запускается сразу |
| `com.govorun.action.OPEN_CLIENT_ACCESS` | `EXTRA_PACKAGE_NAME` | Экран доступа с выделенным приложением |
| `com.govorun.action.OPEN_MODEL_SETTINGS` | — | Настройки модели и языка |
| `com.govorun.action.OPEN_DIAGNOSTICS` | — | Диагностический отчёт (это тот же экран теста) |

```kotlin
val intent = Intent(RecognitionApi.ACTION_OPEN_BENCHMARK)
    .putExtra(RecognitionApi.EXTRA_AUTO_START, true)
startActivityForResult(intent, REQ_BENCH)
// onActivityResult: intent.getBundleExtra(RecognitionApi.EXTRA_BENCHMARK_RESULTS)
// содержит speedMultiplier, rtf, modelName и raw-числа
```

Проверьте наличие действий заранее через `getServiceInfo()`
(`supportedIntentActions`). На Android 11+ в манифесте клиента нужен блок
`<queries>`, иначе проверка действия вернёт пустоту:

**Без своей Activity (Xposed/Chaquopy-плагин внутри другого приложения):**
если `startActivityForResult` недоступен — бенч-результаты можно получить
через AIDL-метод `runSelfBenchmark(pkg, callback)`, а авторизация — через
`createAuthorizationRequestWithCallback(pkg, IAuthCallback)`: в обоих случаях не нужно
ни открывать экран, ни получать `onActivityResult`.

```xml
<queries>
    <intent>
        <action android:name="com.govorun.action.OPEN_BENCHMARK" />
    </intent>
    <intent>
        <action android:name="com.govorun.action.OPEN_CLIENT_ACCESS" />
    </intent>
</queries>
```

## Потоковое распознавание: `recognizeContinuous`

> Протокол 1+ · Профили требуют `CAPABILITY_CONTINUOUS_PROFILES`

`recognizeContinuous` читает PCM-поток по мере поступления и присылает готовые
фразы по одной (`onFinalResult` с монотонным `sequence`). Профили:

- `CONTINUOUS_PROFILE_DEFAULT` — пауза фразы берётся из диктовки «Fluffy»;
- `CONTINUOUS_PROFILE_TASK_FLOW` — короткие задачи, быстрые фразы (пауза 0.5 с);
- `CONTINUOUS_PROFILE_FILE` — готовая запись: фразы ждут за живыми потоками.

Метки слов в потоке — флаг `CONTINUOUS_FLAG_WORD_TIMESTAMPS` в параметре `profile`
(`recognizeContinuousWithProfile`), приходят в `onFinalResultTimed`.

Диктовка «Fluffy» (птичка) вытесняет поток: без флага — `ERROR_PREEMPTED`;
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

### Жизнь сервиса и модели

- **Привязка (`bindService`) одна на всё время работы клиента.** Держите
  одно `ServiceConnection` и переиспользуйте binder для серии
  расшифровок — это тоже держит модель в рабочем состоянии: после каждого
  `recognize*` модель не выгружается, если сессия не закончилась.
  Привязваться заново для каждого запроса допустимо, но модели при
  этом приходится грузить повторно (и это видно в
  `onCompleted`/`getServiceInfo`: `modelWarm=false`).
- **Модель выгружается после периода простоя** (минуты настройки
  «Fluffy → Настройки → Что хранится»; по умолчанию — не выгружается).
  Перед длинной пачкой запросов можно сделать `warmupModel()`.
- Сервис **bind-only**: `startService` игнорируется и не удерживает
  процесс. Процесс «Fluffy» жив, пока держится привязка клиента или
  идёт собственная диктовка; когда ни то ни другого — он может быть
  выгружен системой, и модель с ней.
- Если после долгой паузы получить `ERROR_MODEL_UNAVAILABLE` — модель
  снова готовится к загрузке (`getEngineStatus()` = `LOADING`);
  повторите запрос.

## Кнопка громкости

Отдельная интеграция, не связанная с распознаванием: «Fluffy» (у него есть
accessibility) может отдавать удержание «громкости−» на заблокированном экране
вашему приложению. Приложение публикует активити с action
`com.govorun.api.VOLUME_KEY_RECORD`, защищённой собственным разрешением
`<packageName>.permission.VOLUME_KEY`; пользователь включает переключатель в
«Fluffy» (`RecognitionApiControl`/«API для приложений»). Активити получает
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
| `ERROR_PREEMPTED` | поток вытеснен диктовкой «Fluffy» (без `CONTINUOUS_FLAG_DICTATION_SIGNAL`) |
| `ERROR_NO_SPEECH` | в аудио не оказалось распознаваемой речи |
| `ERROR_UNSUPPORTED_FORMAT` | сжатый формат не удалось декодировать (нет кодека/повреждённый файл) |

`safeMessage` в `onError` — готовая нечувствительная строка для показа человеку.

## Ограничения и лимиты

- Частота дискретизации фиксирована: 16 кГц mono 16 bit (без лимита
  входного размера для raw PCM — только 30 с на проход движка).
- Один проход движка — до 30 с аудио; длиннее — автоматическая нарезка.
- Финальный текст ограничен ~400 000 символов: если итог превышает лимит,
  сессия завершается `ERROR_LIMIT_EXCEEDED` (результат не обрезается).
- `MAX_TIMED_RESULT_WORDS` — 10 000 слов: превышение также завершает
  сессию `ERROR_LIMIT_EXCEEDED`.
- API не отправляет звук и текст в сеть: сетевых ошибок нет, все коды
  локальные.

## Транзакции Parcel

Для клиентов **без AIDL-кодогенератора** (Python/Chaquopy, Rust, Flutter/JNI,
чистый Binder) — отдельная справка: **[TRANSACTIONS.md](TRANSACTIONS.md)**.
Там дескрипторы интерфейсов, точный порядок методов (код транзакции =
`IBinder.FIRST_CALL_TRANSACTION` + индекс, то есть первый метод — код `1`),
последовательность записи каждого поля в `Parcel` и нюансы массивов
timed-коллбэков, pipe и oneway-вызовов.

## История версий

- **1** — getProtocolVersion, авторизация, recognize, recognizeTimed,
  recognizeContinuous(+WithProfile), recognizeTimed-флаги, getCapabilities, cancel.
- **2** — добавлены `getEngineStatus()`, `recognizeWithProgress`,
  `recognizeTimedWithProgress` и возможности `CAPABILITY_ENGINE_STATUS`,
  `CAPABILITY_RECOGNITION_PROGRESS`. Все методы версии 1 без изменений;
  клиенты v1 продолжают работать.
- **3** — диагностическая поверхность: `getServiceInfo()`, `warmupModel()`,
  `runIpcPing()`, `runSelfBenchmark()` + `IBenchmarkCallback`; авторизация с
  коллбэком `createAuthorizationRequestWithCallback(pkg, IAuthCallback)`; `recognizeAudio` /
  `recognizeAudioTimed` с Bundle параметров; `onProgressBytes` (байты прогресса),
  `onPartialResult` (промежуточные гипотезы), `onCompleted` (телеметрия);
  `ERROR_NO_SPEECH`, `ERROR_UNSUPPORTED_FORMAT`; deep links в экраны «Fluffy».
  Методам версий 1–2 никакие изменения не угрожают; новые возможности
  защищают capabilities-биты, проверьте `getProtocolVersion()` и
  `getCapabilities()` перед использованием.
