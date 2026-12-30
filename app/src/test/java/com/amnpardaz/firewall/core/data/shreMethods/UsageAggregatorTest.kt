package com.amnpardaz.firewall.core.data.shreMethods

import org.junit.Assert.assertEquals
import org.junit.Test

class UsageAggregatorTest {

    @Test
    fun emptyBucketListIsZero() {
        assertEquals(0L, UsageAggregator.sum(emptyList()))
    }

    @Test
    fun sumsRxAndTxOfASingleBucket() {
        assertEquals(1_500L, UsageAggregator.sum(listOf(UsageBucket(rxBytes = 1_000, txBytes = 500))))
    }

    @Test
    fun sumsMobileAndWifiBucketsTogether() {
        val buckets = listOf(
            UsageBucket(1_000, 200), // mobile
            UsageBucket(3_000, 400), // wifi
        )

        assertEquals(4_600L, UsageAggregator.sum(buckets))
    }

    @Test
    fun zeroBucketsDoNotChangeTheTotal() {
        val buckets = listOf(
            UsageBucket(0, 0),
            UsageBucket(0, 0),
            UsageBucket(42, 8),
        )

        assertEquals(50L, UsageAggregator.sum(buckets))
    }

    @Test
    fun negativeBucketsAreClampedInsteadOfSubtracting() {
        // Some OEMs report -1 for buckets that are not fully populated.
        val buckets = listOf(
            UsageBucket(1_000, 0),
            UsageBucket(-1, -1),
            UsageBucket(500, 0),
        )

        assertEquals(1_500L, UsageAggregator.sum(buckets))
    }

    @Test
    fun allNegativeBucketsReportZero() {
        val buckets = listOf(UsageBucket(-1, -1), UsageBucket(Long.MIN_VALUE, -5))

        assertEquals(0L, UsageAggregator.sum(buckets))
    }

    @Test
    fun overflowSaturatesInsteadOfWrappingToNegative() {
        val buckets = listOf(
            UsageBucket(Long.MAX_VALUE - 10, 0),
            UsageBucket(1_000, 0),
        )

        assertEquals(Long.MAX_VALUE, UsageAggregator.sum(buckets))
    }

    @Test
    fun neverReturnsANegativeTotalSoTheUiCannotShowAGarbageGigabyteValue() {
        val buckets = listOf(
            UsageBucket(Long.MIN_VALUE, Long.MIN_VALUE),
            UsageBucket(Long.MAX_VALUE, Long.MAX_VALUE),
        )

        val total = UsageAggregator.sum(buckets)

        assertEquals(true, total >= 0L)
        assertEquals(Long.MAX_VALUE, total)
    }

    @Test
    fun acceptsASequenceLikeLazySource() {
        val buckets = generateSequence(1) { it + 1 }
            .take(10)
            .map { UsageBucket(it.toLong(), it.toLong()) }
            .toList()

        assertEquals(110L, UsageAggregator.sum(buckets))
    }
}
