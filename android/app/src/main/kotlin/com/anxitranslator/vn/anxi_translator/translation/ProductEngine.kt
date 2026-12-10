package com.anxitranslator.vn.anxi_translator.translation

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import com.anxitranslator.vn.anxi_translator.capture.*
import com.anxitranslator.vn.anxi_translator.overlay.OverlaySession
import com.anxitranslator.vn.anxi_translator.tracking.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/** Owns only copied luminance. Tracker and all accepted OCR revisions live on one worker. */
internal class ProductEngine(private val session: String, initialRequest: Long) {
    private val thread = HandlerThread("AnxiProduct").apply { start() }
    private val work = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val net = Executors.newSingleThreadExecutor()
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val pending = AtomicBoolean()
    @Volatile private var generation = 0L
    @Volatile private var closed = false
    @Volatile private var connection: HttpURLConnection? = null
    private var lastOffer = 0L
    private data class Frame(val gray: GrayFrame, val map: TrackingGeometry, val id: Long, val revision: Long,
                             val region: Bounds?, val epoch: Long)
    private var latest: Frame? = null
    private var reference: GrayFrame? = null
    private var anchors = emptyList<TrackAnchor>()
    private var tracker: GeometricTracker? = null
    private var sources = emptyMap<String,String>()
    private val cache = LinkedHashMap<String,String>()
    private var history = ""
    private var seenOptions = Product.options
    private val addressBarText = Regex("""(?i)^(?:[^\p{L}]*\s)?(?:https?://)?(?:[a-z0-9-]+\.)+[a-z]{2,}(?:/\S*)?$""")
    private var nextId = 0L
    private var lastRequest = initialRequest
    private var lastOcr = 0L
    private var lastOcrFrame = -1L
    private var ocrBusy = false
    private var networkBusy = false
    private var retryAt = 0L
    private var manualSources = emptySet<String>()

    fun offer(pixels: RgbaPlane, screen: Bounds, capture: Bounds, id: Long, revision: Long, roi: Bounds?) {
        val now = SystemClock.elapsedRealtime()
        if (closed || Product.paused || now-lastOffer < 95 || !pending.compareAndSet(false,true)) return
        val token = generation
        val epoch = Product.epoch.get()
        lastOffer = now
        val gray = GrayFrame(pixels.width/2,pixels.height/2,pixels.copyLuma(2))
        val map = TrackingGeometry(capture,screen,screen)
        work.post {
            try {
                if (closed || token != generation || epoch != Product.epoch.get()) return@post
                val f = Frame(gray,map,id,revision,roi,epoch)
                if (latest?.region != roi || latest?.epoch != epoch || latest?.revision != revision) reset()
                latest = f
                process(f)
            } finally { pending.set(false) }
        }
    }
    private val tick = object : Runnable {
        override fun run() {
            if (closed) return
            if (!Product.paused && !OverlaySession.state.selectorVisible) {
                latest?.let { last ->
                    val mode=Product.options.mode
                    val region=OverlaySession.state.roi?.takeIf { mode=="REGION" }?.let {
                        last.map.screen.project(Bounds(it.left.toDouble(),it.top.toDouble(),it.right.toDouble(),it.bottom.toDouble()))
                    }
                    val current=last.copy(region=region,epoch=Product.epoch.get())
                    if (current.epoch!=last.epoch || current.region!=last.region) {
                        reset()
                        latest=current
                    }
                    if (valid(current)) process(current)
                }
            }
            work.postDelayed(this,500)
        }
    }
    init { work.post(tick) }

    private fun valid(f: Frame) = !closed && Product.active && !Product.paused && !OverlaySession.state.selectorVisible &&
        f.epoch == Product.epoch.get() && latest?.revision == f.revision && latest?.region == f.region

