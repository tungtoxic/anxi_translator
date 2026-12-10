package com.anxitranslator.vn.anxi_translator.capture

import com.anxitranslator.vn.anxi_translator.translation.Product
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import com.anxitranslator.vn.anxi_translator.overlay.OverlayFailure
import com.anxitranslator.vn.anxi_translator.overlay.OverlaySession
import com.anxitranslator.vn.anxi_translator.tracking.TrackingSession
import java.util.UUID

internal enum class CapturePhase { IDLE, CONSENT, STARTING, ACTIVE, STOPPING }

internal data class CaptureFrame(
    val id: Long = 0,
    val timestamp: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    val rotationDegrees: Int = 0,
    val revision: Long = 0,
    val pixelStride: Int = 0,
    val rowStride: Int = 0,
    val contentVisible: Boolean? = null,
    val fixtureReady: Boolean = false,
    val framesPerSecond: Double = 0.0,
    val mappedRoi: List<Int>? = null,
)

internal data class CaptureStatus(
    val phase: CapturePhase = CapturePhase.IDLE,
    val consent: String = "NONE",
    val available: Boolean = false,
    val notificationsAllowed: Boolean = false,
    val session: String? = null,
    val frame: CaptureFrame = CaptureFrame(),
    val evidence: String = "UNVERIFIED",
    val artifact: String? = null,
    val error: String? = null,
) {
    fun message() = mapOf(
        "phase" to phase.name, "consent" to consent, "available" to available,
        "notificationsAllowed" to notificationsAllowed, "session" to session,
        "frameCount" to frame.id, "timestampNanos" to frame.timestamp,
        "width" to frame.width, "height" to frame.height, "rotation" to frame.rotationDegrees,
        "geometryVersion" to frame.revision, "pixelStride" to frame.pixelStride, "rowStride" to frame.rowStride,
        "contentVisible" to frame.contentVisible, "fixtureReady" to frame.fixtureReady,
        "fps" to frame.framesPerSecond, "mappedRoi" to frame.mappedRoi,
        "evidence" to evidence, "artifact" to artifact, "error" to error,
    )
}

// Main-thread state survives activity recreation. The worker never holds an Activity.
internal object CaptureSession {
    const val CONSENT_REQUEST = 2201
    const val NOTIFICATION_REQUEST = 2202
    var status = CaptureStatus()
        private set
    var owner: CaptureService? = null
    private val observers = linkedSetOf<() -> Unit>()
    private var abandonConsent = false

    fun observe(observer: () -> Unit) { observers.add(observer) }
    fun removeObserver(observer: () -> Unit) { observers.remove(observer) }

    private fun update(value: CaptureStatus) {
        if (status == value) return
        status = value
        observers.toList().forEach { it() }
    }

    fun refresh(context: Context) {
        update(status.copy(
            available = context.getSystemService(MediaProjectionManager::class.java) != null,
            notificationsAllowed = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED,
        ))
    }

    @Suppress("DEPRECATION")
    fun request(activity: Activity) {
        if (status.phase != CapturePhase.IDLE) throw OverlayFailure("INVALID_CAPTURE_STATE")
        val manager = activity.getSystemService(MediaProjectionManager::class.java)
            ?: throw OverlayFailure("CAPTURE_UNSUPPORTED")
        abandonConsent = false
        update(status.copy(phase = CapturePhase.CONSENT, consent = "PENDING", session = null,
            frame = CaptureFrame(), evidence = "UNVERIFIED", artifact = null, error = null))
        try {
            activity.startActivityForResult(
                manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForUserChoice()), CONSENT_REQUEST
            )
        } catch (error: RuntimeException) {
            idle("UNAVAILABLE", "CAPTURE_UNSUPPORTED")
            throw OverlayFailure("CAPTURE_UNSUPPORTED")
        }
    }

    fun onConsent(context: Context, result: Int, data: Intent?) {
        if (status.phase != CapturePhase.CONSENT) return
        if (abandonConsent || result != Activity.RESULT_OK || data == null) {
            idle("CANCELLED", null)
            return
        }
        val startsTracking = Product.active || TrackingSession.generation != null
        val autoStartedOverlay = startsTracking && OverlaySession.state.phase == "IDLE"
        if (startsTracking) {
            try {
                OverlaySession.start(context)
            } catch (error: OverlayFailure) {
                idle("ACCEPTED", error.code)
                return
            }
        }
        val session = UUID.randomUUID().toString()
        update(status.copy(phase = CapturePhase.STARTING, consent = "ACCEPTED", session = session))
        OverlaySession.captureGate(false, 0)
        try {
            context.startForegroundService(Intent(context, CaptureService::class.java)
                .putExtra(CaptureService.EXTRA_SESSION, session)
                .putExtra(CaptureService.EXTRA_GRANT, data))
        } catch (error: RuntimeException) {
            if (autoStartedOverlay) OverlaySession.stop()
            idle("ACCEPTED", "CAPTURE_START_FAILED")
            OverlaySession.captureGate(null, 0)
        }
    }

    fun started(service: CaptureService) {
        if (owner === service && status.phase == CapturePhase.STARTING) {
            update(status.copy(phase = CapturePhase.ACTIVE))
        }
    }

    fun report(service: CaptureService, frame: CaptureFrame) {
        if (owner !== service || status.phase != CapturePhase.ACTIVE) return
        OverlaySession.captureGate(frame.contentVisible == true && (Product.active || frame.fixtureReady), frame.revision)
        update(status.copy(frame = frame))
    }

    fun requestStop(error: String? = null) {
        when (status.phase) {
            CapturePhase.CONSENT -> {
                abandonConsent = true
                update(status.copy(consent = "CANCEL_REQUESTED"))
            }
            CapturePhase.STARTING, CapturePhase.ACTIVE -> {
                ending(error)
                owner?.stopCapture()
            }
            else -> Unit
        }
    }

    fun ending(error: String? = null) {
        if (status.phase == CapturePhase.STOPPING) return
        Product.stop()
        TrackingSession.stop()
        update(status.copy(phase = CapturePhase.STOPPING, error = error))
        OverlaySession.captureGate(false, status.frame.revision)
    }

    fun closed(service: CaptureService) {
        if (owner !== service) return
        ending(status.error)
        owner = null
        OverlaySession.stop()
        OverlaySession.captureGate(null, 0)
        idle(status.consent, status.error)
    }

    fun overlayStopped(context: Context, error: String?) {
        if (status.phase == CapturePhase.STARTING || status.phase == CapturePhase.ACTIVE) {
            requestStop(if (Settings.canDrawOverlays(context)) error else "OVERLAY_PERMISSION_DENIED")
        }
    }

    fun export() {
        if (status.phase != CapturePhase.ACTIVE || !status.frame.fixtureReady) {
            update(status.copy(evidence = "CAPTURE_UNSUPPORTED"))
            return
        }
        owner?.export()
    }

    fun evidence(service: CaptureService, result: String, artifact: String? = null) {
        if (owner !== service || status.phase != CapturePhase.ACTIVE) return
        update(status.copy(evidence = result, artifact = artifact ?: status.artifact))
    }

    private fun idle(consent: String, error: String?) {
        Product.stop()
        TrackingSession.stop()
        update(status.copy(phase = CapturePhase.IDLE, consent = consent, session = null,
            frame = CaptureFrame(), error = error))
    }
}
