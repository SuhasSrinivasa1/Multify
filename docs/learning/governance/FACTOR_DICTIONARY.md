# Exact Fixed factor dictionary and related models

Pinned source: [FixedMultifyFactorFamilies.kt](https://github.com/SuhasSrinivasa1/Multify/blob/d52edf5edae3c0080af0b2cf4e28a386afb13cd4/app/src/main/java/com/multify/traderpro/engine/FixedMultifyFactorFamilies.kt), upstream feature calculation [FixedLocalStrategyEngine.kt](https://github.com/SuhasSrinivasa1/Multify/blob/d52edf5edae3c0080af0b2cf4e28a386afb13cd4/app/src/main/java/com/multify/traderpro/engine/FixedLocalStrategyEngine.kt). The 40 entries below are extracted directly from the source, not a reimplemented formula. Units describe raw values; upstream engine-normalized fields and market-cap source units must not be reinterpreted. Positive score is bullish contribution, negative bearish, not standalone trade authority. Null/nonfinite handling follows each exact expression; unavailable raw values are separately counted. Do not equate a zero factor contribution with observed neutral data.

signScaled: clamp(v/scale,-1,1), missing/nonfinite -> 0. boolScore: true +1, false -1, null 0. centered01: clamp((v-0.5)*2,-1,1), missing/nonfinite -> 0. raw clamps score, filters raw nonfinite to null. Family mean includes all factor scores; BREADTH_BULL weights 1.15/1.05/0.90, BREADTH_WEAK 0.80/0.90/1.20, otherwise 1/1/1. Positive family threshold >=0.08. Ranking bonus clamp(consensus*0.12 + positiveFamilies*0.015,-0.06,0.15). This is the factor family model, not the entirety of Fixed selection and publication.

### 1. day_change_pct
Family: MOMENTUM_TREND; raw units: percentage points; source line 53.

    add(raw("day_change_pct", MOMENTUM_TREND, f.dayChangePct, signScaled(f.dayChangePct, 2.5)))

### 2. price_above_vwap
Family: MOMENTUM_TREND; raw units: price difference; source line 54.

    add(raw("price_above_vwap", MOMENTUM_TREND, f.vwap?.let { f.ltp - it }, boolScore(f.vwap?.let { f.ltp > it })))

### 3. price_vs_ema9
Family: MOMENTUM_TREND; raw units: percentage points; source line 55.

    add(raw("price_vs_ema9", MOMENTUM_TREND, f.ema9?.let { (f.ltp / it - 1.0) * 100.0 }, f.ema9?.let { signScaled((f.ltp / it - 1.0) * 100.0, 1.0) } ?: 0.0))

### 4. ema9_vs_ema20
Family: MOMENTUM_TREND; raw units: percentage points; source line 56.

    add(raw("ema9_vs_ema20", MOMENTUM_TREND, if (f.ema9 != null && f.ema20 != null) (f.ema9 / f.ema20 - 1.0) * 100.0 else null, if (f.ema9 != null && f.ema20 != null) signScaled((f.ema9 / f.ema20 - 1.0) * 100.0, 0.8) else 0.0))

### 5. ema20_vs_ema50
Family: MOMENTUM_TREND; raw units: percentage points; source line 57.

    add(raw("ema20_vs_ema50", MOMENTUM_TREND, if (f.ema20 != null && f.ema50 != null) (f.ema20 / f.ema50 - 1.0) * 100.0 else null, if (f.ema20 != null && f.ema50 != null) signScaled((f.ema20 / f.ema50 - 1.0) * 100.0, 1.2) else 0.0))

### 6. ema9_slope_atr
Family: MOMENTUM_TREND; raw units: ATR-normalized; source line 58.

    add(raw("ema9_slope_atr", MOMENTUM_TREND, f.ema9Slope, signScaled(f.ema9Slope, 0.20)))

### 7. ema20_slope_atr
Family: MOMENTUM_TREND; raw units: ATR-normalized; source line 59.

    add(raw("ema20_slope_atr", MOMENTUM_TREND, f.ema20Slope, signScaled(f.ema20Slope, 0.15)))

### 8. vwap_slope_atr
Family: MOMENTUM_TREND; raw units: ATR-normalized; source line 60.

    add(raw("vwap_slope_atr", MOMENTUM_TREND, f.vwapSlope, signScaled(f.vwapSlope, 0.15)))

### 9. macd_histogram
Family: MOMENTUM_TREND; raw units: price units; score ATR-normalized; source line 61.

    add(raw("macd_histogram", MOMENTUM_TREND, f.macdHistogram, if (atr != null) signScaled(f.macdHistogram?.div(atr), 0.25) else 0.0))

### 10. macd_histogram_slope
Family: MOMENTUM_TREND; raw units: engine-normalized slope; source line 62.

    add(raw("macd_histogram_slope", MOMENTUM_TREND, f.macdHistogramSlope, signScaled(f.macdHistogramSlope, 0.12)))

### 11. rsi14
Family: MOMENTUM_TREND; raw units: RSI points; source line 63.

    add(raw("rsi14", MOMENTUM_TREND, f.rsi14, f.rsi14?.let { ((it - 50.0) / 20.0).coerceIn(-1.0, 1.0) } ?: 0.0))

### 12. rsi_slope
Family: MOMENTUM_TREND; raw units: RSI points change; source line 64.

    add(raw("rsi_slope", MOMENTUM_TREND, f.rsiSlope, signScaled(f.rsiSlope, 8.0)))

### 13. trend_slope_atr
Family: MOMENTUM_TREND; raw units: ATR-normalized; source line 65.

    add(raw("trend_slope_atr", MOMENTUM_TREND, f.trendSlopeAtr, signScaled(f.trendSlopeAtr, 0.25)))

### 14. structure_score
Family: MOMENTUM_TREND; raw units: engine structure score; source line 66.

    add(raw("structure_score", MOMENTUM_TREND, f.structureScore, signScaled(f.structureScore, 0.65)))

### 15. relative_volume
Family: PARTICIPATION_LIQUIDITY; raw units: ratio; source line 68.

    add(raw("relative_volume", PARTICIPATION_LIQUIDITY, f.rvol, f.rvol?.let { ((it - 1.0) / 0.8).coerceIn(-1.0, 1.0) } ?: 0.0))

### 16. volume_acceleration
Family: PARTICIPATION_LIQUIDITY; raw units: engine acceleration ratio; source line 69.

    add(raw("volume_acceleration", PARTICIPATION_LIQUIDITY, f.volumeAcceleration, signScaled(f.volumeAcceleration, 0.8)))

### 17. green_volume_share
Family: PARTICIPATION_LIQUIDITY; raw units: fraction; source line 70.

    add(raw("green_volume_share", PARTICIPATION_LIQUIDITY, f.greenVolumeShare, centered01(f.greenVolumeShare)))

### 18. order_book_imbalance
Family: PARTICIPATION_LIQUIDITY; raw units: imbalance fraction; source line 71.

    add(raw("order_book_imbalance", PARTICIPATION_LIQUIDITY, f.orderBookImbalance, signScaled(f.orderBookImbalance, 0.5)))

### 19. spread_quality_bps
Family: PARTICIPATION_LIQUIDITY; raw units: basis points; source line 72.

    add(raw("spread_quality_bps", PARTICIPATION_LIQUIDITY, f.spreadBps, f.spreadBps?.let { (1.0 - it / 45.0).coerceIn(-1.0, 1.0) } ?: 0.0))

### 20. atr_pct_capacity
Family: PARTICIPATION_LIQUIDITY; raw units: percentage points; source line 73.

    add(raw("atr_pct_capacity", PARTICIPATION_LIQUIDITY, atrPct, atrPct?.let { ((it - 0.25) / 0.75).coerceIn(-1.0, 1.0) } ?: 0.0))

### 21. bollinger_width
Family: PARTICIPATION_LIQUIDITY; raw units: fraction; source line 74.

    add(raw("bollinger_width", PARTICIPATION_LIQUIDITY, f.bollWidth, f.bollWidth?.let { ((it - 0.010) / 0.025).coerceIn(-1.0, 1.0) } ?: 0.0))

### 22. session_high_proximity
Family: PARTICIPATION_LIQUIDITY; raw units: percentage points; source line 75.

    add(raw("session_high_proximity", PARTICIPATION_LIQUIDITY, f.sessionHighDistancePct, f.sessionHighDistancePct?.let { (1.0 - it / 1.5).coerceIn(-1.0, 1.0) } ?: 0.0))

### 23. session_low_support
Family: PARTICIPATION_LIQUIDITY; raw units: percentage points; source line 76.

    add(raw("session_low_support", PARTICIPATION_LIQUIDITY, f.sessionLowDistancePct, f.sessionLowDistancePct?.let { (it / 2.0).coerceIn(-1.0, 1.0) } ?: 0.0))

### 24. donchian_breakout
Family: PARTICIPATION_LIQUIDITY; raw units: price difference; source line 77.

    add(raw("donchian_breakout", PARTICIPATION_LIQUIDITY, f.donchianHigh?.let { f.ltp - it }, boolScore(f.donchianHigh?.let { f.ltp > it })))

### 25. orb5_breakout
Family: PARTICIPATION_LIQUIDITY; raw units: price difference; source line 78.

    add(raw("orb5_breakout", PARTICIPATION_LIQUIDITY, f.orb5High?.let { f.ltp - it }, boolScore(f.orb5High?.let { f.ltp > it })))

### 26. orb15_breakout
Family: PARTICIPATION_LIQUIDITY; raw units: price difference; source line 79.

    add(raw("orb15_breakout", PARTICIPATION_LIQUIDITY, f.orb15High?.let { f.ltp - it }, boolScore(f.orb15High?.let { f.ltp > it })))

### 27. candle_body_impulse
Family: PARTICIPATION_LIQUIDITY; raw units: body/range ratio; source line 80.

    add(raw("candle_body_impulse", PARTICIPATION_LIQUIDITY, if (lastRange != null && lastRange > 0.0 && lastBody != null) lastBody / lastRange else null, if (lastRange != null && lastRange > 0.0 && lastBody != null) (lastBody / lastRange).coerceIn(-1.0, 1.0) else 0.0))

### 28. range52_position
Family: STRUCTURE_CONTEXT; raw units: fraction; source line 82.

    add(raw("range52_position", STRUCTURE_CONTEXT, f.range52Position, centered01(f.range52Position)))

### 29. market_cap_liquidity_proxy
Family: STRUCTURE_CONTEXT; raw units: source market-cap units; do not rescale; source line 83.

    add(raw("market_cap_liquidity_proxy", STRUCTURE_CONTEXT, f.marketCap, f.marketCap?.takeIf { it > 0.0 }?.let { ((ln(it) - 15.0) / 6.0).coerceIn(-1.0, 1.0) } ?: 0.0))

### 30. previous_high_break
Family: STRUCTURE_CONTEXT; raw units: price difference; source line 84.

    add(raw("previous_high_break", STRUCTURE_CONTEXT, if (f.prevHigh != null) f.ltp - f.prevHigh else null, boolScore(f.prevHigh?.let { f.ltp > it })))

### 31. previous_low_hold
Family: STRUCTURE_CONTEXT; raw units: price difference; source line 85.

    add(raw("previous_low_hold", STRUCTURE_CONTEXT, if (f.prevLow != null) f.ltp - f.prevLow else null, boolScore(f.prevLow?.let { f.ltp > it })))

### 32. higher_high
Family: STRUCTURE_CONTEXT; raw units: price difference; source line 86.

    add(raw("higher_high", STRUCTURE_CONTEXT, if (f.lastHigh != null && f.prevHigh != null) f.lastHigh - f.prevHigh else null, boolScore(if (f.lastHigh != null && f.prevHigh != null) f.lastHigh > f.prevHigh else null)))

### 33. higher_low
Family: STRUCTURE_CONTEXT; raw units: price difference; source line 87.

    add(raw("higher_low", STRUCTURE_CONTEXT, if (f.lastLow != null && f.prevLow != null) f.lastLow - f.prevLow else null, boolScore(if (f.lastLow != null && f.prevLow != null) f.lastLow > f.prevLow else null)))

### 34. close_vs_previous_close
Family: STRUCTURE_CONTEXT; raw units: percentage points; source line 88.

    add(raw("close_vs_previous_close", STRUCTURE_CONTEXT, if (f.lastClose != null && f.prevClose != null) (f.lastClose / f.prevClose - 1.0) * 100.0 else null, if (f.lastClose != null && f.prevClose != null) signScaled((f.lastClose / f.prevClose - 1.0) * 100.0, 1.0) else 0.0))

### 35. close_location_last_range
Family: STRUCTURE_CONTEXT; raw units: fraction; source line 89.

    add(raw("close_location_last_range", STRUCTURE_CONTEXT, if (f.lastClose != null && f.lastLow != null && f.lastHigh != null && f.lastHigh > f.lastLow) (f.lastClose - f.lastLow) / (f.lastHigh - f.lastLow) else null, if (f.lastClose != null && f.lastLow != null && f.lastHigh != null && f.lastHigh > f.lastLow) centered01((f.lastClose - f.lastLow) / (f.lastHigh - f.lastLow)) else 0.0))

### 36. gap_vs_previous_close
Family: STRUCTURE_CONTEXT; raw units: percentage points; source line 90.

    add(raw("gap_vs_previous_close", STRUCTURE_CONTEXT, if (f.lastOpen != null && f.prevClose != null) (f.lastOpen / f.prevClose - 1.0) * 100.0 else null, if (f.lastOpen != null && f.prevClose != null) signScaled((f.lastOpen / f.prevClose - 1.0) * 100.0, 1.0) else 0.0))

### 37. last_range_vs_atr
Family: STRUCTURE_CONTEXT; raw units: range/ATR ratio; source line 91.

    add(raw("last_range_vs_atr", STRUCTURE_CONTEXT, if (lastRange != null && atr != null && atr > 0.0) lastRange / atr else null, if (lastRange != null && atr != null && atr > 0.0) ((lastRange / atr - 1.0) / 1.5).coerceIn(-1.0, 1.0) else 0.0))

### 38. pullback_from_session_high
Family: STRUCTURE_CONTEXT; raw units: percentage points; source line 92.

    add(raw("pullback_from_session_high", STRUCTURE_CONTEXT, f.sessionHighDistancePct, f.sessionHighDistancePct?.let { (0.6 - it).coerceIn(-1.0, 1.0) } ?: 0.0))

### 39. distance_above_session_low
Family: STRUCTURE_CONTEXT; raw units: percentage points; source line 93.

    add(raw("distance_above_session_low", STRUCTURE_CONTEXT, f.sessionLowDistancePct, f.sessionLowDistancePct?.let { ((it - 0.5) / 2.0).coerceIn(-1.0, 1.0) } ?: 0.0))

### 40. strategy_vote_consensus
Family: STRUCTURE_CONTEXT; raw units: signed vote fraction; source line 94.

    add(raw("strategy_vote_consensus", STRUCTURE_CONTEXT, voteConsensus, voteConsensus.coerceIn(-1.0, 1.0)))

## Related model specifications

- Fixed upstream indicators, period, candle semantics, EMA/ATR/RSI/MACD/VWAP and strategy votes: FixedLocalStrategyEngine.kt; canonical source lock controls. Forecast's separate MultifyFactorFamilies.kt and LocalStrategyEngine.kt are preserved in the same snapshot, not substituted for Fixed.
- Working Range: WorkingRangeCandidatePolicy.kt, WorkingRangeEntryMomentumPolicy.kt and WorkingRangeExitPolicy.kt; all numerical gates and units in ../strategy-lock/README.md. P3 variants are research-only.
- Daily Top Five: DailyTopFivePolicy.kt. Evidence weights fixed .17, range .13, equity .19, support .10, institutional .15, news .20, context .06. Inputs signed [-1,1], knowledge cutoff, at least two distinct agreeing families (Fixed and Range count as one), absolute score >=.12; agreeing value magnitude >=.15. Reserve up to 3 qualified longs, at most 2 bearish in remainder. Outcome side*(close/open-1)*100; flat band ±.05%; simulated cost stress .30%. Learning uses 20 sessions/100 candidate-days minimum, per-family 40 observations/10 days, Beta(10,10) shrinkage, bounded relative adjustment then normalization.
- Equity, lows, institutional, portfolio and news calculations: source-map table in ../strategy-lock/README.md; exact formulas remain pinned. This dictionary is exhaustive for Fixed's 40 named factors, not a hand-derived specification of every other indicator in the repository.
