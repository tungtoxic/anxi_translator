package com.anxitranslator.vn.anxi_translator

import android.content.Intent
import com.anxitranslator.vn.anxi_translator.bridge.NativeBridge
import com.anxitranslator.vn.anxi_translator.capture.CaptureSession
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine

class MainActivity : FlutterActivity() {
    private var nativeBridge: NativeBridge? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        nativeBridge = NativeBridge(this, flutterEngine.dartExecutor.binaryMessenger)
    }

    override fun onResume() {
        super.onResume()
        nativeBridge?.setActivityResumed(true)
    }

    override fun onPause() {
        nativeBridge?.setActivityResumed(false)
        super.onPause()
    }

    @Deprecated("FlutterActivity uses the platform activity-result callback.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == CaptureSession.CONSENT_REQUEST) CaptureSession.onConsent(this, resultCode, data)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == CaptureSession.NOTIFICATION_REQUEST) CaptureSession.refresh(this)
    }

    override fun cleanUpFlutterEngine(flutterEngine: FlutterEngine) {
        nativeBridge?.detach()
        nativeBridge = null
        super.cleanUpFlutterEngine(flutterEngine)
    }
}
