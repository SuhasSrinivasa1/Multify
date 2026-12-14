# v9.0.82 Swing Entry Zone Alert TEST
## Existing implementation reused
- Existing large-cap swing selection: price > EMA20 > EMA50, five-day return >=1%, twenty-day >=1.5%, relative strength >=0.25 percentage points and peer breadth >=50%.
- Existing EOD pullback zone: EMA20 to min(last EOD close, EMA20*1.01), preferred min(last EOD close, EMA20*1.005). Distant flag when EOD close >5% above EMA20.
- Existing completed Fixed discovery sweeps already contain NSE-wide LTP observations. TradingRepository forwards the existing sweep to EquityEodResearchRepository; no additional Groww requests are introduced.
- Existing UI correctly says a zone touch is not a BUY; no target or stop is sourced by this swing policy.
- Existing large-watch outcome journal is EOD-anchored and records third future EOD close. It is not an intraday alert fill.
## Change
A separate swing entry alert journal persists EOD setup geometry and state in the existing portable EOD SQLite database. It evaluates each qualified completed Fixed sweep using its completion timestamp, not a stale UI snapshot. It requires a <=180s sweep-completion timestamp and a positive symbol LTP. First observed price inside EMA20..EMA20+1% zone generates one notification per symbol/EOD setup. Price below EMA20 invalidates the setup; a changed EOD candidate is disarmed. Notification permission/channel failures are logged and are not marked as delivered. One notification per symbol/setup; no repeats.
Pulse persistence is updated from five-minute throttling to >=75s spacing, aligned with the ~90s scan intent and the UI's 180s freshness check. Existing Fixed sweep itself is unchanged.
## Important limitations
The sweep timestamp is a client completion timestamp, not verified exchange tick age or per-symbol quote receipt time. This is a zone-touch alert, not a stabilization/recovery confirmation, not a BUY, not a fill, and not an execution signal. Target and stop remain blank rather than invented. Distant EOD setups carry a warning. A below-EMA20 quote disarms that EOD setup for the day.
## Benchmarking
Record each qualified sweep's setup count, matched/missing quotes, zone observations, new zone entries, invalidations, alert candidates, notification permission blocks, notification post success/failure, EOD setup date, sampled LTP and completion timestamp. No Groww calls added. Benchmark alert frequency, coverage, duplicate prevention, invalidations and forward outcomes by setup/day. Future outcomes should use actual first observed alert LTP as a sampled reference, next completed EOD sessions (1/3/5), high/low-based MFE/MAE when valid OHLC exists; same-day target/stop touches are ambiguous. Distinguish EOD direction proxy from an intraday fill. No results yet.
## Promotion guard
Use the existing research standard: >=100 matured events, >=20 independent days, >=90% observed success, >=85% Wilson lower bound, and chronological holdout evidence before a research freeze. This is not automatic live-trading promotion. No Fixed, Forecast, Working Range, Beta or order path changes. AutoBuy remains separately controlled.
## Tests
Pure policy tests cover fresh/incomplete/stale sweeps, in-zone, out-of-zone, below-zone invalidation, missing quotes, invalid geometry, and no re-alert after alert/invalidation. Android CI, device notification delivery, backup/restore and real-session benchmarking remain pending.
