package com.anxitranslator.vn.anxi_translator.tracking

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.anxitranslator.vn.anxi_translator.capture.Bounds
import com.anxitranslator.vn.anxi_translator.capture.CapturePhase
import com.anxitranslator.vn.anxi_translator.capture.CaptureSession
import com.anxitranslator.vn.anxi_translator.capture.CoordinateMapper
import com.anxitranslator.vn.anxi_translator.capture.RgbaPlane
import com.anxitranslator.vn.anxi_translator.overlay.OverlaySession
import java.io.BufferedWriter
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

internal data class TrackingResult(
    val session: String,
    val generation: Long,
    val revision: Long,
    val frameId: Long,
    val imageNanos: Long,
    val acquireNanos: Long,
    val processingNanos: Long,
    val prepareNanos: Long,
    val mailboxNanos: Long,
    val fixtureDrawIndex: Int?,
    val geometry: TrackingGeometry,
    val blocks: List<TrackedBlock>,
    val acquired: Long,
    val offered: Long,
    val replaced: Long,
    val motion: VerticalMotion,
    val renderMode: TrackingRenderMode = TrackingRenderMode.HOLD,
    val fastAnchor: FastMotionFrame? = null,
    val latestFast: FastMotionUpdate? = null,
    val movingIds: Set<String> = emptySet(),
)

internal class FixtureSeed(val screen: Bounds, val body: Bounds, val anchors: List<TrackAnchor>) {
    companion object {
        const val ACTION = "com.anxitranslator.vn.overlayfixture.TRACKING_SEED"
        const val PACKAGE = "com.anxitranslator.vn.overlayfixture"

        private val translations = listOf(
            "Bản đồ và ngọn đèn",
            "Mara thấy ngọn đèn trên cầu. Nó vẫn cháy khi sương tràn lên từ bờ sông.",
            "Cô bỏ lá thư vào túi rồi men theo con đường cũ dẫn về phía bến tàu.",
            "Trong căn nhà cuối phố, một người lạ đang đợi bên khung cửa sổ.",
            "Lúc bình minh, gió đổi chiều và những cánh buồm đỏ trôi ra biển.",
        )
        private val planarTranslations = listOf(
            "Tập bản đồ những con đường đã mất",
            "Qua làn sương dày, Mara thấy ngọn đèn. Cây cầu im lìm.",
            "Một lá thư niêm phong nằm dưới phiến đá. Cô quay ra biển.",
            "Ở căn nhà cuối cùng, một người lạ dõi mắt theo con đường.",
            "Lúc bình minh, cánh buồm đón ánh sáng đầu tiên. Gió đã đổi chiều.",
        )

        fun read(intent: Intent): FixtureSeed? {
            val screen = intent.getIntArrayExtra("screen")?.asBounds() ?: return null
            val body = intent.getIntArrayExtra("body")?.asBounds() ?: return null
            val positions = intent.getIntArrayExtra("blocks") ?: return null
            val translations = if (intent.getBooleanExtra("planar", false)) planarTranslations else translations
            if (screen.overlap(body) != body || positions.size != translations.size * 4) return null
            val anchors = translations.mapIndexed { index, text ->
                val bounds = positions.copyOfRange(index * 4, index * 4 + 4).asBounds() ?: return null
                if (screen.overlap(bounds) != bounds) return null
                TrackAnchor(if (index == 0) "title" else "paragraph-$index", text, bounds, index == 0)
            }
            return FixtureSeed(screen, body, anchors)
        }

        private fun IntArray.asBounds(): Bounds? = if (size == 4 && this[0] < this[2] && this[1] < this[3])
            Bounds(this[0].toDouble(), this[1].toDouble(), this[2].toDouble(), this[3].toDouble()) else null
    }
}

