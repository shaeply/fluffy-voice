# Recognition API — таблица транзакций Parcel

Справка для клиентов, которые вызывают API **без AIDL-кодогенератора**
(Python/Chaquopy, Rust, Flutter/JNI, чистый Binder). Если вы собираете с
AIDL — generated Stub/Proxy уже содержит этот код, файл нужен только для
ручной передачи через `transact()`.

## Основные правила

- **Код транзакции = `IBinder.FIRST_CALL_TRANSACTION + индекс`, где индекс —
  порядковый номер метода в .aidl, начиная с `0`.** `FIRST_CALL_TRANSACTION`
  равен `0x00000001` (1), `LAST_CALL_TRANSACTION` — `0x00ffffff`. Поэтому:
  первый метод — код **1**, второй — **2**, …, двадцать второй — **22**.
- Каждый вызов: `transact(code, data, reply, 0)`. В `data` первый элемент —
  `writeInterfaceToken(дескриптор)`, в `reply` — `readInterfaceToken`/
  `enforceInterface`.
- **`reply.readException()` — первый вызов после `transact()` в каждом
  синхронном методе, до чтения результата.** AIDL-генератор пишет
  exception-header в reply; если его не прочитать, ручной клиент считает
  0-й байт за возвращаемое значение (например, `getProtocolVersion()`
  «вернёт» 0 — на самом деле это пустой exception-header). Если
  `readException()` бросает — вызов на стороне сервиса упал.
- Однонаправленные (oneway) методы: флаг `FLAG_ONEWAY` (`0x1`) в флагах
  `transact`. Ответ не приходит — для коллбэков это их собственные
  oneway-вызовы обратного направления.
- Типы: `String` → `writeString`/`readString`, `int`/`long` →
  `writeInt`/`readInt`, `writeLong`, `boolean` → `writeInt(0/1)`/`readInt`,
  `Bundle` → `writeBundle`/`readBundle`, массивы → `writeLongArray`,
  `writeStringArray`.
- **Nullable объекты** (`in`-параметры и значения): AIDL пишет перед
  объектом флаг присутствия — `writeInt(1)` для не-null и `writeInt(0)` для
  null — и только потом сам объект (`writeToParcel` / `writeParcelFileDescriptor`
  / `writeTypedObject`). На чтении сначала `readInt() != 0`, затем
  `createFromParcel` / `readParcelFileDescriptor`. Применяется к
  `ParcelFileDescriptor` (все `recognize*`), `Bundle` (`recognizeAudio*`) и
  `PendingIntent` (возвращаемое значение `createAuthorizationRequest`).
  `Bundle`/массивы additionally имеют встроенную null-семантику, но флаг
  присутствия по-прежнему присутствует в generated коде.
- Коллбэк-интерфейсы вызываются сервисом через `callback.asBinder().transact(...)`
  — их дескрипторы и коды указаны ниже.
- **Совместимость:** v1-методы стоят на своих позициях (1–9); методы v2
  (10–12) и v3 (13–22) добавлены в конец интерфейса. Старые коды не
  смещены — клиенты v1 продолжают работать.

## Дескрипторы интерфейсов

| Интерфейс | Дескриптор |
|---|---|
| Сервис | `com.govorun.api.v1.IRecognitionService` |
| Коллбэк результата | `com.govorun.api.v1.IRecognitionCallback` |
| Коллбэк потока | `com.govorun.api.v1.IContinuousRecognitionCallback` |
| Коллбэк прогресса | `com.govorun.api.v1.IRecognitionProgressCallback` |
| Коллбэк бенча | `com.govorun.api.v1.IBenchmarkCallback` |
| Коллбэк авторизации | `com.govorun.api.v1.IAuthCallback` |

## IRecognitionService — вызовы клиента → сервис

