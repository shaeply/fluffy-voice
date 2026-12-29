package app.fluffy.voice.api

import com.govorun.api.v1.IAuthCallback

/**
 * Holds the client's auth callbacks between createAuthorizationRequestWithCallback(pkg,
 * cb) and the moment the user answers the dialog. The callback is consumed
 * exactly once — on approve, or on dismiss/expiry.
 */
internal object AuthorizationCallbackRegistry {
    private val callbacks = java.util.concurrent.ConcurrentHashMap<String, IAuthCallback>()

    fun register(nonce: String, callback: IAuthCallback?) {
        if (callback == null) return
        callbacks[nonce] = callback
    }

    /** Delivers the outcome and removes the entry; returns false if unknown. */
    fun deliver(nonce: String, granted: Boolean, code: Int): Boolean {
        val callback = callbacks.remove(nonce) ?: return false
        runCatching { callback.onAuthResult(nonce, granted, code) }
        return true
    }

    /** Called when the service is destroyed so pending callbacks do not leak. */
    fun clear() {
        callbacks.clear()
    }
}
