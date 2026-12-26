package com.govorun.lite.keyboard

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import com.govorun.lite.service.InputFieldFilter
import com.govorun.lite.service.RecordingScreenAwakeController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ru.govorun.keyboard.DictationInsertionKind
import ru.govorun.keyboard.DictationTrigger
import ru.govorun.keyboard.EmbeddedVoice
import ru.govorun.keyboard.KeyboardDictationHaptic
import ru.govorun.keyboard.KeyboardVoiceEditor
import ru.govorun.keyboard.PreparedVolumeHold
import ru.govorun.keyboard.VoicePhase
import ru.govorun.keyboard.performKeyboardDictationHaptic

/** UI and editor stay local. Nothing on the IME thread waits for the engine process. */
internal class RemoteKeyboardVoice(
    private val ime: InputMethodService,
    private val voiceEditor: KeyboardVoiceEditor,
    private val render: (String, Boolean) -> Unit,
    private val insert: (Long, String, DictationInsertionKind) -> Boolean,
    private val settings: (KeyboardSurfaceSettings) -> Unit,
) : EmbeddedVoice {
    private val main = Handler(Looper.getMainLooper())
    private val fixtureWriter = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val screenAwake = RecordingScreenAwakeController(ime)
    private val activeEngine = ActiveKeyboardEngineBinding(ime)
    private var visible = false
    private var keepScreenOn = false
    private var connection: Connection? = null
    private var ready = false
    private var remote: IKeyboardEngine? = null
    private var volumeAvailable = false
    private var preparation: Pair<Long, EditorInfo>? = null
    private var activeEditor: Long? = null
    private var pendingStart: (() -> Unit)? = null
    private var stopOnConnect: Boolean? = null
    private var retainFailedDictation = true
    private var nextRequest = 0L
    private var request = 0L
    private var volume: VolumeGesture? = null
    private var message = "Готово"

    override var phase = VoicePhase.READY
        private set
    override val active get() = request != 0L
    override val capturing get() = phase == VoicePhase.LISTENING

    private val startTimeout = Runnable {
        if (phase == VoicePhase.CONNECTING) abort("Не удалось запустить диктовку")
    }

    private class VolumeGesture(val id: Long, val target: PreparedVolumeHold) {
        var stop: (() -> Unit)? = null
    }

    private inner class Connection : ServiceConnection {
        private fun received(action: () -> Unit) {
            main.post { if (connection === this && remote != null) action() }
        }

        val client = object : IKeyboardClient.Stub() {
            override fun settings(data: Bundle) = received {
                val snapshot = KeyboardSurfaceSettings.decode(data)
                val firstSnapshot = !ready
                ready = true
                settings(snapshot)
                if (firstSnapshot) {
                    send { setVolumeAvailable(it, volumeAvailable) }
                    preparation?.let { (editor, info) -> sendPrepare(editor, info) }
                    pendingStart?.also { pendingStart = null }?.invoke()
                    stopOnConnect?.let { send { stop(it, request) } }
                }
            }

            override fun state(id: Long, state: Int, status: String, awake: Boolean) = received {
                if (id == 0L || id != request) return@received
                val next = VoicePhase.entries[state]
                main.removeCallbacks(startTimeout)
                if (next == VoicePhase.READY || next == VoicePhase.ERROR) clearRequest()
                show(next, status, awake)
                releaseIfIdle()
            }

            override fun deliver(id: Long, delivery: Long, editor: Long, text: String, insertionKind: Int, original: String?) = received {
                val kind = DictationInsertionKind.entries.getOrNull(insertionKind)
                val accepted = request == id && kind != null && ru.govorun.keyboard.RecoveryText.insertForField(retainFailedDictation) {
                    insert(editor, text, kind)
                }
                if (accepted && original != null) voiceEditor.rememberDeliveredEdit(editor, text, original)
                send { inserted(it, delivery, accepted) }
            }

            override fun showNotice(id: Long, message: String) = received {
                if (id != 0L && id == request && ime.isInputViewShown) voiceEditor.showDictationNotice(message)
            }

            override fun speech(id: Long, active: Boolean) = received {
                if (id == request && capturing) voiceEditor.updateVoiceSpeech(active)
            }

            override fun dictationHaptic(id: Long, kind: Int) = received {
                if (id == 0L || id != request || !ime.isInputViewShown) return@received
                val haptic = KeyboardDictationHaptic.entries.getOrNull(kind) ?: return@received
                ime.window?.window?.peekDecorView()?.performKeyboardDictationHaptic(haptic)
            }

            override fun volume(gesture: Long, action: Int) = received { handleVolume(gesture, action) }
        }

        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            if (connection !== this) return
            remote = IKeyboardEngine.Stub.asInterface(service)
            send { attach(it) }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            if (connection === this) lostEngine()
        }

        override fun onBindingDied(name: ComponentName) {
            if (connection !== this) return
            lostEngine()
            disconnect()
            if (visible) bind()
        }

        override fun onNullBinding(name: ComponentName) {
            if (connection !== this) return
            lostEngine()
            disconnect()
        }
    }

    override fun setVisible(visible: Boolean) {
        if (this.visible == visible) return
        this.visible = visible
        if (visible) {
            bind()
            if (ready) send { attach(it) }
        } else {
            updateVolumeAvailability(false)
            screenAwake.release()
            discardPreparation()
            releaseIfIdle()
        }
    }

    override fun updateVolumeAvailability(available: Boolean) {
        val next = available && visible
        if (next == volumeAvailable) return
        volumeAvailable = next
        if (ready) send { setVolumeAvailable(it, next) }
    }

    override fun prepare(editor: Long) {
        val info = ime.currentInputEditorInfo ?: return
        if (active || preparation != null || unavailable(info) != null) return
        preparation = editor to info
        bind()
        if (connection == null || !activeEngine.acquire()) { preparation = null; return }
        if (ready) sendPrepare(editor, info)
    }

    override fun discardPreparation() {
        if (preparation == null) return
        preparation = null
        if (ready) send { discardPreparation(it) }
        if (!active) activeEngine.release()
    }

    override fun start(editor: Long, fixture: ByteArray?, trigger: DictationTrigger) {
        if (active) return
        val info = ime.currentInputEditorInfo
        val failure = unavailable(info)
        if (info == null || failure != null) {
            if (failure != null && !info?.packageName.isNullOrEmpty() &&
                !InputFieldFilter.isPasswordField(info) && !hasMicrophonePermission()) {
                voiceEditor.showDictationNotice(failure)
            }
            discardPreparation()
            show(VoicePhase.ERROR, failure ?: "Откройте поле для ввода")
            return
        }
        retainFailedDictation = info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0 &&
            !ru.govorun.keyboard.isKeyboardLookup(info)
        voiceEditor.beginDictationEditSession()
        request = ++nextRequest
        val id = request
        activeEditor = editor
        pendingStart = {
            sendStart(id, editor, info, fixture, trigger)
        }
        show(VoicePhase.CONNECTING, "Готовлю запись…")
        main.postDelayed(startTimeout, 5_000L)
        bind()
        if (connection == null || !activeEngine.acquire()) {
            abort("Не удалось подключить движок")
            return
        }
        if (ready) pendingStart?.also { pendingStart = null }?.invoke()
    }

    override val canEditRecordingField: Boolean
        get() = active && (capturing || phase == VoicePhase.CONNECTING) &&
            activeEditor?.let { voiceEditor.isRecordingEditor(it) } == true

    override fun stop() {
        if (active) {
            if (ready) send { stop(it, request) } else stopOnConnect = true
        }
        discardPreparation()
    }

    override fun cancel() {
        if (active) abort("Отменено", VoicePhase.READY) else discardPreparation()
    }

    override fun close() {
        visible = false
        clearRequest()
        disconnect()
        screenAwake.release()
        fixtureWriter.cancel()
    }

    private fun bind() {
        if (connection != null) return
        val next = Connection()
        connection = next
        // An open keyboard should not give the engine process the IME's priority.
        val bound = try {
            ime.bindService(Intent(ime, KeyboardEngineService::class.java), next,
                Context.BIND_AUTO_CREATE or Context.BIND_WAIVE_PRIORITY)
        } catch (_: SecurityException) {
            false
        }
        if (!bound) {
            disconnect()
            lostEngine()
        }
    }

    private fun disconnect() {
        activeEngine.release()
        val previous = connection ?: return
        connection = null
        remote?.let { runCatching { it.detach(previous.client) } }
        remote = null
        ready = false
        volume = null
        // Android may reject the bind before registering the connection.
        try {
            ime.unbindService(previous)
        } catch (_: IllegalArgumentException) {
        }
    }

    private fun send(action: IKeyboardEngine.(IKeyboardClient) -> Unit) {
        val client = connection?.client ?: return
        try {
            remote?.action(client)
        } catch (_: RemoteException) {
            lostEngine()
        }
    }

    private fun lostEngine() {
        activeEngine.release()
        remote = null
        ready = false
        volume = null
        preparation = null
        if (active) {
            clearRequest()
            show(VoicePhase.ERROR, "Связь с движком прервалась")
        } else if (visible) render(message, keepScreenOn)
        releaseIfIdle()
    }

    private fun abort(status: String, next: VoicePhase = VoicePhase.ERROR) {
        val id = request
        clearRequest()
        if (ready) send { cancel(it, id) }
        discardPreparation()
        show(next, status)
        releaseIfIdle()
    }

    private fun clearRequest() {
        main.removeCallbacks(startTimeout)
        request = 0L
        preparation = null
        activeEditor = null
        activeEngine.release()
        pendingStart = null
        stopOnConnect = null
    }

    private fun releaseIfIdle() {
        if (!visible && !active) disconnect()
    }

    private fun show(next: VoicePhase, status: String, awake: Boolean = false) {
        val changed = phase != next || message != status || keepScreenOn != awake
        phase = next
        if (changed) {
            message = status
            keepScreenOn = awake
            render(status, awake)
        }
        val flags = ime.window?.window?.attributes?.flags ?: 0
        screenAwake.setActive(visible && awake && flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
    }

    private fun sendPrepare(editor: Long, info: EditorInfo) =
        send { prepare(it, editor, info.packageName, info.inputType, info.imeOptions) }

    private fun sendStart(id: Long, editor: Long, info: EditorInfo, pcm: ByteArray?,
                          trigger: DictationTrigger) {
        if (pcm == null) {
            send { start(it, id, editor, info.packageName, info.inputType, info.imeOptions, info.fieldId, null, trigger.ordinal) }
            return
        }
        val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrElse {
            abort("Не удалось передать запись")
            return
        }
        val (read, write) = pipe
        val output = ParcelFileDescriptor.AutoCloseOutputStream(write)
        fixtureWriter.launch {
            runCatching { output.use { it.write(pcm) } }
        }.invokeOnCompletion { runCatching { output.close() } }
        read.use { fd -> send { start(it, id, editor, info.packageName, info.inputType, info.imeOptions, info.fieldId, fd, trigger.ordinal) } }
    }

    private fun handleVolume(gesture: Long, action: Int) {
        when (action) {
            KeyboardEngineService.VOLUME_PREPARE -> {
                volume?.target?.discard?.invoke()
                volume = voiceEditor.prepareVolumeHold()?.let { VolumeGesture(gesture, it) }
            }
            KeyboardEngineService.VOLUME_START -> volume?.takeIf { it.id == gesture }?.let {
                it.stop = it.target.start()
                if (it.stop == null) it.target.discard()
            }
            KeyboardEngineService.VOLUME_DISCARD, KeyboardEngineService.VOLUME_STOP ->
                volume?.takeIf { it.id == gesture }?.let {
                    volume = null
                    it.stop?.invoke() ?: it.target.discard()
                }
        }
    }

    private fun hasMicrophonePermission() =
        ime.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun unavailable(info: EditorInfo?): String? = when {
        info?.packageName.isNullOrEmpty() || InputFieldFilter.isPasswordField(info) ->
            "Голос недоступен для этого поля"
        !hasMicrophonePermission() ->
            "Разрешите микрофон в настройках Говоруна"
        else -> null
    }
}
