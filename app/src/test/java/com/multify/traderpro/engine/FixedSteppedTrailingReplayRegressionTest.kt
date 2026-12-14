package com.multify.traderpro.engine

import org.junit.Assert.*
import org.junit.Test

/** Synthetic, sampled-path regression only. Uses the real frozen trailing policy,
 * not a rewrite of the production formula. No broker orders, fills or OHLC ordering claims.
 */
class FixedSteppedTrailingReplayRegressionTest {
    private data class Sample(val atMs: Long, val price: Double)
    private data class Result(val armed: Boolean, val exit: Sample?, val stop: Double,
                              val observedTargetAt: Long?)

    private fun replay(entry: Double, samples: List<Sample>, targetPct: Double = 1.1161043030113955): Result {
        require(entry.isFinite() && entry > 0)
        require(samples.all { it.atMs > 0 && it.price.isFinite() && it.price > 0 })
        require(samples.zipWithNext().all { (a, b) -> a.atMs < b.atMs })
        var stop = entry * 0.98
        var high = entry
        var armed = false
        var exit: Sample? = null
        var targetAt: Long? = null
        for (s in samples) {
            // Keep target-ever research separate from the hypothetical position lifecycle.
            if (targetAt == null && SteppedTrailingPolicy.gainPct(entry, s.price) + 1e-9 >= targetPct) targetAt = s.atMs
            if (exit != null) continue
            if (s.price <= stop + 1e-9) {
                exit = s // Observed crossing, NOT guaranteed threshold fill.
                continue
            }
            high = maxOf(high, s.price)
            val next = SteppedTrailingPolicy.stopGainPctForHighWater(entry, high)
            if (next != null) {
                armed = true
                stop = maxOf(stop, SteppedTrailingPolicy.stopPrice(entry, next))
            }
        }
        return Result(armed, exit, stop, targetAt)
    }

    @Test fun secondTriggerIsPoint75NotPoint65() {
        val first = replay(100.0, listOf(Sample(1, 100.55), Sample(2, 100.65)))
        assertTrue(first.armed)
        assertEquals(100.50, first.stop, 1e-8)
        val second = replay(100.0, listOf(Sample(1, 100.55), Sample(2, 100.75), Sample(3, 100.70)))
        assertEquals(100.60, second.stop, 1e-8)
        assertNull(second.exit)
    }

    @Test fun laterTargetDoesNotResurrectStoppedPosition() {
        val result = replay(100.0, listOf(Sample(1, 97.80), Sample(2, 102.0)))
        assertFalse(result.armed)
        assertEquals(97.80, result.exit!!.price, 1e-8)
        assertEquals(2L, result.observedTargetAt!!)
    }

    @Test fun trailNeverLoosensAndTargetIsNotAnAutomaticExit() {
        val result = replay(100.0, listOf(Sample(1, 101.20), Sample(2, 101.0), Sample(3, 100.80)))
        assertTrue(result.armed)
        assertEquals(101.0, result.stop, 1e-8)
        assertEquals(1L, result.observedTargetAt!!)
        assertEquals(2L, result.exit!!.atMs)
    }

    @Test fun missingForwardPathIsNotAStoppedOrProfitableTrade() {
        val result = replay(100.0, emptyList())
        assertNull(result.exit)
        assertNull(result.observedTargetAt)
        assertFalse(result.armed)
    }
}
