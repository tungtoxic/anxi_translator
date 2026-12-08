package com.anxitranslator.vn.anxi_translator.capture

import android.app.Activity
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
import android.graphics.drawable.Icon
import android.os.IBinder
import android.util.Log
import com.anxitranslator.vn.anxi_translator.MainActivity

internal class CaptureService : Service() {
    private var engine: CaptureEngine? = null
    private var closing = false
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) CaptureSession.requestStop("SCREEN_LOCKED")
        }
    }

    override fun onCreate() {
        super.onCreate()
        CaptureSession.owner = this
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            CaptureSession.requestStop()
            if (engine == null) stopCapture()
            return START_NOT_STICKY
        }
        if (engine != null || closing) return START_NOT_STICKY

        try {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            val session = intent?.getStringExtra(EXTRA_SESSION)
            val grant = intent?.getParcelableExtra(EXTRA_GRANT, Intent::class.java)
            intent?.removeExtra(EXTRA_GRANT)
            if (CaptureSession.status.phase != CapturePhase.STARTING ||
                session == null || session != CaptureSession.status.session || grant == null) {
                stopCapture()
            } else {
                engine = CaptureEngine(this, session,
                    started = { CaptureSession.started(this) },
                    metrics = { CaptureSession.report(this, it) },
                    evidence = { status, path -> CaptureSession.evidence(this, status, path) },
                    stopped = { reason -> failOrStop(reason) },
                ).also { it.start(Activity.RESULT_OK, grant) }
            }
        } catch (error: RuntimeException) {
            Log.w("AnxiCapture", "Unable to start projection service", error)
            failOrStop("CAPTURE_START_FAILED")
        }
        return START_NOT_STICKY
    }

    fun export() {
        CaptureSession.evidence(this, "EXPORTING")
        engine?.requestEvidence()
    }

    private fun failOrStop(reason: String?) {
        CaptureSession.ending(reason)
        stopCapture()
    }

    fun stopCapture() {
        if (closing) return
        closing = true
        val current = engine
        engine = null
        if (current != null) current.close(::finishService) else finishService()
    }

    private fun finishService() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        unregisterReceiver(screenOff)
        engine?.close()
        engine = null
        CaptureSession.closed(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Thử nghiệm chụp màn hình P2", NotificationManager.IMPORTANCE_LOW)
        )
        val stop = PendingIntent.getService(this, 170, Intent(this, CaptureService::class.java)
            .setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 170, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Anxi Translator · Capture P2")
            .setContentText("Đang chia sẻ màn hình")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                "Dừng chụp", stop,
            ).build())
            .build()
    }

    companion object {
        const val EXTRA_SESSION = "capture_session"
        const val EXTRA_GRANT = "capture_grant"
        private const val NOTIFICATION_ID = 170
        private const val CHANNEL_ID = "capture_poc"
        private const val ACTION_STOP = "com.anxitranslator.vn.anxi_translator.STOP_CAPTURE"
    }
}
