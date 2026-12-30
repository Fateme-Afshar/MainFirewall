package com.amnpardaz.firewall.features.firewall_management.data.service

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Per-package byte counters waiting to be persisted to Room. Only bytes confirmed
 * written by [drain] are subtracted, so a database failure never loses a delta.
 */
class PendingUsageTracker {

    private val pending = ConcurrentHashMap<String, AtomicLong>()

    fun record(
        sent: Long,
        received: Long,
        uid: Int,
        packagesForUid: (Int) -> List<String>
    ) {
        val bytes = sent + received
        if (bytes <= 0 || uid <= 0) {
            return
        }
        packagesForUid(uid).forEach { packageName ->
            pending.computeIfAbsent(packageName) { AtomicLong(0) }.addAndGet(bytes)
        }
    }

    fun isEmpty(): Boolean = pending.isEmpty()

    fun snapshot(): Map<String, Long> =
        pending.mapValues { (_, counter) -> counter.get() }

    /**
     * Calls [write] for each pending package. Returns true if [write] succeeded so
     * the flushed amount can be removed; returns false to keep it queued for retry.
     */
    fun drain(write: (packageName: String, bytes: Long) -> Boolean) {
        for ((packageName, counter) in pending) {
            val bytes = counter.get()
            if (bytes <= 0) {
                continue
            }
            if (write(packageName, bytes)) {
                counter.addAndGet(-bytes)
                if (counter.get() == 0L) {
                    pending.remove(packageName, counter)
                }
            }
        }
    }

    fun clear() {
        pending.clear()
    }
}
