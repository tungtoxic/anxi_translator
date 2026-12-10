package com.anxitranslator.vn.anxi_translator.overlay

import android.content.Context
import android.content.Intent
import android.graphics.RectF
import android.hardware.input.InputManager
import android.provider.Settings
import com.anxitranslator.vn.anxi_translator.capture.CaptureSession
import com.anxitranslator.vn.anxi_translator.capture.EvidenceOverlay

internal class OverlayFailure(val code: String) : RuntimeException(code)

internal data class OverlayState(
    val permissionGranted: Boolean = false,
    val phase: String = "IDLE",
    val bubbleVisible: Boolean = false,
    val selectorVisible: Boolean = false,
    val inlineAlpha: Float = 0f,
    val floatingVisible: Boolean = false,
    val maxAlpha: Float = 0f,
    val roi: RectF? = null,
    val error: String? = null,
) {
    fun toMessage() = mapOf(
        "permissionGranted" to permissionGranted,
        "phase" to phase,
        "bubbleVisible" to bubbleVisible,
        "selectorVisible" to selectorVisible,
        "inlineAlpha" to inlineAlpha.toDouble(),
        // There is one pass-through window. The other windows consume touches inside their bounds.
        "combinedAlpha" to inlineAlpha.toDouble(),
        "maxAlpha" to maxAlpha.toDouble(),
        "floatingVisible" to floatingVisible,
        "roi" to roi?.let {
            mapOf("left" to it.left.toDouble(), "top" to it.top.toDouble(),
                "right" to it.right.toDouble(), "bottom" to it.bottom.toDouble())
        },
        "error" to error,
    )
}

// Updated on the Android main thread. The service owns the windows, including when no UI listens.
internal object OverlaySession {
    @Volatile var state = OverlayState()
        private set
    var owner: OverlayService? = null
    var captureVisible: Boolean? = null
        private set
    var captureRevision = 0L
        private set
    @Volatile var evidenceOverlay: EvidenceOverlay? = null
    private val listeners = linkedSetOf<() -> Unit>()

    fun observe(listener: () -> Unit) { listeners.add(listener) }
    fun removeObserver(listener: () -> Unit) { listeners.remove(listener) }

    fun update(next: OverlayState) {
        if (next == state) return
        state = next
        listeners.toList().forEach { it() }
    }

    fun refreshPermission(context: Context) {
        val granted = Settings.canDrawOverlays(context)
        val maxAlpha = context.getSystemService(InputManager::class.java)
            .getMaximumObscuringOpacityForTouch()
        val revoked = !granted && state.permissionGranted && state.phase != "IDLE"
        update(state.copy(permissionGranted = granted, maxAlpha = maxAlpha))
        if (revoked) {
            CaptureSession.overlayStopped(context, "OVERLAY_PERMISSION_DENIED")
            if (state.phase == "ACTIVE") owner?.finish("OVERLAY_PERMISSION_DENIED")
            else update(state.copy(phase = "STOPPING", error = "OVERLAY_PERMISSION_DENIED"))
        }
    }

    fun captureGate(visible: Boolean?, revision: Long) {
        if (captureVisible == visible && captureRevision == revision) return
        captureVisible = visible
        captureRevision = revision
        owner?.applyCaptureGate(visible, revision)
    }

    fun start(context: Context) {
        refreshPermission(context)
        if (!state.permissionGranted) throw OverlayFailure("OVERLAY_PERMISSION_DENIED")
        if (state.phase != "IDLE") return
        update(state.copy(phase = "STARTING", error = null))
        try {
            context.startForegroundService(Intent(context, OverlayService::class.java))
        } catch (error: RuntimeException) {
            update(state.copy(phase = "IDLE", error = "OVERLAY_START_FAILED"))
            throw OverlayFailure("OVERLAY_START_FAILED")
        }
    }

    fun stop() {
        if (state.phase == "STARTING") {
            // The pending start still has to call startForeground before stopping.
            update(state.copy(phase = "STOPPING"))
        } else if (state.phase == "ACTIVE") {
            owner?.finish()
        }
    }

    fun runCommand(command: String, context: Context) {
        refreshPermission(context)
        if (!state.permissionGranted) throw OverlayFailure("OVERLAY_PERMISSION_DENIED")
        if (state.phase != "ACTIVE") throw OverlayFailure("INVALID_STATE")
        (owner ?: throw OverlayFailure("INVALID_STATE")).command(command)
    }
}
