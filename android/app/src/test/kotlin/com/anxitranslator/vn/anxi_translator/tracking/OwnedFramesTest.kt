package com.anxitranslator.vn.anxi_translator.tracking

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class OwnedFramesTest {
    @Test fun replacementOnlyReleasesUnclaimedFrames() {
        val pool = FramePool(3)
        val mailbox = LatestFrame<FramePool.Lease> { it.close() }
        val processing = checkNotNull(pool.borrow(8))
        assertFalse(mailbox.replace(processing))
        assertSame(processing, mailbox.take())
        val first = checkNotNull(pool.borrow(8))
        val firstBytes = first.bytes
        val latest = checkNotNull(pool.borrow(8))
        assertNull(pool.borrow(8))
        assertFalse(mailbox.replace(first))
        assertTrue(mailbox.replace(latest))
        val recycled = checkNotNull(pool.borrow(8))
        assertSame(firstBytes, recycled.bytes)
        assertNotSame(processing.bytes, recycled.bytes)
        assertSame(latest, mailbox.take())
        processing.close()
        recycled.close()
        latest.close()
    }

    @Test fun inFlightBufferIsExclusiveAcrossThreads() {
        val pool = FramePool(1)
        val lease = checkNotNull(pool.borrow(8))
        val original = lease.bytes
        val inUse = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val thread = Thread {
            inUse.countDown()
            try { finished.await(2, TimeUnit.SECONDS) } finally { lease.close() }
        }
        thread.start()
        try {
            assertTrue(inUse.await(2, TimeUnit.SECONDS))
            assertNull(pool.borrow(8))
        } finally {
            finished.countDown()
            thread.join(2_000)
        }
        val next = checkNotNull(pool.borrow(8))
        assertSame(original, next.bytes)
        lease.close()
        assertNull(pool.borrow(8))
        next.close()
    }
}
