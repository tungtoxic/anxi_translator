package com.anxitranslator.vn.anxi_translator.tracking

import android.os.Trace

internal inline fun <T> trackingTrace(name: String, action: () -> T): T {
    if (!Trace.isEnabled()) return action()
    Trace.beginSection(name)
    return try {
        action()
    } finally {
        Trace.endSection()
    }
}

internal fun reportPatchWork(label: String, work: PatchWork?) {
    if (work == null) return
    for (level in work.candidates.indices) {
        Trace.setCounter("Anxi $label candidates $level", work.candidates[level])
        Trace.setCounter("Anxi $label samples $level", work.samples[level])
    }
    Trace.setCounter("Anxi $label template samples", work.initializedSamples)
    Trace.setCounter("Anxi $label score array bytes", work.scoreBufferBytes)
}
