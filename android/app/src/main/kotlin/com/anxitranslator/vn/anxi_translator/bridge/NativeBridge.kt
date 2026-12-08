package com.anxitranslator.vn.anxi_translator.bridge

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.provider.Settings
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
        if (debug) {
            OverlaySession.refreshPermission(activity)
            lastOverlayState = OverlaySession.state
            OverlaySession.observe(overlayChanged)
        }
        commands.setMethodCallHandler(::handleCommand)
        events.setStreamHandler(this)
    }

    private fun handleCommand(call: MethodCall, result: MethodChannel.Result) {
        val method = call.method
        if (method != "getCapabilities" && method != "getState" && (!debug || method !in overlayCommands)) {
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
                    if (debug) OverlaySession.refreshPermission(activity)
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
        if (debug && resumed) OverlaySession.refreshPermission(activity)
        dispatchChange("stateChanged")
    }

    override fun onListen(arguments: Any?, sink: EventChannel.EventSink) {
        eventSink = sink
        emitState("stateChanged")
    }

    override fun onCancel(arguments: Any?) { eventSink = null }

    fun detach() {
        if (debug) OverlaySession.removeObserver(overlayChanged)
        eventSink = null
        events.setStreamHandler(null)
        commands.setMethodCallHandler(null)
    }

    private fun stateSnapshot() = buildMap {
        put("activityResumed", activityResumed)
        put("sequence", sequence)
        if (debug) put("overlay", OverlaySession.state.toMessage())
    }

    private fun dispatchChange(type: String) {
        sequence++
        emitState(type)
    }

    private fun emitState(type: String) {
        eventSink?.success(mapOf("type" to type, "sequence" to sequence, "payload" to stateSnapshot()))
    }

    private companion object {
        val overlayCommands = setOf(
            "openOverlayPermissionSettings", "startOverlay", "stopOverlay",
            "beginRegionSelection", "toggleInlineOverlay", "toggleFloatingWindow",
        )
    }
}