| Код | Версия | Метод | Запись в data (порядок) | Чтение из reply |
|---|---|---|---|---|
| 1 | v1 | `getProtocolVersion()` | token | `readException()`, `readInt` |
| 2 | v1 | `getAuthorizationStatus(clientPackage)` | token, `writeString` | `readException()`, `readInt` |
| 3 | v1 | `createAuthorizationRequest(clientPackage)` | token, `writeString` | `readException()`, `readParcelable` (PendingIntent, nullable-флаг перед объектом) |
| 4 | v1 | `recognize(pkg, sessionId, pfd, rate, channels, bits, callback)` | token, `writeString`, `writeString`, `writeParcelFileDescriptor`, `writeInt`, `writeInt`, `writeInt`, `writeStrongBinder` | — |
| 5 | v1 | `cancel(pkg, sessionId)` | token, `writeString`, `writeString` | — |
| 6 | v1 | `supportsContinuousRecognition()` | token | `readException()`, `readInt` (0/1) |
| 7 | v1 | `recognizeContinuous(pkg, sessionId, pfd, rate, channels, bits, callback)` | token, `writeString`, `writeString`, `writeParcelFileDescriptor`, `writeInt`, `writeInt`, `writeInt`, `writeStrongBinder` | — |
| 8 | v1 | `recognizeContinuousWithProfile(..., profile, callback)` | как 7 + `writeInt(profile)` перед `writeStrongBinder` | — |
| 9 | v1 | `getCapabilities()` | token | `readException()`, `readInt` |
| 10 | v1 | `recognizeTimed(pkg, sessionId, pfd, rate, channels, bits, callback)` | как 4 | — |
| 11 | v2 | `getEngineStatus()` | token | `readException()`, `readInt` |
| 12 | v2 | `recognizeWithProgress(..., callback, progress)` | как 4 + `writeStrongBinder(progress)` после callback | — |
| 13 | v2 | `recognizeTimedWithProgress(..., callback, progress)` | как 10 + `writeStrongBinder(progress)` | — |
| 14 | v3 | `getServiceInfo()` | token | `readException()`, `readBundle` |
| 15 | v3 | `warmupModel()` | token | `readException()`, `readInt` |
| 16 | v3 | `runIpcPing(clientPackage)` | token, `writeString` | `readException()`, `readBundle` |
| 17 | v3 | `runSelfBenchmark(clientPackage, callback)` | token, `writeString`, `writeStrongBinder` | `readException()`, `readBundle` (immediate: sessionId, accepted) |
| 18 | v3 | `createAuthorizationRequestWithCallback(clientPackage, callback)` | token, `writeString`, `writeStrongBinder` | `readException()`, `readParcelable` (PendingIntent) |
| 19 | v3 | `recognizeAudio(pkg, sessionId, pfd, options, callback)` | token, `writeString`, `writeString`, `writeParcelFileDescriptor`, `writeBundle`, `writeStrongBinder` | — |
| 20 | v3 | `recognizeAudioTimed(pkg, sessionId, pfd, options, callback)` | как 19 | — |
| 21 | v3 | `recognizeAudioWithProgress(pkg, sessionId, pfd, options, callback, progress)` | как 19 + `writeStrongBinder(progress)` | — |
| 22 | v3 | `cancelBenchmark(clientPackage, sessionId)` | token, `writeString`, `writeString` | — |
| 23 | v3 | `ping()` | token | `readException()`, `readInt` |

> **v3 методы `runSelfBenchmark` и `createAuthorizationRequestWithCallback`
> возвращают значения в reply (Bundle/PendingIntent) и не требуют второго вызова:**
> `runSelfBenchmark` возвращает `sessionId` + `accepted` сразу, а
> измерения приходят потом в `IBenchmarkCallback`;
> `createAuthorizationRequestWithCallback` возвращает `PendingIntent` диалога, который
> клинт запускает сам, и результат подтверждения приходит в
> `IAuthCallback`.

## IRecognitionCallback — вызовы сервиса → клиент (oneway)

