package com.anxitranslator.vn.anxi_translator.overlay

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.IBinder
import android.util.Log
import com.anxitranslator.vn.anxi_translator.MainActivity
import com.anxitranslator.vn.anxi_translator.capture.CaptureSession
import com.anxitranslator.vn.anxi_translator.tracking.TrackingResult
import com.anxitranslator.vn.anxi_translator.tracking.TrackingDraw
import com.anxitranslator.vn.anxi_translator.tracking.FastMotionUpdate

internal class OverlayService : Service() {
    private var controller: OverlayController? = null
    private var finishing = false
    private val appOps by lazy { getSystemService(AppOpsManager::class.java) }
    private val permissionListener = AppOpsManager.OnOpChangedListener { _, _ ->
        mainExecutor.execute {
            if (OverlaySession.owner === this) OverlaySession.refreshPermission(this)
        }
    }
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) OverlaySession.stop()
        }
    }

    override fun onCreate() {
        super.onCreate()
        OverlaySession.owner = this
        appOps.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, permissionListener)
        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            finish()
            return START_NOT_STICKY
        }
        if (controller != null) return START_NOT_STICKY

        try {
            startForeground(NOTIFICATION_ID, createNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            OverlaySession.refreshPermission(this)
            if (!OverlaySession.state.permissionGranted) {
                finish("OVERLAY_PERMISSION_DENIED")
            } else if (OverlaySession.state.phase != "STARTING") {
                finish()
            } else {
                val windows = OverlayController(this, { finish() }, ::reportWindows) { failWindowOperation(it) }
                controller = windows
                windows.start()
                OverlaySession.update(OverlaySession.state.copy(phase = "ACTIVE"))
            }
        } catch (error: RuntimeException) {
            failWindowOperation(error, "OVERLAY_START_FAILED")
        }
        return START_NOT_STICKY
    }

    fun command(command: String) {
        val windows = controller ?: throw OverlayFailure("INVALID_STATE")
        try {
            when (command) {
                "beginRegionSelection" -> windows.selectRegion()
                "toggleInlineOverlay" -> windows.toggleInline()
                "toggleFloatingWindow" -> windows.toggleFloating()
                else -> throw OverlayFailure("INVALID_STATE")
            }
        } catch (error: OverlayFailure) {
            throw error
        } catch (error: RuntimeException) {
            failWindowOperation(error)
            throw OverlayFailure(OverlaySession.state.error ?: "OVERLAY_WINDOW_FAILED")
        }
    }

    private fun reportWindows(windows: OverlayController) {
        OverlaySession.update(OverlaySession.state.copy(
            bubbleVisible = windows.bubbleVisible,
            selectorVisible = windows.selectorVisible,
            inlineAlpha = windows.inlineAlpha,
            floatingVisible = windows.floatingVisible,
            roi = windows.roi,
        ))
    }

    private fun failWindowOperation(error: RuntimeException, code: String = "OVERLAY_WINDOW_FAILED") {
        Log.w("AnxiOverlay", code, error)
        finish(if (android.provider.Settings.canDrawOverlays(this)) code else "OVERLAY_PERMISSION_DENIED")
    }

    fun finish(error: String? = null) {
        if (finishing) return
        finishing = true
        OverlaySession.update(OverlaySession.state.copy(phase = "STOPPING", error = error ?: OverlaySession.state.error))
        controller?.close()
        controller = null
        CaptureSession.overlayStopped(this, error)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    fun showTracking(result: TrackingResult?, drawn: ((TrackingDraw) -> Unit)? = null): Boolean =
        try {
            controller?.showTracking(result, drawn) == true
        } catch (error: RuntimeException) {
            failWindowOperation(error)
            false
        }

    fun applyCaptureGate(visible: Boolean?, revision: Long) {
        try {
            controller?.applyCaptureGate(visible, revision)
        } catch (error: RuntimeException) {
            failWindowOperation(error)
        }
    }

    fun updateTrackingMotion(update: FastMotionUpdate) {
        controller?.updateTrackingMotion(update)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        try {
            controller?.onGeometryChanged()
        } catch (error: RuntimeException) {
            failWindowOperation(error)
        }
    }

    override fun onDestroy() {
        appOps.stopWatchingMode(permissionListener)
        unregisterReceiver(screenOffReceiver)
        controller?.close()
        controller = null
        if (OverlaySession.owner === this) {
            CaptureSession.overlayStopped(this, null)
            OverlaySession.owner = null
            val state = OverlaySession.state
            OverlaySession.update(OverlayState(
                permissionGranted = android.provider.Settings.canDrawOverlays(this),
                maxAlpha = state.maxAlpha,
                error = state.error,
            ))
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotification(): Notification {
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Lớp phủ thử nghiệm", NotificationManager.IMPORTANCE_LOW)
        )
        val stop = PendingIntent.getService(this, 0,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Anxi Translator · Overlay P1")
            .setContentText("Lớp phủ thử nghiệm đang chạy")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), "Dừng", stop
            ).build())
            .build()
    }

    private companion object {
        const val CHANNEL_ID = "overlay_poc"
        const val NOTIFICATION_ID = 101
        const val ACTION_STOP = "com.anxitranslator.vn.anxi_translator.STOP_OVERLAY"
    }
}