// Accessed on the projection thread. The processor owns only copies, never an ImageReader buffer.
internal class TrackingPipeline(context: Context, private val session: String) {
    private val directory = File(context.filesDir, "p3-evidence/$session")
    private val thread = HandlerThread("AnxiTracking").apply { start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val mailbox = AtomicReference<Input?>()
    private val latest = AtomicReference<TrackingResult?>()
    private val latestFast = AtomicReference<FastMotionUpdate?>()
    private var fastCapture: FastCaptureMotion? = null
    private var fastPlanar: FastPlanarMotion? = null
    private var fastStream = 0L
    private var nextFastOffer = 0L
    private var captured = 0L
    private var offered = 0L
    private var replaced = 0L
    private var nextOffer = 0L
    private var tracker: VerticalTracker? = null
    private var planar: PlanarTracker? = null
    private var motion = VerticalMotionEstimator()
    private var lastKey: Triple<Long, Long, Boolean>? = null
    private var originalSaved = false
    private var overlaySampleTaken = false
    @Volatile private var drawnRevision = 0L
    private var writer: BufferedWriter? = null
    private var drawWriter: BufferedWriter? = null
    private var fastWriter: BufferedWriter? = null
    private var rows = 0
    private var drawRows = 0
    private var fastRows = 0
    private val pending = ArrayDeque<RenderSample>()
    private val pendingFast = ArrayDeque<FastMotionUpdate>()
    private var drainScheduled = false
    private var traceDropped = 0
    private var fastTraceDropped = 0
    @Volatile private var closed = false

    private data class Input(
        val generation: Long, val revision: Long, val frameId: Long, val imageNanos: Long,
        val acquireNanos: Long, val geometry: TrackingGeometry, val seed: FixtureSeed,
        val frame: GrayFrame, val snapshot: Snapshot?, val prepared: Long, val prepareCost: Long,
        val acquired: Long, val offered: Long, val replaced: Long, val fixtureDrawIndex: Int?,
        val fastAnchor: FastMotionFrame?,
        val mode: TrackingRenderMode,
    )

    private data class Snapshot(val name: String, val pixels: IntArray, val width: Int, val height: Int)
    private data class RenderSample(val result: TrackingResult, val update: Long, val draw: TrackingDraw)

    fun arrived() { captured++ }

    fun offer(pixels: RgbaPlane, mapper: CoordinateMapper, seed: FixtureSeed, id: Long,
              imageNanos: Long, acquireNanos: Long) {
        val generation = TrackingSession.generation ?: return
        if (closed) return
        val preciseDue = acquireNanos >= nextOffer
        val mode = TrackingSession.renderMode
        val fastDue = (mode == TrackingRenderMode.DUAL || mode == TrackingRenderMode.DUAL_2D) &&
            (preciseDue || acquireNanos >= nextFastOffer)
        if (!preciseDue && !fastDue) return
        val safe = mapper.fixture.safeScreen
        if (safe != seed.screen) return
        val geometry = TrackingGeometry(mapper.safeCapture, safe, seed.body)
        val fastAnchor = if (fastDue) offerFast(pixels, geometry, seed, mapper.revision, generation,
            id, imageNanos, acquireNanos, mode == TrackingRenderMode.DUAL_2D) else null
        if (!preciseDue) return
        val period = 66_666_667L
        nextOffer = if (acquireNanos - nextOffer >= period) acquireNanos + period else nextOffer + period
        val step = GrayFrame.STEP
        val width = pixels.width / step
        val height = pixels.height / step
        val before = SystemClock.elapsedRealtimeNanos()
        val gray = pixels.copyLuma(step)
        val copied = SystemClock.elapsedRealtimeNanos()
        val name = when {
            !originalSaved -> {
                originalSaved = true
                "original.png"
            }
            !overlaySampleTaken && drawnRevision == mapper.revision -> {
                overlaySampleTaken = true
                "overlay-active-input.png"
            }
            else -> null
        }
        val snapshot = name?.let { Snapshot(it, pixels.copyPixels(), pixels.width, pixels.height) }
        if (mailbox.get() != null) replaced++
        val frame = Input(generation, mapper.revision, id, imageNanos, acquireNanos,
            geometry, seed, GrayFrame(width, height, gray),
            snapshot, SystemClock.elapsedRealtimeNanos(), copied - before, captured, ++offered, replaced,
            FixtureTrace.readDrawIndex(pixels, mapper.safeCapture), fastAnchor, mode)
        mailbox.set(frame)
        worker.removeCallbacks(process)
        worker.post(process)
    }

    private fun offerFast(pixels: RgbaPlane, geometry: TrackingGeometry, seed: FixtureSeed,
                          revision: Long, generation: Long, id: Long, image: Long, acquire: Long,
                          usePlanar: Boolean): FastMotionFrame? {
        val before = SystemClock.elapsedRealtimeNanos()
        val key = if (usePlanar) fastPlanar?.key else fastCapture?.key
        if (key == null || key.revision != revision || key.generation != generation ||
            !usePlanar && acquire - nextFastOffer > 500_000_000L) {
            val updatedKey = MotionKey(session, generation, revision, ++fastStream)
            if (usePlanar) {
                fastCapture = null
                fastPlanar = FastPlanarMotion(updatedKey, geometry, seed.anchors)
            } else {
                fastPlanar = null
                val anchor = seed.anchors.firstOrNull { !it.fixed } ?: return null
                val text = Bounds(anchor.screen.left, seed.body.top, anchor.screen.right, seed.body.bottom)
                if (seed.body.overlap(text) == null) return null
                fastCapture = FastCaptureMotion(updatedKey, TextRowSampler(geometry, text, pixels.width, pixels.height))
            }
            nextFastOffer = 0L
        }
        val period = 33_333_333L
        if (acquire >= nextFastOffer) {
            nextFastOffer = if (acquire - nextFastOffer >= period) acquire + period else nextFastOffer + period
        }
        val frame = if (usePlanar) checkNotNull(fastPlanar).read(pixels, id, image, acquire)
            else checkNotNull(fastCapture).read(pixels, id, image, acquire)
        val finished = SystemClock.elapsedRealtimeNanos()
        val update = FastMotionUpdate(frame, fastCapture?.jumpFrameId ?: 0L, finished - before,
            fastPlanar?.profileBytes ?: checkNotNull(fastCapture).profileBytes, finished)
        latestFast.set(update)
        main.removeCallbacks(renderFast)
        main.post(renderFast)
        synchronized(pending) {
            if (pendingFast.size >= 96) {
                pendingFast.removeFirst()
                fastTraceDropped++
            }
            pendingFast.addLast(update)
            scheduleDrain()
        }
        return frame
    }

    private val process = Runnable {
        val input = mailbox.getAndSet(null) ?: return@Runnable
        if (closed || input.generation != TrackingSession.generation) return@Runnable
        val before = SystemClock.elapsedRealtimeNanos()
        val usePlanar = input.mode == TrackingRenderMode.DUAL_2D
        val key = Triple(input.generation, input.revision, usePlanar)
        if (lastKey != key) {
            tracker = if (usePlanar) null else VerticalTracker(input.geometry, input.seed.anchors)
            planar = if (usePlanar) PlanarTracker(input.geometry, input.seed.anchors, fast = false) else null
            motion = VerticalMotionEstimator()
            lastKey = key
        }
        val blocks = if (usePlanar) {
            val positions = checkNotNull(planar).match(input.frame.width, input.frame.height,
                input.acquireNanos, input.fastAnchor?.vector?.positions.orEmpty(), input.frame::get).positions
            input.seed.anchors.map { anchor ->
                val found = positions[anchor.id]
                if (found == null) TrackedBlock(anchor, TrackState.REACQUIRING, null, 0.0)
                else TrackedBlock(anchor, TrackState.TRACKING, if (anchor.fixed) anchor.screen
                    else input.geometry.screenTranslation(found.cv).apply(anchor.screen), 1 - found.score)
            }
        } else checkNotNull(tracker).update(input.frame, input.acquireNanos)
        val movement = motion.estimate(blocks, input.imageNanos, input.acquireNanos)
        val finished = SystemClock.elapsedRealtimeNanos()
        val result = TrackingResult(session, input.generation, input.revision, input.frameId,
            input.imageNanos, input.acquireNanos, finished - before, input.prepareCost, before - input.prepared,
            input.fixtureDrawIndex, input.geometry, blocks,
            input.acquired, input.offered, input.replaced, movement, renderMode = input.mode, fastAnchor = input.fastAnchor,
            movingIds = blocks.filter { !it.anchor.fixed && it.state == TrackState.TRACKING && it.confidence >= .80 }
                .mapTo(mutableSetOf()) { it.anchor.id })
        latest.set(result)
        main.removeCallbacks(render)
        main.post(render)
        input.snapshot?.let(::saveOriginal)
    }

    private val render = Runnable {
        if (!closed) latest.getAndSet(null)?.let { result ->
            TrackingSession.deliver(result.copy(latestFast = latestFast.get())) { update, draw ->
                if (draw.shown.isNotEmpty()) drawnRevision = result.revision
                enqueueTrace(RenderSample(result, update, draw))
            }
        }
    }

    private val renderFast = Runnable {
        if (!closed) latestFast.get()?.let(TrackingSession::deliverFast)
    }

    private fun enqueueTrace(sample: RenderSample) {
        if (closed) return
        synchronized(pending) {
            if (pending.size >= 192) {
                pending.removeFirst()
                traceDropped++
            }
            pending.addLast(sample)
            scheduleDrain()
        }
    }

    private fun scheduleDrain() {
        if (!drainScheduled) {
            drainScheduled = true
            worker.postDelayed(::drainTrace, 250)
        }
    }

    private fun drainTrace() {
        val (batch, dropped, fastBatch) = synchronized(pending) {
            val snapshot = Triple(pending.toList(), traceDropped, pendingFast.toList() to fastTraceDropped)
            pending.clear()
            pendingFast.clear()
            drainScheduled = false
            snapshot
        }
        try {
            for ((result, update, draw) in batch) {
                if (draw.firstForResult) record(result, draw.shown, update, draw.timeNanos)
                if (draw.timeNanos > 0 && drawRows < 18_000) {
                    val output = drawWriter ?: openDrawWriter().also { drawWriter = it }
                    output.appendLine(listOf(result.session, result.revision, result.frameId, draw.mode.name,
                        draw.timeNanos, draw.shiftY, draw.shown.joinToString("|"), draw.shifted.joinToString("|"),
                        dropped, result.generation, result.imageNanos, draw.fast?.frameId ?: "",
                        draw.fast?.referenceNanos ?: "", draw.fast?.speed ?: "", draw.fast?.confidence ?: "",
                        draw.observedY, draw.extrapolatedY, draw.fusionReason, draw.shiftX, draw.observedX,
                        draw.extrapolatedX, draw.fast?.vector?.velocity?.x ?: "", draw.hidden.joinToString("|")).joinToString(","))
                    drawRows++
                }
            }
            val (motionSamples, droppedMotion) = fastBatch
            if (motionSamples.isNotEmpty() && fastRows < 18_000) {
                val output = fastWriter ?: openFastWriter().also { fastWriter = it }
                for (update in motionSamples) {
                    val m = update.frame
                    output.appendLine(listOf(m.key.session, m.key.generation, m.key.revision, m.key.stream,
                        m.epoch, m.frameId, m.referenceNanos, m.acquireNanos, update.publishNanos,
                        m.displacement, m.cumulative, m.speed, m.confidence, m.status.name, m.intervalNanos,
                        m.droppedCaptures, update.costNanos, update.profileBytes, droppedMotion,
                        m.vector?.measured?.x ?: "", m.vector?.cumulative?.x ?: "", m.vector?.velocity?.x ?: "",
                        m.vector?.support?.joinToString("|") ?: "").joinToString(","))
                    fastRows++
                }
                output.flush()
            }
            drawWriter?.flush()
        } catch (error: IOException) { reportIo(error) }
    }

    fun invalidate() {
        mailbox.set(null)
        latest.set(null)
        latestFast.set(null)
        fastCapture = null
        fastPlanar = null
        worker.post { lastKey = null }
    }

    fun close() {
        closed = true
        mailbox.set(null)
        latest.set(null)
        latestFast.set(null)
        main.removeCallbacks(render)
        main.removeCallbacks(renderFast)
        worker.removeCallbacks(process)
        worker.post {
            drainTrace()
            try { writer?.close() } catch (error: IOException) { reportIo(error) }
            try { drawWriter?.close() } catch (error: IOException) { reportIo(error) }
            try { fastWriter?.close() } catch (error: IOException) { reportIo(error) }
            thread.quitSafely()
        }
    }

    private fun record(result: TrackingResult, shown: Set<String>, update: Long, draw: Long) {
        if (rows >= 9_000) return
        try {
            val output = writer ?: openWriter().also { writer = it }
            for (block in result.blocks) {
                val bounds = block.screen
                output.appendLine(listOf(result.session, result.generation, result.revision, result.frameId, result.imageNanos,
                    result.acquireNanos, result.processingNanos, result.prepareNanos, result.mailboxNanos,
                    result.fixtureDrawIndex, update, draw, result.acquired, result.offered,
                    result.replaced, block.anchor.id, block.state.name, block.confidence, block.anchor.id in shown,
                    bounds?.left, bounds?.top, bounds?.right, bounds?.bottom).joinToString(",") { it?.toString() ?: "" })
            }
            if (++rows % 10 == 0) output.flush()
        } catch (error: IOException) { reportIo(error) }
    }

    private fun openWriter(): BufferedWriter {
        directory.mkdirs()
        return File(directory, "predictions.csv").bufferedWriter().apply {
            appendLine("session,generation,revision,frame,image_ns,acquire_ns,processing_ns,prepare_ns,mailbox_ns,fixture_draw_index,update_ns,draw_ns,acquired,offered,replaced,id,state,confidence,shown,left,top,right,bottom")
        }
    }

    private fun openDrawWriter(): BufferedWriter {
        directory.mkdirs()
        return File(directory, "render.csv").bufferedWriter().apply {
            appendLine("session,revision,frame,mode,draw_ns,shift_y,shown_ids,shifted_ids,trace_dropped,generation,anchor_image_ns,fast_frame,fast_reference_ns,fast_speed,fast_confidence,observed_y,extrapolated_y,fusion,shift_x,observed_x,extrapolated_x,velocity_x,hidden_ids")
        }
    }

    private fun openFastWriter(): BufferedWriter {
        directory.mkdirs()
        return File(directory, "fast-motion.csv").bufferedWriter().apply {
            appendLine("session,generation,revision,stream,epoch,frame,reference_ns,acquire_ns,publish_ns,displacement_y,cumulative_y,speed,confidence,status,interval_ns,skipped_acquired,cost_ns,profile_bytes,trace_dropped,displacement_x,cumulative_x,velocity_x,supported_ids")
        }
    }

    private fun saveOriginal(snapshot: Snapshot) {
        val image = Bitmap.createBitmap(snapshot.pixels, snapshot.width, snapshot.height, Bitmap.Config.ARGB_8888)
        try {
            directory.mkdirs()
            File(directory, snapshot.name).outputStream().use {
                if (!image.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("PNG encoding failed")
            }
        } catch (error: IOException) { reportIo(error) } finally { image.recycle() }
    }

    private fun reportIo(error: IOException) {
        Log.w("AnxiTracking", "P3 evidence export failed", error)
        main.post { TrackingSession.evidenceError(session) }
    }
}

// A fixture-only timing cross-check. The matcher never receives this identifier.
private object FixtureTrace {
    fun readDrawIndex(plane: RgbaPlane, capture: Bounds): Int? {
        val y = (capture.top + .986 * capture.height).roundToInt().coerceIn(0, plane.height - 1)
        fun bit(index: Int): Int? {
            val x = (capture.left + (.025 + .016 * index) * capture.width)
                .roundToInt().coerceIn(0, plane.width - 1)
            return when (plane.argb(x, y) and 0xFFFFFF) {
                0x252525 -> 0
                0xD0D0D0 -> 1
                else -> null
            }
        }
        if (bit(0) != 0 || bit(1) != 1) return null
        var value = 0
        for (i in 0 until 16) value = value or ((bit(i + 2) ?: return null) shl i)
        return value
    }
}

internal object TrackingSession {
    private val main = Handler(Looper.getMainLooper())
    @Volatile var generation: Long? = null
        private set
    private var nextGeneration = 0L
    private val observers = linkedSetOf<() -> Unit>()
    private var result: TrackingResult? = null
    private var state = "IDLE"
    private var error: String? = null
    private var lastReport = 0L
    private var rateStarted = 0L
    private var count = 0
    private var fps = 0.0
    @Volatile var renderMode = TrackingRenderMode.VSYNC
        private set
    private val expire = Runnable {
        result = null
        OverlaySession.owner?.showTracking(null, null)
        if (generation != null) state = "WAITING_FOR_CLEAN_FIXTURE"
        publish()
    }

    fun observe(observer: () -> Unit) { observers.add(observer) }
    fun removeObserver(observer: () -> Unit) { observers.remove(observer) }

    fun start() {
        if (generation != null) return
        generation = ++nextGeneration
        error = null
        count = 0
        fps = 0.0
        rateStarted = 0L
        state = "WAITING_FOR_CLEAN_FIXTURE"
        publish()
    }

    fun stop() {
        if (generation == null) return
        generation = null
        main.removeCallbacks(expire)
        expire.run()
        state = "IDLE"
        publish()
    }

    fun cycleRenderMode() {
        val modes = TrackingRenderMode.entries
        renderMode = modes[(renderMode.ordinal + 1) % modes.size]
        publish()
    }

    fun deliver(value: TrackingResult, recorded: (Long, TrackingDraw) -> Unit) {
        val capture = CaptureSession.status
        if (generation != value.generation || capture.phase != CapturePhase.ACTIVE ||
            capture.session != value.session || capture.frame.revision != value.revision ||
            !capture.frame.fixtureReady || capture.frame.contentVisible != true) return
        val now = SystemClock.elapsedRealtimeNanos()
        if (now - value.acquireNanos > 220_000_000L) return
        if ((value.renderMode == TrackingRenderMode.DUAL_2D) != (renderMode == TrackingRenderMode.DUAL_2D)) return
        if (rateStarted == 0L) rateStarted = now
        count++
        if (now - rateStarted >= 1_000_000_000L) {
            fps = count * 1_000_000_000.0 / (now - rateStarted)
            count = 0
            rateStarted = now
        }
        result = value
        state = "ACTIVE"
        val mode = renderMode
        val rendered = OverlaySession.owner?.showTracking(value.copy(renderMode = mode)) { draw -> recorded(now, draw) }
        if (rendered != true) recorded(now, TrackingDraw(emptySet(), 0L, mode = mode))
        main.removeCallbacks(expire)
        main.postDelayed(expire, 350)
        if (now - lastReport >= 500_000_000L) {
            lastReport = now
            publish()
        }
    }

    fun deliverFast(update: FastMotionUpdate) {
        val capture = CaptureSession.status
        val key = update.frame.key
        if ((if (update.frame.vector == null) renderMode != TrackingRenderMode.DUAL
            else renderMode != TrackingRenderMode.DUAL_2D) || generation != key.generation ||
            capture.phase != CapturePhase.ACTIVE || capture.session != key.session ||
            capture.frame.revision != key.revision || !capture.frame.fixtureReady ||
            capture.frame.contentVisible != true) return
        OverlaySession.owner?.updateTrackingMotion(update)
    }

    fun evidenceError(session: String) {
        if (CaptureSession.status.session != session) return
        error = "TRACKING_EVIDENCE_WRITE_FAILED"
        publish()
    }

    fun message() = mapOf(
        "state" to state,
        "algorithm" to if (renderMode == TrackingRenderMode.DUAL_2D) "2D sparse luminance patch matching"
            else "Vertical luminance patch matching · 2× downsample",
        "fps" to fps,
        "active" to result?.blocks.orEmpty().count { it.state == TrackState.TRACKING },
        "reacquiring" to result?.blocks.orEmpty().count { it.state == TrackState.REACQUIRING },
        "lost" to result?.blocks.orEmpty().count { it.state == TrackState.LOST },
        "revision" to (result?.revision ?: 0L),
        "processingMs" to (result?.processingNanos ?: 0L) / 1_000_000.0,
        "benchmark" to if (result != null) "RECORDING_FIXTURE" else "IDLE",
        "renderMode" to renderMode.name,
        "error" to error,
    )

    private fun publish() { observers.toList().forEach { it() } }
}
