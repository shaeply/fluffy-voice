package com.govorun.api.v1;

import android.os.Bundle;

/**
 * Callbacks for runSelfBenchmark.
 *
 * Stage progress is best-effort and oneway; a client may receive none if the
 * benchmark finishes between dispatches. The complete Bundle is the contract:
 * see docs/recognition-api/README.md for the exact keys.
 */
oneway interface IBenchmarkCallback {
    /** Current stage; Bundle key "stage" holds a short stage name. */
    void onBenchmarkProgress(String sessionId, in Bundle stageInfo);

    /** Final results; see the README for the key table. */
    void onBenchmarkComplete(String sessionId, in Bundle results);
}
