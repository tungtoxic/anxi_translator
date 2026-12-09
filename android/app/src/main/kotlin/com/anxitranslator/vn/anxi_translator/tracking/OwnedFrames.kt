package com.anxitranslator.vn.anxi_translator.tracking

import java.util.concurrent.atomic.AtomicReference

/** A lease remains exclusive until the last reader explicitly returns it. */
internal class FramePool(private val limit: Int) {
    private val idle = ArrayDeque<ByteArray>()
    private var allocated = 0

    @Synchronized
    fun borrow(size: Int): Lease? {
        val array = if (idle.isNotEmpty()) {
            idle.removeFirst().let { if (it.size == size) it else ByteArray(size) }
        } else {
            if (allocated == limit) return null
            allocated++
            ByteArray(size)
        }
        return Lease(this, array)
    }

    @Synchronized
    private fun recycle(array: ByteArray) {
        idle.addLast(array)
    }

    class Lease internal constructor(private val owner: FramePool, array: ByteArray) : AutoCloseable {
        private val reference = AtomicReference(array)
        val bytes: ByteArray get() = checkNotNull(reference.get()) { "Frame already released" }
        override fun close() {
            reference.getAndSet(null)?.let(owner::recycle)
        }
    }
}

internal class LatestFrame<T>(private val discard: (T) -> Unit) {
    private val reference = AtomicReference<T?>()
    fun replace(value: T): Boolean {
        val old = reference.getAndSet(value) ?: return false
        discard(old)
        return true
    }
    fun take(): T? = reference.getAndSet(null)
    fun clear() { take()?.let(discard) }
}
