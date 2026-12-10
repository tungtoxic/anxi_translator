package com.anxitranslator.vn.anxi_translator.capture

import com.anxitranslator.vn.anxi_translator.translation.Product
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.WindowManager
import com.anxitranslator.vn.anxi_translator.overlay.OverlaySession
import com.anxitranslator.vn.anxi_translator.tracking.FixtureSeed
import com.anxitranslator.vn.anxi_translator.tracking.TrackingPipeline
import com.anxitranslator.vn.anxi_translator.tracking.TrackingSession
import com.anxitranslator.vn.anxi_translator.tracking.trackingTrace
import java.util.concurrent.atomic.AtomicBoolean

internal class CaptureEngine(
    private val context: Context,
    private val session: String,
    private val started: () -> Unit,
    private val metrics: (CaptureFrame) -> Unit,
    private val evidence: (String, String?) -> Unit,
    private val stopped: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("AnxiProjection").apply { start() }
    private val worker = Handler(thread.looper)
    private val closing = AtomicBoolean(false)
    private val displayManager = context.getSystemService(DisplayManager::class.java)
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var callbackRegistered = false
    private var fixtureRegistered = false
    private var status = CaptureFrame()
    private var fixture: FixtureGeometry? = null
    private var fixtureSeenAt = 0L
    private var probe: FrameProbe? = null
    private var lastProbeAt = 0L
    private var lastReportAt = 0L
    private var windowStartedAt = 0L
    private var sampleFrames = 0
    private var burst: EvidenceBurst? = null
    private var failureReported = false
    private var tracking: TrackingPipeline? = null
    private val initialTranslationRequest = Product.trigger.get()
    private var product: com.anxitranslator.vn.anxi_translator.translation.ProductEngine? = null
    private var markerChecked = 0L
    private var seed: FixtureSeed? = null

    private val fixtureReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == FixtureSeed.ACTION) {
                if (seed == null) seed = FixtureSeed.read(intent)
                return
            }
            val rect = intent.getIntArrayExtra("screen")
            val valid = intent.getBooleanExtra("valid", false)
            val current = if (valid && rect?.size == 4) FixtureGeometry(
                Bounds(rect[0].toDouble(), rect[1].toDouble(), rect[2].toDouble(), rect[3].toDouble()),
                intent.getIntExtra("rotation", -1), intent.getIntExtra("density", 0),
            ) else null
            fixtureSeenAt = SystemClock.elapsedRealtime()
            if (current != fixture) {
                fixture = current
                invalidateGeometry()
            }
        }
    }

    private val callback = object : MediaProjection.Callback() {
        override fun onStop() { fail("CAPTURE_REVOKED") }

        override fun onCapturedContentVisibilityChanged(isVisible: Boolean) {
            if (closing.get() || status.contentVisible == isVisible) return
            status = status.copy(contentVisible = isVisible, fixtureReady = false, mappedRoi = null)
            probe = null
            lastProbeAt = 0
            if (!isVisible) {
                product?.invalidate()
                tracking?.invalidate()
                failEvidence("CAPTURE_UNSUPPORTED")
            }
            publish(force = true)
        }

        override fun onCapturedContentResize(width: Int, height: Int) {
            if (closing.get()) return
            try {
                resize(width, height)
            } catch (error: RuntimeException) {
                Log.w("AnxiCapture", "Resize failed", error)
                fail("CAPTURE_GEOMETRY_FAILED")
            }
        }
    }

    fun start(code: Int, grant: Intent) {
        worker.post {
            if (closing.get()) return@post
            try {
                val physical = physicalDisplay()
                val area = context.createDisplayContext(physical)
                    .getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
                val manager = context.getSystemService(MediaProjectionManager::class.java)
                val sessionProjection = checkNotNull(manager.getMediaProjection(code, grant))
                projection = sessionProjection
                sessionProjection.registerCallback(callback, worker)
                callbackRegistered = true
                context.registerReceiver(fixtureReceiver, IntentFilter(FixtureProbe.GEOMETRY_ACTION).apply {
                    addAction(FixtureSeed.ACTION)
                },
                    FixtureProbe.GEOMETRY_PERMISSION, worker, Context.RECEIVER_EXPORTED)
                fixtureRegistered = true

                val initial = newReader(area.width(), area.height())
                reader = initial
                status = status.copy(width = initial.width, height = initial.height, revision = 1,
                    rotationDegrees = physical.rotation * 90)
                display = checkNotNull(sessionProjection.createVirtualDisplay("Anxi P2",
                    initial.width, initial.height, physicalDensity(), DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    initial.surface, null, worker))
                main.post { if (!closing.get()) started() }
                publish(force = true)
            } catch (error: RuntimeException) {
                Log.w("AnxiCapture", "Projection initialization failed", error)
                fail(if (error is SecurityException) "CAPTURE_DENIED" else "CAPTURE_START_FAILED")
            }
        }
    }

    private fun newReader(width: Int, height: Int): ImageReader {
        require(width > 0 && height > 0 && width.toLong() * height <= 12_000_000)
        return ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3).apply {
            setOnImageAvailableListener(::readLatest, worker)
        }
    }

    private fun resize(width: Int, height: Int) {
        val currentDisplay = display ?: return
        val rotation = physicalDisplay().rotation * 90
        if (status.width == width && status.height == height && rotation == status.rotationDegrees) return
        val replacement = newReader(width, height)
        try {
            currentDisplay.setSurface(null)
            currentDisplay.resize(width, height, physicalDensity())
            currentDisplay.setSurface(replacement.surface)
        } catch (error: RuntimeException) {
            replacement.close()
            throw error
        }
        reader?.close()
        reader = replacement
        status = status.copy(width = width, height = height, rotationDegrees = rotation,
            timestamp = 0, pixelStride = 0, rowStride = 0)
        invalidateGeometry()
    }

    fun close(onClosed: () -> Unit = {}) {
        if (!closing.compareAndSet(false, true)) return
        worker.post {
            burst = null
            product?.close()
            tracking?.close()
            tracking = null
            if (fixtureRegistered) context.unregisterReceiver(fixtureReceiver)
            reader?.setOnImageAvailableListener(null, null)
            display?.release()
            display = null
            reader?.close()
            reader = null
            projection?.let {
                if (callbackRegistered) it.unregisterCallback(callback)
                it.stop()
            }
            projection = null
            thread.quitSafely()
            main.post(onClosed)
        }
    }

    private fun readLatest(source: ImageReader) = trackingTrace("Anxi capture callback") {
        readLatestFrame(source)
    }

    private fun readLatestFrame(source: ImageReader) {
        if (closing.get() || source !== reader || failureReported) return
        try {
            val acquiredImage = trackingTrace("Anxi acquire image") { source.acquireLatestImage() }
            val acquiredNanos = SystemClock.elapsedRealtimeNanos()
            val publishOwnedFrame = trackingTrace("Anxi image held") {
                acquiredImage?.use { image ->
                    if (android.os.Trace.isEnabled()) android.os.Trace.setCounter(
                        "Anxi image age ns", acquiredNanos - image.timestamp)
                    val now = SystemClock.elapsedRealtime()
                    val rotation = physicalDisplay().rotation * 90
                    if (rotation != status.rotationDegrees) {
                        status = status.copy(rotationDegrees = rotation)
                        invalidateGeometry()
                    }
                    val plane = image.planes.firstOrNull() ?: return
                    val pixels = RgbaPlane(plane.buffer, image.width, image.height, plane.pixelStride, plane.rowStride)
                    sampleFrames++
                    tracking?.arrived()
                    if (windowStartedAt == 0L) windowStartedAt = now
                    val interval = now - windowStartedAt
                    status = status.copy(id = status.id + 1, timestamp = SystemClock.elapsedRealtimeNanos(),
                        pixelStride = plane.pixelStride, rowStride = plane.rowStride)
                    if (interval >= 1000) {
                        status = status.copy(framesPerSecond = sampleFrames * 1000.0 / interval)
                        sampleFrames = 0
                        windowStartedAt = now
                    }
                    if (Product.active) {
                        if (status.contentVisible == true &&
                            !OverlaySession.state.selectorVisible && !Product.paused) {
                            if (now-markerChecked >= 90) {
                                markerChecked=now
                                if (pixels.containsBubbleMarker()) { fail("CAPTURE_NOT_CLEAN"); return@use null }
                                offerProduct(pixels)
                            }
                        }
                        publish()
                        return@use null
                    }
                    val geometry = fixture?.takeIf { now - fixtureSeenAt < 1500 && it.rotation * 90 == rotation }
                    if (now - lastProbeAt >= 150) {
                        lastProbeAt = now
                        val before = status.fixtureReady
                        probe = if (status.contentVisible == true && geometry != null) {
                            FixtureProbe.sample(pixels, geometry, status.revision)
                        } else null

                        // Even if full-display capture includes the distinctive overlay marker, keep the
                        // preview visible on the identified fixture so the capture failure is observable.
                        status = status.copy(fixtureReady = probe != null)
                        publish(force = before != status.fixtureReady)
                        if (burst != null) collectEvidence(pixels, image.timestamp)
                    }
                    val frameProbe = probe
                    val anchors = seed
                    if (TrackingSession.generation != null && status.contentVisible == true &&
                        frameProbe != null && !frameProbe.overlayPresent && anchors != null &&
                        anchors.screen == frameProbe.mapper.fixture.safeScreen &&
                        FixtureProbe.hasFixtureMarkers(pixels, frameProbe.mapper)) {
                        val pipeline = tracking ?: TrackingPipeline(context, session).also { tracking = it }
                        pipeline.offer(pixels, frameProbe.mapper, anchors, status.id, image.timestamp,
                            if (TrackingSession.renderMode.usesOwnedFrames)
                                acquiredNanos else status.timestamp)
                    } else null
                }
            }
            publishOwnedFrame?.invoke()
            val pending = burst
            if (pending != null && pending.complete) {
                burst = null
                if (closing.get()) return
                val saved = pending.save(context.filesDir, session) { OverlaySession.evidenceOverlay?.token }
                notifyEvidence(if (saved != null) "EXPORTED_FOR_REVIEW" else "CAPTURE_UNSUPPORTED", saved)
            }
        } catch (error: RuntimeException) {
            Log.w("AnxiCapture", "ImageReader frame failed", error)
            fail("CAPTURE_FRAME_FAILED")
        }
    }

    private fun offerProduct(pixels: RgbaPlane) {
        val metrics=context.createDisplayContext(physicalDisplay()).getSystemService(WindowManager::class.java).maximumWindowMetrics
        val full=metrics.bounds
        val safe=android.graphics.Rect(full)
        val i=metrics.windowInsets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
        safe.inset(i.left,i.top,i.right,i.bottom)
        val screen=Bounds(safe.left.toDouble(),safe.top.toDouble(),safe.right.toDouble(),safe.bottom.toDouble())
        val delta=pixels.height-safe.height()
        if (pixels.width!=full.width() || delta !in listOf(0,i.top,i.bottom,i.top+i.bottom)) {
            Product.status="Hãy dùng ứng dụng nguồn toàn màn hình"
            return
        }
        val top=if (delta==i.top+i.bottom || delta==i.top) i.top else 0
        val capture=Bounds(screen.left,top.toDouble(),screen.right,(top+safe.height()).toDouble())
        val region=OverlaySession.state.roi?.takeIf { Product.options.mode=="REGION" }?.let {
            screen.project(Bounds(it.left.toDouble(),it.top.toDouble(),it.right.toDouble(),it.bottom.toDouble()))
        }
        val engine=product ?: com.anxitranslator.vn.anxi_translator.translation.ProductEngine(session, initialTranslationRequest).also { product=it }
        engine.offer(pixels,screen,capture,status.id,status.revision,region)
    }

    private fun invalidateGeometry() {
        product?.invalidate()
        if (seed?.screen != fixture?.safeScreen) seed = null
        tracking?.invalidate()
        probe = null
        lastProbeAt = 0
        status = status.copy(revision = status.revision + 1, fixtureReady = false, mappedRoi = null)
        failEvidence("COORDINATE_MAPPING_UNCERTAIN")
        publish(force = true)
    }

    fun requestEvidence() {
        worker.post {
            if (closing.get() || failureReported || burst != null) return@post
            val overlay = OverlaySession.evidenceOverlay
            val mapper = probe?.mapper
            if (overlay == null || mapper == null || status.contentVisible != true ||
                overlay.revision != mapper.revision || !overlay.coversFixtureSource(mapper.fixture.safeScreen)) {
                notifyEvidence("COORDINATE_MAPPING_UNCERTAIN", null)
                return@post
            }
            val pending = EvidenceBurst(overlay, status.id, SystemClock.elapsedRealtimeNanos())
            burst = pending
            worker.postDelayed({ if (burst === pending) failEvidence("CAPTURE_UNSUPPORTED") }, 7000)
        }
    }

    private fun collectEvidence(pixels: RgbaPlane, sourceTimestamp: Long) {
        val pending = burst ?: return
        val frameProbe = probe
        if (OverlaySession.evidenceOverlay?.token != pending.overlay.token || frameProbe == null ||
            frameProbe.mapper.revision != pending.overlay.revision || status.contentVisible != true) {
            failEvidence("COORDINATE_MAPPING_UNCERTAIN")
            return
        }
        if (frameProbe.overlayPresent) {
            failEvidence("CAPTURE_NOT_CLEAN")
            return
        }
        val crop = pending.overlay.roi?.let { frameProbe.mapper.mapRoi(it, pending.overlay.revision) }
        status = status.copy(mappedRoi = crop?.toPixels())
        pending.collect(status, sourceTimestamp, frameProbe, pixels, crop)
    }

    private fun failEvidence(code: String) {
        if (burst == null) return
        burst = null
        notifyEvidence(code, null)
    }

    private fun notifyEvidence(result: String, path: String?) {
        main.post { if (!closing.get()) evidence(result, path) }
    }

    private fun publish(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastReportAt < 350) return
        lastReportAt = now
        val frame = status
        main.post { if (!closing.get()) metrics(frame) }
    }

    private fun fail(reason: String) {
        if (failureReported || closing.get()) return
        failureReported = true
        main.post { if (!closing.get()) stopped(reason) }
    }

    private fun physicalDisplay(): Display = checkNotNull(displayManager.getDisplay(Display.DEFAULT_DISPLAY))

    private fun physicalDensity(): Int =
        context.createDisplayContext(physicalDisplay()).resources.displayMetrics.densityDpi
}
