# Swing Entry Alert V1 benchmark
## Baseline
The v9.0.81 swing candidate and EMA20 pullback-zone policy remain unchanged. Candidate filters are price>EMA20>EMA50, five-day +1%, twenty-day +1.5%, relative five-day strength >=0.25 and peer breadth >=50%. Zone is EMA20 through min(EOD close, EMA20*1.01), preferred min(EOD close, EMA20*1.005). Existing historical swing ledger uses future EOD close and is not an intraday entry outcome.
No raw session-level swing alert events or mature alert-price outcomes are present in the supplied December 14 log summaries. Therefore baseline hit rate and alert precision are not established.
## v9.0.82 change
Reuse each qualified completed Fixed discovery LTP sweep; no additional Groww endpoints or requests. Alert once per symbol/EOD setup on first observed quote within the zone, only if sweep completion timestamp is <=180s old. Below EMA20 invalidates. Missing symbols, incomplete sweeps, stale sweeps, changed setups, notification permission and channel failures are separately counted. No duplicate alert within a setup. Sweep completion is client-side timing, not exchange tick age or per-symbol quote receipt time.
## Required denominators
Per session: EOD eligible setup-days, qualified completed sweeps, quote coverage by eligible symbol, zone touches, unique symbol/setup alerts, invalidations, missing quotes, stale/incomplete sweeps, notifications posted, permission blocked, post errors, duplicates prevented. Include time-of-day, cap bucket, sector and distant-pullback flag.
## Outcome study
Use actual first observed alert LTP and timestamp as a sampled reference, not a fill. Evaluate next 1/3/5 completed EOD sessions after alert day; report close return and OHLC MFE/MAE only when high/low data are present. Same-day high/low cannot establish post-alert sequence and is excluded. Daily bar with both favorable and adverse threshold touches is ambiguous. Missing future sessions are censored. Do not equate existing EOD-close swing labels with alert returns.
## Decision gate
No new market results yet. Retain alert policy in research-only status. Existing learning freeze standard: at least 100 matured observations, 20 independent sessions, 90% observed success, 85% Wilson lower bound, chronological holdout. This gate is evidence governance, not a trading recommendation.
