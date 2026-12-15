# Phayra v9.0.86 — Candle historical context and Working Range reliability TEST

Baseline: v9.0.85 verified CI, 718 tests, run 49555522942, source a98238d614c9932fa4611193dc6b6618b5c06c72.
Runtime overlay: 72c27f0dd6b65ad58630e4e5d8459d6d77bd930a. Explicit owner request, 15 December 2026.

## Changes
- Independent Candle full-NSE LTP selection remains separate from Fixed scores, ranks, shadow references or recommendation lists. Shared market data and guarded Alpha read access remain intentional dependencies. Fixed canonical source is unchanged.
- Persist per-symbol completed 5m OHLCV in compressed atomic files, bounded to 28 calendar days / 2300 bars per symbol, 256 MiB overall, skip writes below 512 MiB free space. Fresh unambiguous rows replace older same-timestamp values; conflicting new duplicates drop that timestamp; exclude incomplete/misaligned bars.
- Cold history window 28 days; if at least 750 cached bars and last bar within five calendar days, fetch from last cached session date with overlap, merge and deduplicate. 15m is derived from contiguous completed 5m groups.
- Weekday 18:00–22:00 IST, up to 60 paced attempts/day, at least 120 seconds apart, persistent cursor across validated NSE symbols, reserve attempt before dispatch. Broker authentication, cooldown/headroom, Fixed priority and position/protection checks apply. No automatic authentication or retrospective alerts. Not all NSE symbols can be seeded in one night. Coverage count is cached symbols, not verified complete/fresh market coverage.
- After-hours warmup can also resolve existing pending Candle rows for that symbol using the original horizon only. Historical replay of new past setups is not implemented; no hindsight labels added to live learning.
- New shadow context: completed prior session count, 5/10/20 observed completed-session returns when enough data exists, Wilder RSI14 and slope, MACD histogram/slope, day-high distance, time to close. These do not alter pattern selection or assign trade authority. 20-session return needs 21 complete prior closes and can be unavailable.
- Correct two recognizer issues: sign-symmetric minimum-body floor; separating-lines continuation requires opposing prior candle and aligned strong current candle. Keep 74 research rules, not 74 validated profitable strategies.
- Entry timing anchored to detection, conservative sampled MFE/MAE excludes terminal candle extremes except known exit, exit time only when resolved; Fixed overlap uses a verified publication in preceding five minutes, not scan-start. New logic version isolated for performance stats; legacy rows retained and not treated as new evidence.
- Working Range: report worker errors and queue rejection; a known incomplete scan generation blocks new BUY and invalidates pending confirmations spanning it. Existing reserved broker intent reconciliation remains available when queue flush fails. No changes to candidate thresholds, target, stop, trailing, or fixed factor selection. The queue failure marker is process-local, not a substitute for physical-device restart tests.

## Acceptance status
- Goal: >=1% improvement per build on comparable measured workload, never assign an unobserved score.
- No guarantee of 100% price prediction or target hit, or device/network availability. Pattern recognition correctness and trading outcome are separate. Keep AutoBuy OFF during separate TEST package acceptance. Do not run two authenticated engines simultaneously.
- New cache is local to this package; research backup continuity still needs device validation. Source governance remains fail closed.
