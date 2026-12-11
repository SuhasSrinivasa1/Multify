package com.multify.traderpro.engine

import org.junit.Assert.*
import org.junit.Test

class WorkingRangeP3ShadowPolicyTest {
    private val base = WorkingRangeCandidatePolicy.Inputs(
        price=250.0, atr=4.0, rsi=80.0, rvol=2.0, volumeAcceleration=2.0,
        greenVolumeShare=0.85, ema9=249.0, ema20=247.0, ema50=245.0,
        ema9Slope=1.0, ema20Slope=0.5, macdHistogramSlope=0.1,
        vwap=247.0, range52Position=0.6, spreadBps=5.0,
        orderBookImbalance=0.1, minutesToClose=90.0)

    private fun result(i: WorkingRangeCandidatePolicy.Inputs, slope: Double?=1.0,
        range: Double?=1.0) =
        WorkingRangeP3ShadowPolicy.evaluate(i, slope, range, 100L, 200L, 300L, "VALID_BOOK")
    private fun passes(i: WorkingRangeCandidatePolicy.Inputs, slope: Double?=1.0,
        range: Double?=1.0) =
        result(i,slope,range)["variant_single_observation_pass"] as Map<*,*>

    @Test fun baselineAndSafetyMetadataAreIndependent() {
        val row=result(base)
        assertEquals(true,row["research_only"])
        assertEquals(false,row["changes_selection_or_orders"])
        assertEquals(0,row["extra_broker_calls"])
        assertEquals(true,row["confirmation_not_implied"])
        assertEquals(100L,row["last_completed_15m_bar_at_ms"])
        assertEquals(WorkingRangeCandidatePolicy.assess(base).matches,passes(base)["BASELINE"])
    }

    @Test fun relaxedSingleGateDoesNotBypassOtherGateOrMissingData() {
        assertEquals(false,passes(base.copy(rsi=72.0))["BASELINE"])
        assertEquals(true,passes(base.copy(rsi=72.0))["RSI_70"])
        assertEquals(false,passes(base.copy(rsi=72.0, rvol=0.5))["RSI_70"])
        assertEquals(false,passes(base.copy(rsi=null))["RSI_70"])
        assertEquals(false,passes(base.copy(atr=null))["TARGET_ATR_2_0"])
        assertEquals(false,passes(base.copy(greenVolumeShare=Double.NaN))["GREEN_70"])
        assertEquals(false,passes(base.copy(minutesToClose=20.0))["RSI_70"])
    }

    @Test fun accelerationAndStabilizationAreShadowOnly() {
        assertEquals(true,passes(base.copy(volumeAcceleration=12.0))["BASELINE"])
        assertEquals(false,passes(base.copy(volumeAcceleration=12.0))["ACCEL_MAX_10"])
        assertEquals(true,passes(base.copy(rsi=68.0))["STABILIZATION_RSI65_RANGE2_RVOL5"])
        assertEquals(false,passes(base.copy(rsi=68.0),slope=null)["STABILIZATION_RSI65_RANGE2_RVOL5"])
        assertEquals(false,passes(base.copy(rsi=68.0),range=5.0)["STABILIZATION_RSI65_RANGE2_RVOL5"])
    }
}
