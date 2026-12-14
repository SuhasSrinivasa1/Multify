# v9.0.82 Swing Entry Zone Alert TEST

## Learning sources read
- Existing v9.0.81 source: SwingPullbackResearchPolicy, SwingMarketContextPolicy, LargeCapEquityResearchPolicy, EquityEodResearchRepository, EquityResearchScreens, SectionWatchJournal, TradingRepository completed Fixed-sweep integration and current service scan cadence.
- User screenshot from Equity Watch showing EOD pullback references with target/stop unavailable and "WAIT for saved session result".
- Existing large-watch learning UI standard: >=100 matured calls, >=20 independent days, >=90% observed success and >=85% Wilson lower bound, plus chronological holdout.
- Existing project learning notes show previous diagnostic windows with zero market-session observations cannot establish strategy performance. No raw December 14 swing touch/alert outcomes were present in the accessible summaries.

## Prior attempts checked
- The existing EOD swing candidate and EMA20 pullback reference already existed. Do not duplicate its selection engine.
- The existing SectionWatchJournal SWING_TOUCH mode uses a preferred EOD reference and third future EOD close. It is not an intraday alert fill.
- The Fixed discovery path already forwards the existing qualified full-universe LTP sweep to EquityEodResearchRepository.captureFixedLivePulse. No additional Groww requests or separate quote loop are needed.
- Existing pulse persistence is throttled to five minutes for UI display. Keep this cache throttle unchanged; the alert evaluator consumes each queued completed sweep independently.

## Hypothesis and intended scope
- Retain the existing swing candidate rule: close > EMA20 > EMA50, five-day return >=1%, twenty-day return >=1.5%, relative five-day strength >=0.25 percentage points and peer breadth >=50%.
- Retain the existing EOD pullback zone: EMA20 through min(last EOD close, EMA20*1.01), preferred min(last EOD close, EMA20*1.005).
- Persist one alert state per symbol and EOD setup date in the existing portable EOD SQLite database.
- On the first observed positive LTP within the zone from a qualified completed Fixed discovery sweep, post one research notification per symbol/setup. A below-EMA20 sample invalidates that setup. A changed EOD cohort disarms unalerted stale setups only when the usable candidate universe is ready (>=50 calculated rows).
- Ignore incomplete or older-than-180-second sweep-completion samples. Notification permission/channel failures are recorded and are not marked as delivered. UI displays armed, alerted, pending or invalidated state.
- Alert says zone reached, not BUY. No target/stop is invented. Distant EOD extension carries a warning.

## Benchmark comparison
- Baseline is passive EOD watch + preferred pullback reference, with no alert.
- Challenger is event-driven zone-touch notification from existing Fixed discovery sweeps. It adds zero Groww API requests and does not change Fixed ranking, publication, confirmation, order, GTT or sell paths.
- Per session record: eligible setup-days, qualified completed sweeps, matched and missing symbol quotes, zone observations, new zone entries, invalidations, alert candidates, notification post requests, permission/channel blocks, post failures and duplicates prevented.
- Existing five-minute pulse-cache persistence remains unchanged. Alert evaluation runs independently on each queued sweep before that cache throttle.
- Outcome analysis should use the first observed alert LTP as a sampled reference, not a fill. Evaluate next 1/3/5 completed EOD sessions after alert day; report close return and OHLC MFE/MAE only when high/low data exist. Same-day high/low cannot establish post-alert sequence. A daily bar touching both favorable and adverse thresholds is ambiguous. Missing future sessions are censored.
- No live performance comparison is available yet.

## Evidence and sample size
- Accessible December 14 benchmark summaries do not contain raw swing entry alert events, first-touch quotes or mature alert-price outcomes.
- Current measured precision, false-alert rate, MFE, MAE and profitability are therefore not established.
- The sweep completion time is client-side timing, not verified exchange tick age or per-symbol quote receipt time. The notification explicitly discloses this limitation.
- Do not interpret existing EOD swing outcomes as intraday entry performance.

## Frozen contracts and safety impact
- Fixed 40-factor scoring, 15m production inputs, PRIMARY confirmation, target, stop, trailing and broker-protection paths unchanged.
- Forecast and Working Range unchanged. Beta remains read-only. Alpha remains the only execution account.
- Swing notifications have no BUY/SELL/GTT authority. AutoBuy remains separately controlled.
- No additional Groww requests; no new quote/historical endpoint; no stale cached quote may authorize a trade.

## Tests and validation
- Pure policy tests cover qualified fresh sweeps, incomplete/stale sweeps, in-zone and above-zone observations, below-EMA20 invalidation, missing quotes, invalid zone geometry and no repeat after alert/invalidation.
- Persistent journal uses additive CREATE TABLE IF NOT EXISTS in the existing portable EOD database; no destructive database version migration.
- Android CI passed on current runtime-equivalent branch (run 49339639218, retry attempt 2): 705 Android unit tests passed, APK identity and signature verification passed, artifact 16783396578 uploaded. First attempt hit Maven Central HTTP 429 for MockWebServer; retry passed. Physical-device notification delivery, backup/restore and real-session benchmarking remain pending.

## Decision
Keep Swing Entry Alert V1 as a research-only TEST. Do not promote thresholds or enable automated swing trading. Require >=100 matured alert-price observations across >=20 independent sessions, >=90% observed success, >=85% Wilson lower bound and chronological holdout evidence before considering a research freeze. These are evidence gates, not a guarantee of future performance.
