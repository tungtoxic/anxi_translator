package com.anxitranslator.vn.anxi_translator.bridge

import android.os.Build
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel

internal class NativeBridge(messenger: BinaryMessenger) : EventChannel.StreamHandler {
    private val commands = MethodChannel(messenger, "screen_translator/native")
    private val events = EventChannel(messenger, "screen_translator/events")
    private var activityResumed = false
    private var sequence = 0L
    private var eventSink: EventChannel.EventSink? = null

    init {
        commands.setMethodCallHandler { call, result ->
            when {
                call.method != "getCapabilities" && call.method != "getState" ->
                    result.notImplemented()
                call.arguments != null ->
                    result.error("INVALID_ARGUMENT", "This command takes no arguments.", null)
                call.method == "getCapabilities" ->
                    result.success(
                        mapOf("release" to Build.VERSION.RELEASE, "sdkInt" to Build.VERSION.SDK_INT)
                    )
                else -> result.success(stateSnapshot())
            }
        }
        events.setStreamHandler(this)
    }

    fun setActivityResumed(resumed: Boolean) {
        if (activityResumed == resumed) return
        activityResumed = resumed
        sequence++
        emitState()
    }

    override fun onListen(arguments: Any?, sink: EventChannel.EventSink) {
        eventSink = sink
        emitState()
    }

    override fun onCancel(arguments: Any?) {
        eventSink = null
    }

    fun detach() {
        eventSink = null
        events.setStreamHandler(null)
        commands.setMethodCallHandler(null)
    }

    private fun stateSnapshot() = mapOf("activityResumed" to activityResumed, "sequence" to sequence)

    private fun emitState() {
        eventSink?.success(
            mapOf("type" to "stateChanged", "sequence" to sequence, "payload" to stateSnapshot())
        )
    }
}