    private fun process(f: Frame) {
        val opts = Product.options
        if (opts != seenOptions) {
            if (opts.context != seenOptions.context || opts.endpoint != seenOptions.endpoint ||
                opts.contextMode != seenOptions.contextMode) { cache.clear(); history="" }
            seenOptions = opts
        }
        if (opts.mode == "REGION" && f.region == null) { Product.status="Chọn vùng từ menu AX"; return }
        val now = SystemClock.elapsedRealtime()
        val baseline = reference
        val still = if (baseline==null) emptyList() else anchors.filter { anchor ->
            val rect=f.map.toCv(anchor.screen)
            val left=rect.left.toInt().coerceAtLeast(0)
            val top=rect.top.toInt().coerceAtLeast(0)
            val right=rect.right.toInt().coerceAtMost(f.gray.width)
            val bottom=rect.bottom.toInt().coerceAtMost(f.gray.height)
            var changed=0
            var count=0
            for(y in top until bottom step 2) for(x in left until right step 3) {
                if(abs(baseline[x,y]-f.gray[x,y])>24) changed++
                count++
            }
            count>0 && changed*100 < count
        }.map { TrackedBlock(it,TrackState.TRACKING,it.screen,1.0) }
        val tracked=if(still.size<anchors.size) tracker?.update(f.gray,SystemClock.elapsedRealtimeNanos()) else null
        val byId=(tracked?.blocks.orEmpty().filter { it.screen!=null }+still).associateBy { it.anchor.id }
        val located=anchors.mapNotNull { byId[it.id] }
        render(f, located.mapNotNull { block ->
            val text = cache[sources[block.anchor.id]] ?: return@mapNotNull null
            block.copy(anchor=block.anchor.copy(translation=text))
        },tracked?.scale)
        val request = Product.trigger.get()
        val manual = request != lastRequest
        val auto = opts.mode == "LIVE" || opts.mode == "REGION" && opts.auto
        if (!ocrBusy && (manual || (auto || sources.isNotEmpty()) && now-lastOcr>=1400 && f.id != lastOcrFrame)) {
            if (manual) retryAt = 0
            lastRequest=request; lastOcr=now; lastOcrFrame=f.id
            if (manual || (sources.isEmpty() && !networkBusy)) Product.status = "Đang nhận diện chữ"
            recognize(f,manual)
        }
        if ((manualSources.isNotEmpty() || auto) && !networkBusy && now>=retryAt) {
            var budget=3500
            val needed=located.mapNotNull { b ->
                val text=sources[b.anchor.id]?.takeUnless(cache::containsKey) ?: return@mapNotNull null
                if ((!auto && text !in manualSources) || text.length>budget) return@mapNotNull null
                budget-=text.length
                b.anchor.id to text
            }.take(8)
            if (needed.isNotEmpty()) translate(f,needed)
        }
    }
    private fun recognize(f: Frame, manual: Boolean) {
        val g = f.gray
        val area = f.map.toCv(f.region ?: f.map.screen)
        val rect = Rect(area.left.toInt().coerceIn(0,g.width-1),area.top.toInt().coerceIn(0,g.height-1),
            area.right.toInt().coerceIn(1,g.width),area.bottom.toInt().coerceIn(1,g.height))
        if(rect.isEmpty) return
        val pixels = IntArray(rect.width()*rect.height()) { i ->
            val v = g[rect.left+i%rect.width(),rect.top+i/rect.width()]
            0xff000000.toInt() or (v*0x010101)
        }
        val bitmap = Bitmap.createBitmap(pixels,rect.width(),rect.height(),Bitmap.Config.ARGB_8888)
        ocrBusy=true
        val token = generation
        recognizer.process(InputImage.fromBitmap(bitmap,0)).addOnCompleteListener { task ->
            bitmap.recycle()
            work.post {
                ocrBusy=false
                if (!valid(f) || token != generation) return@post
                if (!task.isSuccessful) { Product.status="OCR gặp lỗi"; return@post }
                val found = linkedMapOf<String,String>()
                val anchors = task.result.textBlocks.take(48).mapNotNull { block ->
                    val box=block.boundingBox ?: return@mapNotNull null
                    val text=block.lines.joinToString(" ") { it.text }.trim()
                    if (text.length !in 2..3500 || text.none { it in 'A'..'Z' || it in 'a'..'z' } ||
                        addressBarText.matches(text)) return@mapNotNull null
                    val id=(++nextId).toString()
                    found[id]=text
                    val bounds = Bounds((box.left+rect.left).toDouble(),(box.top+rect.top).toDouble(),
                        (box.right+rect.left).toDouble(),(box.bottom+rect.top).toDouble())
                    TrackAnchor(id,"",f.map.toScreen(bounds),false)
                }
                sources=found
                this.anchors=anchors
                reference=f.gray
                android.util.Log.i("AnxiProduct","OCR blocks="+anchors.size+" frame="+f.id+" mode="+Product.options.mode)
                tracker=GeometricTracker(f.map,anchors).also { it.update(f.gray,SystemClock.elapsedRealtimeNanos()) }
                if (manual) manualSources=found.values.toSet()
                if (!networkBusy && retryAt <= SystemClock.elapsedRealtime())
                    Product.status=if (anchors.isEmpty()) "Chưa thấy chữ tiếng Anh" else "OCR: ${anchors.size} đoạn"
                latest?.let(::process)
            }
        }
    }
    private fun render(f: Frame, blocks: List<TrackedBlock>, scale: Double?) {
        val now=SystemClock.elapsedRealtimeNanos()
        val result=TrackingResult(session,f.epoch,f.revision,f.id,now,now,0,0,0,null,f.map,blocks,0,0,0,
            VerticalMotion(now,0.0,false),TrackingRenderMode.GEOMETRIC_ZOOM,geometricScale=scale)
        val token=generation
        main.post {
            if (!closed && token==generation && Product.active && !Product.paused && f.epoch==Product.epoch.get() &&
                CaptureSession.status.session==session) OverlaySession.owner?.showTracking(result)
        }
    }
    private fun translate(f: Frame, batch: List<Pair<String,String>>) {
        val token=generation
        val opts=Product.options
        val context=listOfNotNull(opts.context.takeUnless { opts.contextMode=="AUTO" },
            history.takeUnless { opts.contextMode=="MANUAL" }).joinToString("\n").take(3000)
        networkBusy=true
        Product.status="Đang dịch ${batch.size} đoạn"
        net.execute {
            val response=runCatching {
                val conn=URL(opts.endpoint+"/translate").openConnection() as HttpURLConnection
                connection=conn
                try {
                    check(!closed && token==generation)
                    conn.instanceFollowRedirects=false
                    conn.requestMethod="POST"; conn.doOutput=true
                    conn.connectTimeout=4500; conn.readTimeout=23000
                    conn.setRequestProperty("Content-Type","application/json; charset=utf-8")
                    val items=JSONArray()
                    batch.forEach { (id,text)->items.put(JSONObject().put("id",id).put("text",text)) }
                    val body=JSONObject().put("session",session).put("blocks",items).put("context",context)
                    conn.outputStream.use { it.write(body.toString().toByteArray()) }
                    check(conn.responseCode==200) { "HTTP ${conn.responseCode}" }
                    val arr=JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).getJSONArray("blocks")
                    val values=(0 until arr.length()).associate { i -> arr.getJSONObject(i).let { it.getString("id") to it.getString("text") } }
                    check(arr.length()==batch.size && values.keys==batch.map { it.first }.toSet() && values.values.all { it.isNotBlank() })
                    values
                } finally { conn.disconnect(); connection=null }
            }
            work.post {
                networkBusy=false
                if (!valid(f) || token!=generation) return@post
                response.onSuccess { values ->
                    android.util.Log.i("AnxiProduct", "Translated blocks="+values.size)
                    batch.forEach { (id,text)->cache[text]=values.getValue(id) }
                    while (cache.size>256) cache.remove(cache.keys.first())
                    history=batch.takeLast(3).joinToString("\n") { (id,text)->text+" → "+values.getValue(id) }.takeLast(1500)
                    Product.status="Đã dịch ${batch.size} đoạn"
                    latest?.let(::process)
                }.onFailure { e ->
                    android.util.Log.w("AnxiProduct", e.message?.takeIf { it.startsWith("HTTP ") } ?: "Backend connection failed")
                    retryAt=SystemClock.elapsedRealtime()+15000
                    Product.status="Lỗi backend: "+(e.message?.takeIf { it.startsWith("HTTP ") } ?: "kiểm tra kết nối")
                }
            }
        }
    }
    private fun reset() { reference=null; anchors=emptyList(); tracker=null; sources=emptyMap(); latest=null; manualSources=emptySet(); lastOcrFrame=-1 }
    fun invalidate() { generation++; connection?.disconnect(); work.post { reset() } }
    fun close() {
        closed=true; invalidate(); net.shutdownNow()
        work.post { work.removeCallbacksAndMessages(null); recognizer.close(); thread.quitSafely() }
    }
}