| Код | Версия | Метод | Запись (порядок) |
|---|---|---|---|
| 1 | v1 | `onFinalResult(sessionId, text)` | `writeString`, `writeString` |
| 2 | v1 | `onError(sessionId, code, safeMessage)` | `writeString`, `writeInt`, `writeString` |
| 3 | v1 | `onFinalResultTimed(sessionId, text, wordStartsMs, wordEndsMs, words)` | `writeString`, `writeString`, `writeLongArray`, `writeLongArray`, `writeStringArray` |
| 4 | v3 | `onPartialResult(sessionId, text, isFinalSegment)` | `writeString`, `writeString`, `writeInt(0/1)` |
| 5 | v3 | `onCompleted(sessionId, text, extras)` | `writeString`, `writeString`, `writeBundle` |

## IContinuousRecognitionCallback — вызовы сервиса → клиент (oneway)

| Код | Версия | Метод | Запись (порядок) |
|---|---|---|---|
| 1 | v1 | `onReady(sessionId)` | `writeString` |
| 2 | v1 | `onSpeechStateChanged(sessionId, active)` | `writeString`, `writeInt(0/1)` |
| 3 | v1 | `onFinalResult(sessionId, sequence, text)` | `writeString`, `writeLong`, `writeString` |
| 4 | v1 | `onStopped(sessionId)` | `writeString` |
| 5 | v1 | `onError(sessionId, code, safeMessage)` | `writeString`, `writeInt`, `writeString` |
| 6 | v1 | `onFinalResultTimed(sessionId, sequence, text, starts, ends, words)` | `writeString`, `writeLong`, `writeString`, `writeLongArray`, `writeLongArray`, `writeStringArray` |
| 7 | v2 | `onPrimaryDictation(sessionId, active, elapsedRealtimeMs)` | `writeString`, `writeInt(0/1)`, `writeLong` |
| 8 | v3 | `onPartialResult(sessionId, sequence, text, isFinalSegment)` | `writeString`, `writeLong`, `writeString`, `writeInt(0/1)` |
| 9 | v3 | `onCompleted(sessionId, text, extras)` | `writeString`, `writeString`, `writeBundle` |

## IRecognitionProgressCallback — вызовы сервиса → клиент (oneway)

| Код | Версия | Метод | Запись (порядок) |
|---|---|---|---|
| 1 | v2 | `onProgress(sessionId, processedMs, totalMs)` | `writeString`, `writeLong`, `writeLong` |
| 2 | v3 | `onProgressBytes(sessionId, processedBytes, totalBytes)` | `writeString`, `writeLong`, `writeLong` |

## IBenchmarkCallback — вызовы сервиса → клиент (oneway)

| Код | Версия | Метод | Запись (порядок) |
|---|---|---|---|
| 1 | v3 | `onBenchmarkProgress(sessionId, stageInfo)` | `writeString`, `writeBundle` |
| 2 | v3 | `onBenchmarkComplete(sessionId, results)` | `writeString`, `writeBundle` |

## IAuthCallback — вызовы сервиса → клиент (oneway)

| Код | Версия | Метод | Запись (порядок) |
|---|---|---|---|
| 1 | v3 | `onAuthResult(nonce, granted, code)` | `writeString`, `writeInt(0/1)`, `writeInt` |

## Числовые значения констант

Для клиентов без Android-библиотеки (Python/Rust/Flutter) — числовые значения
всех констант, возвращаемых API.

### `getCapabilities()` — биты

