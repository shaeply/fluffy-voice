package app.fluffy.voice

import android.app.Application
import app.fluffy.voice.model.GigaAmModel
import app.fluffy.voice.util.AppLog
import app.fluffy.voice.util.UiAppearancePrefs
import kotlin.concurrent.thread

open class LiteApp : Application() {
    protected open fun shouldInitializeMainProcess() = true

    override fun onCreate() {
        super.onCreate()
        if (!shouldInitializeMainProcess()) return
        UiAppearancePrefs.initialize(this)
        app.fluffy.voice.diagnostics.AppLifecycleDiagnostics.collectPreviousExits(this)

        // Extract the bundled GigaAM model from APK assets to filesDir on a
        // background thread. ONNX Runtime uses filesystem paths; assets are
        // read-only. Runs in parallel with welcome/permission onboarding
        // steps so by the time the user reaches the try-it step the copy is
        // already done on all but the slowest devices.
        thread(name = "model-extract", isDaemon = true, priority = Thread.NORM_PRIORITY - 1) {
            try {
                GigaAmModel.ensureInstalled(this)
            } catch (t: Throwable) {
                AppLog.log(this, "Model extract failed: ${t.message}")
            }
        }
    }
}
