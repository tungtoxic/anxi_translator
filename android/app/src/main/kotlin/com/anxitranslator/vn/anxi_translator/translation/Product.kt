package com.anxitranslator.vn.anxi_translator.translation

import android.content.Context
import java.net.URI
import java.util.concurrent.atomic.AtomicLong

internal data class Options(
    val mode: String = "FULL", val display: String = "INLINE", val auto: Boolean = false,
    val endpoint: String = "http://127.0.0.1:8787", val context: String = "", val contextMode: String = "AUTO",
) {
    fun message() = mapOf("mode" to mode, "display" to display, "auto" to auto,
        "endpoint" to endpoint, "context" to context, "contextMode" to contextMode)
}

internal object Product {
    @Volatile var active = false
    @Volatile var paused = false
    @Volatile var inlineOverflow = false
    @Volatile var status = "Sẵn sàng"
    @Volatile var options = Options()
    val trigger = AtomicLong()
    val epoch = AtomicLong()

    fun load(ctx: Context) {
        val prefs = ctx.getSharedPreferences("translation", 0)
        options = Options(prefs.getString("mode","FULL")!!, prefs.getString("display","INLINE")!!,
            prefs.getBoolean("auto",false), prefs.getString("endpoint","http://127.0.0.1:8787")!!,
            prefs.getString("context","")!!, prefs.getString("contextMode","AUTO")!!)
    }

    fun save(ctx: Context, args: Map<*,*>) {
        val old = options
        val next = old.copy(mode=args["mode"] as? String ?: old.mode,
            display=args["display"] as? String ?: old.display, auto=args["auto"] as? Boolean ?: old.auto,
            endpoint=(args["endpoint"] as? String ?: old.endpoint).trimEnd('/'),
            context=args["context"] as? String ?: old.context, contextMode=args["contextMode"] as? String ?: old.contextMode)
        val uri = URI(next.endpoint)
        require(next.mode in listOf("FULL","REGION","LIVE") && next.display in listOf("INLINE","FLOATING") &&
            next.contextMode in listOf("AUTO","MANUAL","COMBINED") && next.context.length <= 1200 &&
            uri.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null &&
            (uri.scheme == "https" || uri.scheme == "http" && uri.host in listOf("127.0.0.1","localhost","10.0.2.2")))
        ctx.getSharedPreferences("translation",0).edit().apply {
            next.message().forEach { (k,v) -> if (v is Boolean) putBoolean(k,v) else putString(k,v.toString()) }
        }.apply()
        options = next
        if (old.copy(display=next.display) != next) epoch.incrementAndGet()
    }
    fun stop() { inlineOverflow = false; active = false; paused = false; epoch.incrementAndGet() }
}

