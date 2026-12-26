package com.govorun.lite.keyboard;

import android.os.Bundle;

oneway interface IKeyboardClient {
    void settings(in Bundle settings);
    void state(long request, int phase, String status, boolean keepScreenOn);
    void deliver(long request, long delivery, long editor, String text, int insertionKind, @nullable String original);
    void speech(long request, boolean active);
    void volume(long gesture, int action);
    void dictationHaptic(long request, int kind);
    void showNotice(long request, String message);
}
