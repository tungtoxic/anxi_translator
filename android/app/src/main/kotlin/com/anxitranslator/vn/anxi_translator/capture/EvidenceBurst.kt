package com.anxitranslator.vn.anxi_translator.capture

import android.graphics.Bitmap
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

internal data class EvidenceOverlay(
    val token: Long,
    val revision: Long,
    val screen: Bounds,
    val roi: Bounds?,
    val alpha: Float,
) {
    fun coversFixtureSource(safe: Bounds): Boolean {
        val x = safe.left + safe.width * .5
        val y = safe.top + safe.height * .41
        return x in screen.left..screen.right && y in screen.top..screen.bottom
    }
}

internal class EvidenceBurst(
    val overlay: EvidenceOverlay,
    private val afterFrame: Long,
    private val requestedAt: Long,
) {
    private val frames = ArrayList<Candidate>(3)
    val complete get() = frames.size == 3

    fun collect(frame: CaptureFrame, sourceTimestamp: Long, probe: FrameProbe, pixels: RgbaPlane, crop: Bounds?) {
        if (complete || frame.id <= afterFrame || frame.timestamp <= requestedAt ||
            frame.timestamp <= overlay.token || frames.any { it.probe.tick == probe.tick } ||
            (frames.isNotEmpty() && sourceTimestamp <= frames.last().sourceTimestamp)) return
        frames.add(Candidate(frame, sourceTimestamp, probe, pixels.copyPixels(), crop))
    }

    fun save(files: File, session: String, currentToken: () -> Long?): String? {
        if (!complete || currentToken() != overlay.token) return null
        val folder = File(files, "p2-evidence/" + session + "-" + afterFrame)
        try {
            if (!folder.mkdirs()) throw IOException("Could not create evidence directory")
            val candidates = JSONArray()
            frames.forEachIndexed { index, candidate ->
                val frame = candidate.frame
                val filename = "frame-" + frame.id + ".png"
                val bitmap = Bitmap.createBitmap(candidate.pixels, frame.width, frame.height, Bitmap.Config.ARGB_8888)
                try {
                    writeBitmap(bitmap, File(folder, filename))
                    if (index == 0) candidate.crop?.toPixels()?.let { (left, top, right, bottom) ->
                        val clipped = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
                        try { writeBitmap(clipped, File(folder, "roi.png")) }
                        finally { if (clipped !== bitmap) clipped.recycle() }
                    }
                } finally {
                    bitmap.recycle()
                }
                val mapper = candidate.probe.mapper
                candidates.put(JSONObject().put("png", filename).put("frameId", frame.id)
                    .put("elapsedRealtimeNanos", frame.timestamp).put("imageTimestampNanos", candidate.sourceTimestamp)
                    .put("width", frame.width).put("height", frame.height).put("rotationDegrees", frame.rotationDegrees)
                    .put("geometryVersion", frame.revision).put("pixelStride", frame.pixelStride).put("rowStride", frame.rowStride)
                    .put("fixtureTick", candidate.probe.tick).put("densityDpi", mapper.fixture.density)
                    .put("fixtureScreenBounds", JSONArray(mapper.fixture.safeScreen.array()))
                    .put("fixtureCaptureBounds", JSONArray(mapper.safeCapture.array()))
                    .put("roiCapturePixels", candidate.crop?.let { JSONArray(it.toPixels()) } ?: JSONObject.NULL))
            }
            if (currentToken() != overlay.token) throw IOException("Preview changed during export")
            val manifest = JSONObject().put("sessionId", session).put("requestedAtElapsedNanos", requestedAt)
                .put("afterFrameId", afterFrame).put("previewCreatedElapsedNanos", overlay.token)
                .put("overlayMarker", FixtureProbe.OVERLAY_MARKER).put("overlayWindowAlpha", overlay.alpha.toDouble())
                .put("overlayScreenBounds", JSONArray(overlay.screen.array()))
                .put("normalizedRoi", overlay.roi?.let { JSONArray(it.array()) } ?: JSONObject.NULL)
                .put("frames", candidates)
            File(folder, "metadata.json").writeText(manifest.toString(2))
            return "files/" + folder.relativeTo(files).invariantSeparatorsPath
        } catch (error: Exception) {
            Log.w("AnxiCapture", "Fixture evidence export failed", error)
            folder.listFiles()?.forEach { it.delete() }
            folder.delete()
            return null
        }
    }

    private fun writeBitmap(bitmap: Bitmap, path: File) {
        path.outputStream().use { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("PNG failed") }
    }

    private data class Candidate(
        val frame: CaptureFrame,
        val sourceTimestamp: Long,
        val probe: FrameProbe,
        val pixels: IntArray,
        val crop: Bounds?,
    )
}
