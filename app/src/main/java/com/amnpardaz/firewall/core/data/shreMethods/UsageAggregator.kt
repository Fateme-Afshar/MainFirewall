package com.amnpardaz.firewall.core.data.shreMethods

/**
 * One network-stats bucket as reported by [android.app.usage.NetworkStats].
 * Negative counters are produced by some OEM implementations when a bucket is
 * not fully populated; they must never reduce the reported total.
 */
data class UsageBucket(val rxBytes: Long, val txBytes: Long)

/**
 * Pure aggregation of [UsageBucket]s.
 *
 * Kept free of Android types so the "irrational traffic number" behaviour can be
 * unit-tested on the JVM: a single bogus bucket (negative, or an overflow-sized
 * value) must not turn the app detail screen into a nonsense GB figure.
 */
object UsageAggregator {

    fun sum(buckets: Iterable<UsageBucket>): Long {
        var total = 0L
        for (bucket in buckets) {
            val rx = bucket.rxBytes.coerceAtLeast(0L)
            val tx = bucket.txBytes.coerceAtLeast(0L)
            val next = total + rx + tx
            total = if (next < 0L) Long.MAX_VALUE else next
        }
        return total
    }
}
