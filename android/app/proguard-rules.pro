# ONNX Runtime JNI resolves tensor and environment classes by name.
-keep class ai.onnxruntime.** { *; }

# sherpa-onnx native bridge classes — must not be obfuscated.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keepclassmembers class com.k2fsa.sherpa.onnx.** { *; }

# Strip every android.util.Log call from release builds. Nothing in the app
# consumes logcat output (no crash reporter, no telemetry), so these calls
# are dead weight and a potential information-disclosure vector.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}

# Strip the on-device file journal in release. AppLog.log is a development
# aid only — AppLog.read/clear are unused, so R8 drops them via dead-code
# elimination once log() calls are gone.
-assumenosideeffects class app.fluffy.voice.util.AppLog {
    public void log(android.content.Context, java.lang.String);
}
# Keep the API-33 bridge as a separate class. If R8 inlined its framework
# InputMethod calls into the common service/factory, Android 12 could try to
# resolve a class that does not exist on that OS before the SDK guard runs.
-keep class app.fluffy.voice.service.Api33InputMethodBridge { *; }

# Stable JVM symbols are the only JNI boundary to the shared business core.
-keep class app.fluffy.voice.shared.SharedBusiness { *; }
-keep class app.fluffy.voice.shared.SharedRecognitionBenchmark { *; }
-keep class app.fluffy.voice.shared.SharedAccountNative { *; }
-keep interface app.fluffy.voice.shared.SharedAccountCallback { *; }
-keepclassmembers class * implements app.fluffy.voice.shared.SharedAccountCallback {
    public void effect(long, java.lang.String);
    public void cancelEffect(long);
    public void complete(long, java.lang.String);
}
-keep class app.fluffy.voice.shared.SharedDocumentsNative { *; }
-keepclassmembers class app.fluffy.voice.storage.FluffyPreferences$Legacy {
    public java.lang.String legacy(java.lang.String);
    public void notice(java.lang.String);
}
