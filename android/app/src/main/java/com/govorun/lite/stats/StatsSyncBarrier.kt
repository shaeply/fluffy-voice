package com.govorun.lite.stats

/** Serializes local counters with reset acknowledgement and continuity import. */
internal object StatsSyncBarrier {
    val lock = Any()
}
