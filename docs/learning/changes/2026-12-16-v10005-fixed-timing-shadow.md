# Phayra v10.0.5 — Fixed timing shadow TEST

## Owner request and baseline
Owner approved faster Fixed display, candidate refresh, candle reuse assessment, prefetch review, and combined extension/momentum research. Parent v10.0.4 immediate display, runtime revision db70a4546cca0d5e8ead55b275242b37856cb597, CI 49717386021 passed build and exact locks. Prior 16 Dec morning analysis: 4 published calls, approx 138s median first-PRIMARY-to-publication, 108.4s median scan spacing versus 90s intent. These are prior diagnostic findings, not proof of peak or profitability. Retain all earlier benchmarks.

## Implemented
- Carry v10.0.4 immediate PRIMARY WATCH and confirmed display; no new BUY authority. Full ranked scan computes the real tier first.
- Lifecycle-owned 15s shadow polling: at most five current, unconfirmed PRIMARY candidates; 90s watch lifetime. Prefer actual existing wire LTP samples started after display readiness, with dedup and account/receipt timestamps. If all candidates have recent wire evidence, no additional request.
- Optional one bounded Alpha read-only LTP batch when no active Fixed scan/prefetch, no critical order or managed holdings, broker/recovery ready, minimum 25s until next Fixed scan, at least 12 live requests headroom and no recent 429. At most 12 reserved slots/day persisted before call, 15s spacing, 5s timeout, no same-call retry. Scheduler can legitimately collect no extra samples on a saturated day. No Beta write or order endpoint.
- Shadow candle equality: compare full completed candle values across fresh observations of a candidate, not merely timestamps; bounded 32-symbol memory. No substitution into production or cache-hit claim.
- Shadow combination: VWAP distance >4 ATR, RSI >=70, negative RSI and MACD histogram slopes; missing input means MISSING. This is a new hypothesis only, not a rejection rule or a validated profit predictor.
- Store research-only candidate prices via existing fast candidate evidence store, retain structured diagnostics in existing audit export.

## Unchanged / next work
Canonical Fixed region, price band, breadth, rank, 15m inputs, confirmation, target, SELL, trailing, GTT, Forecast, Settings, portfolio research, morning auth remain untouched. Existing history cache already stitches fresh broker delta with validated overlap, account scope and 12m TTL. Do not skip fresh candles until parity has been demonstrated. Existing prefetch guard deliberately yields to Fixed and protection; full scans exceeding 90s leave little/no usable gap. No speculative increase in concurrency/rate limit or overlapping full sweeps. Actual production candle reuse beyond existing delta stitch, prefetch acceleration, SECONDARY watch and matched horizon outcomes remain open. No claimed latency or accuracy improvement from these new research rules.

## Acceptance
Three new deterministic tests: admission, missing/combined momentum risk, candle parity. Full regression, canonical byte lock, Settings suffix, exact runtime overlay, package/signature CI. Compare baseline and shadow on identical candidate/episode population: detection, quote receipt, display-ready, official publication, sample drift, 0.50/0.55/full-target, stop-first, MFE/MAE, matched 15/30/60m, after-cost results, API cost, skipped/unknown samples. No proof of exchange tick age or true price path from client samples. Confirm no new 429s or protection delays. Device and live acceptance separate. No performance promotion before independent days.

## Installation
Separate debug TEST package. Back up and reconcile holdings/GTTs, stop earlier authenticated engine, configure credentials once, keep AutoBuy OFF initially. Do not run two authenticated engines. No change to trading authority.
