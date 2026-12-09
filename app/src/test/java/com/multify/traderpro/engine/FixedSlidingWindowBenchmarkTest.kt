package com.multify.traderpro.engine

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic transport experiment only; does not alter the production discovery scheduler or quotas. */
class FixedSlidingWindowBenchmarkTest {
    @Test
    fun comparesBarrierAndSlidingWindowWithIdenticalSimulatedRequests() = runTest {
        val durations = listOf(100L, 100L, 1000L, 100L, 100L, 1000L, 100L, 100L, 100L)
        val baselineStart = testScheduler.currentTime
        val baseline = mutableListOf<Pair<Int, Long>>()
        for (start in durations.indices step FixedDiscoveryWindowScheduler.WINDOW_SIZE) {
            baseline += FixedDiscoveryWindowScheduler.fetchOrdered(durations, start) { _, duration ->
                delay(duration)
                duration
            }
        }
        val baselineMs = testScheduler.currentTime - baselineStart
        val slidingStart = testScheduler.currentTime
        val gate = Semaphore(FixedDiscoveryWindowScheduler.WINDOW_SIZE)
        var inFlight = 0
        var peak = 0
        val sliding = coroutineScope {
            durations.mapIndexed { index, duration ->
                async {
                    gate.withPermit {
                        inFlight++
                        peak = maxOf(peak, inFlight)
                        try { delay(duration); index to duration } finally { inFlight-- }
                    }
                }
            }.awaitAll()
        }
        val slidingMs = testScheduler.currentTime - slidingStart
        assertEquals(baseline, sliding)
        assertTrue(peak <= FixedDiscoveryWindowScheduler.WINDOW_SIZE)
        assertTrue(slidingMs < baselineMs)
    }
}
