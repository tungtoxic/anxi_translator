package com.anxitranslator.vn.anxi_translator.bridge

import com.anxitranslator.vn.anxi_translator.translation.Product
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.provider.Settings
import com.anxitranslator.vn.anxi_translator.capture.CapturePhase
import com.anxitranslator.vn.anxi_translator.capture.CaptureSession
import com.anxitranslator.vn.anxi_translator.tracking.TrackingSession
import com.anxitranslator.vn.anxi_translator.overlay.OverlayFailure
import com.anxitranslator.vn.anxi_translator.overlay.OverlaySession
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel

internal class NativeBridge(
    private val activity: Activity,
    messenger: BinaryMessenger,
) : EventChannel.StreamHandler {
    private val commands = MethodChannel(messenger, "screen_translator/native")
    private val events = EventChannel(messenger, "screen_translator/events")
    private val debug = (activity.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    private var activityResumed = false
    private var sequence = 0L
    private var eventSink: EventChannel.EventSink? = null
    private var lastOverlayState = OverlaySession.state
    private val captureChanged: () -> Unit = { dispatchChange("stateChanged") }
    private val overlayChanged: () -> Unit = {
        val state = OverlaySession.state
        val type = when {
            state.permissionGranted != lastOverlayState.permissionGranted -> "permissionsChanged"
            state.roi != lastOverlayState.roi -> "roiChanged"
            else -> "stateChanged"
        }
        lastOverlayState = state
        dispatchChange(type)
    }

    init {
        Product.load(activity)
        run {
            OverlaySession.refreshPermission(activity)
            CaptureSession.refresh(activity)
            lastOverlayState = OverlaySession.state
            OverlaySession.observe(overlayChanged)
            CaptureSession.observe(captureChanged)
            TrackingSession.observe(captureChanged)
        }
        commands.setMethodCallHandler(::handleCommand)
        events.setStreamHandler(this)
    }

    private fun handleCommand(call: MethodCall, result: MethodChannel.Result) {
        val method = call.method
        if (method == "productState" || method == "saveOptions" || method == "startTranslation" || method == "stopTranslation" || method == "overlaySettings") {
            try {
                when(method) {
                    "saveOptions" -> Product.save(activity,call.arguments as Map<*,*>)
                    "startTranslation" -> {
                        require(activityResumed && CaptureSession.status.phase==CapturePhase.IDLE)
                        if (!Settings.canDrawOverlays(activity)) throw OverlayFailure("OVERLAY_PERMISSION_DENIED")
                        Product.active=true
                        Product.status="Chờ chia sẻ ứng dụng"
                        try { CaptureSession.request(activity) } catch(e:Exception) { Product.stop(); throw e }
                    }
                    "stopTranslation" -> { CaptureSession.requestStop(); Product.stop(); OverlaySession.stop() }
                    "overlaySettings" -> activity.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                }
                result.success(Product.options.message()+mapOf("active" to Product.active,"permission" to Settings.canDrawOverlays(activity),
                    "phase" to CaptureSession.status.phase.name, "status" to if (Product.inlineOverflow && Product.options.display=="INLINE") Product.status+" · Đoạn dài: mở Cửa sổ nổi từ AX" else Product.status,
                    "error" to CaptureSession.status.error, "paused" to Product.paused))
            } catch(e:Exception) { result.error((e as? OverlayFailure)?.code ?: "INVALID_ARGUMENT", null,null) }
            return
        }
        if (method != "getCapabilities" && method != "getState" && (!debug || method !in debugCommands)) {
            result.notImplemented()
            return
        }
        if (call.arguments != null) {
            result.error("INVALID_ARGUMENT", "This command takes no arguments.", null)
            return
        }
        try {
            val response = when (method) {
                "getCapabilities" -> mapOf("release" to Build.VERSION.RELEASE, "sdkInt" to Build.VERSION.SDK_INT)
                "getState" -> {
                    if (debug) refreshPermissions()
                    stateSnapshot()
                }
                "openOverlayPermissionSettings" -> {
                    activity.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                    null
                }
                "startOverlay" -> {
                    if (!activityResumed) throw OverlayFailure("INVALID_STATE")
                    OverlaySession.start(activity)
                }
                "stopOverlay" -> OverlaySession.stop()
                "startCapture" -> {
                    if (!activityResumed) throw OverlayFailure("INVALID_CAPTURE_STATE")
                    CaptureSession.request(activity)
                }
                "stopCapture" -> CaptureSession.requestStop()
                "startTracking" -> {
                    if (!activityResumed || CaptureSession.status.phase !in setOf(CapturePhase.IDLE, CapturePhase.ACTIVE))
                        throw OverlayFailure("INVALID_CAPTURE_STATE")
                    if (OverlaySession.state.phase == "STOPPING") throw OverlayFailure("INVALID_STATE")
                    if (!Settings.canDrawOverlays(activity)) throw OverlayFailure("OVERLAY_PERMISSION_DENIED")
                    if (CaptureSession.status.phase == CapturePhase.IDLE) CaptureSession.request(activity)
                    else OverlaySession.start(activity)
                    TrackingSession.start()
                }
                "stopTracking" -> TrackingSession.stop()
                "cycleTrackingRenderMode" -> TrackingSession.cycleRenderMode()
                "requestCaptureNotifications" -> activity.requestPermissions(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS), CaptureSession.NOTIFICATION_REQUEST
                )
                else -> OverlaySession.runCommand(method, activity)
            }
            result.success(if (response is Unit) null else response)
        } catch (error: OverlayFailure) {
            result.error(error.code, null, null)
        } catch (error: RuntimeException) {
            result.error("INTERNAL_ERROR", null, null)
        }
    }

    fun setActivityResumed(resumed: Boolean) {
        if (activityResumed == resumed) return
        activityResumed = resumed
        if (resumed) refreshPermissions()
        dispatchChange("stateChanged")
    }

    override fun onListen(arguments: Any?, sink: EventChannel.EventSink) {
        eventSink = sink
        emitState("stateChanged")
    }

    override fun onCancel(arguments: Any?) { eventSink = null }

    fun detach() {
        run {
            OverlaySession.removeObserver(overlayChanged)
            CaptureSession.removeObserver(captureChanged)
            TrackingSession.removeObserver(captureChanged)
        }
        eventSink = null
        events.setStreamHandler(null)
        commands.setMethodCallHandler(null)
    }

    private fun refreshPermissions() {
        OverlaySession.refreshPermission(activity)
        CaptureSession.refresh(activity)
    }

    private fun stateSnapshot() = buildMap {
        put("activityResumed", activityResumed)
        put("sequence", sequence)
        if (debug) {
            put("overlay", OverlaySession.state.toMessage())
            put("capture", CaptureSession.status.message())
            put("tracking", TrackingSession.message())
        }
    }

    private fun dispatchChange(type: String) {
        sequence++
        emitState(type)
    }

    private fun emitState(type: String) {
        eventSink?.success(mapOf("type" to type, "sequence" to sequence, "payload" to stateSnapshot()))
    }

    private companion object {
        val debugCommands = setOf(
            "openOverlayPermissionSettings", "startOverlay", "stopOverlay",
            "beginRegionSelection", "toggleInlineOverlay", "toggleFloatingWindow",
            "startCapture", "stopCapture", "requestCaptureNotifications", "startTracking", "stopTracking",
            "cycleTrackingRenderMode",
        )
    }
}