| Константа | Значение |
|---|---|
| `CAPABILITY_CONTINUOUS_PROFILES` | `1 << 0` = 1 |
| `CAPABILITY_PRIMARY_APP_PREEMPTION` | `1 << 1` = 2 |
| `CAPABILITY_LONG_FORM_FILES` | `1 << 2` = 4 |
| `CAPABILITY_WORD_TIMESTAMPS` | `1 << 3` = 8 |
| `CAPABILITY_SHARED_ENGINE` | `1 << 4` = 16 |
| `CAPABILITY_DICTATION_SIGNAL` | `1 << 5` = 32 |
| `CAPABILITY_FILE_AUDIO_COVERAGE` | `1 << 6` = 64 |
| `CAPABILITY_FILE_SPEECH_FILTER` | `1 << 7` = 128 |
| `CAPABILITY_ENGINE_STATUS` | `1 << 8` = 256 |
| `CAPABILITY_RECOGNITION_PROGRESS` | `1 << 9` = 512 |
| `CAPABILITY_SERVICE_INFO` | `1 << 10` = 1024 |
| `CAPABILITY_NATIVE_BENCHMARK` | `1 << 11` = 2048 |
| `CAPABILITY_WARMUP` | `1 << 12` = 4096 |
| `CAPABILITY_AUTH_CALLBACK` | `1 << 13` = 8192 |
| `CAPABILITY_AUDIO_OPTIONS` | `1 << 14` = 16384 |
| `CAPABILITY_PARTIAL_RESULTS` | `1 << 15` = 32768 |

### `getEngineStatus()`

| Константа | Значение |
|---|---|
| `ENGINE_STATUS_UNAVAILABLE` | 0 |
| `ENGINE_STATUS_LOADING` | 1 |
| `ENGINE_STATUS_READY` | 2 |

### Авторизация

| Константа | Значение |
|---|---|
| `AUTHORIZATION_REQUIRED` | 0 |
| `AUTHORIZATION_GRANTED` | 1 |

### Профили потокового распознавания

| Константа | Значение |
|---|---|
| `CONTINUOUS_PROFILE_DEFAULT` | 0 |
| `CONTINUOUS_PROFILE_TASK_FLOW` | 1 |
| `CONTINUOUS_PROFILE_FILE` | 2 |

### Флаги профиля (OR-ятся в profile)

| Константа | Значение |
|---|---|
| `CONTINUOUS_FLAG_WORD_TIMESTAMPS` | `1 << 16` = 65536 |
| `CONTINUOUS_FLAG_DICTATION_SIGNAL` | `1 << 17` = 131072 |
| `CONTINUOUS_FLAG_FILE_SPEECH_FILTER` | `1 << 18` = 262144 |
| `CONTINUOUS_PROFILE_MASK` | 0xFFFF |

### Коды ошибок

| Константа | Значение |
|---|---|
| `ERROR_UNAUTHORIZED` | 1 |
| `ERROR_BUSY` | 2 |
| `ERROR_MODEL_UNAVAILABLE` | 3 |
| `ERROR_INVALID_AUDIO` | 4 |
| `ERROR_RECOGNITION_FAILED` | 5 |
| `ERROR_UNSUPPORTED_VERSION` | 6 |
| `ERROR_CANCELED` | 7 |
| `ERROR_LIMIT_EXCEEDED` | 8 |
| `ERROR_PREEMPTED` | 9 |
| `ERROR_NO_SPEECH` | 10 |
| `ERROR_UNSUPPORTED_FORMAT` | 11 |

## Важные нюансы для ручных клиентов

- **Массивы в timed-коллбэках:** три параллельных массива
  (`wordStartsMs`, `wordEndsMs`, `words`) идут в строго заданном порядке.
  `readLongArray`/`readStringArray` читают их целиком; пустой результат —
  пустой массив, а не нулевой.
- **Дескриптор (ParcelFileDescriptor):** Binder дублирует дескриптор.
  Клиент может закрыть свою копию сразу после `transact()` — сервис
  работает со своей копией. EOF на чтении в сервисе = конец записи, а не
  ошибка.
- **oneway-коллбэки:** сервис не ждет ответа. Если ваш клиент реализует
  коллбэк через `transact` напрямую — передавайте флаг `0` (не oneway) в
  `transact` со своей стороны; oneway-сть задаётся интерфейсом, а не
  вызовом.
- **Совместимость:** новые методы/коллбэки добавляются только в конец
  интерфейса — коды старых методов не смещаются. Проверяйте
  `getProtocolVersion()` и `getCapabilities()` перед вызовом методов
  протокола 2 и 3.
