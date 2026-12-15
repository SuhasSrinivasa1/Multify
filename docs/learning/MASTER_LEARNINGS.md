# Master learnings — Multify Trader Pro / Phayra

Snapshot: 2026-12-11. Active source line inspected: v9071-daily-top-five-research-20261211 at fef0516b136234cc9ed1e57afbd834c6bbb26da2.

## 1. Executive conclusions

1. Preserve Fixed. The current canonical Fixed contract is FIXED-V741-20261021-190239-FINAL, with 107 canonical learning calls and the 1.1161043030113955% reference target. Current instructions freeze the 40-factor scoring, 15-minute completed-candle inputs, PRIMARY confirmation, publication rules, target and SELL/trailing behavior. A historical result from v7.9.17 is a performance observation, not permission to replace the current source contract.
2. Keep Forecast frozen. Historical Forecast experiments and learning code do not authorize changing its live production behavior. Research-only labels must not feed Fixed or create orders.
3. Working Range is separate. Its v0.3 candidate, entry and exit policies are separate from Fixed. The current one-day replay is too small to promote any threshold.
4. Daily Top 5 is research-only. v9.0.71 adds a consolidated morning ranking screen. It has no validated live-session benchmark yet and must not authorize a BUY or short order.
5. Execution protection outranks new exposure. A local stop intention is not protection. Only broker-confirmed active identified GTT status qualifies. Reconcile unknown BUY acknowledgements and child SELLs; never blindly resubmit or silently leave an unprotected holding.
6. Count actual network dispatches. Logical API calls, cache lookups, governor waits and actual HTTP wire requests are different measures. Latest export had 22,473 Alpha wire requests, 3 HTTP 429s, 0 Beta wire requests and zero cache hits in the research-cache counters.
7. A one-day hit rate is not a strategy proof. All current Dec 11 performance data is one session. Repeated symbols, censored outcomes, sampled LTP, execution costs and market regime prevent a profitability claim.
8. Preserve the evidence, not just the APK. Source notes, raw export hashes, event-level replay CSVs, experiment outcomes and a mandatory per-PR learning note now form the permanent record.

## 2. Authority, source lineage and frozen contracts

### Fixed
The code's FixedFinalContract identifies:
- Contract: FIXED-V741-20261021-190239-FINAL.
- Source commit: ca0eecaf63d2cc3500e11fd73f8de9bf2d87e39f.
- Canonical learning calls: 107.
- Reference target: 1.1161043030113955%.
- Minimum Fixed publication price: strictly above ₹100.
- Contract comment identifies the 09:15–15:30 IST session and Fixed-only remaining-wallet execution sizing as explicit overlays.

The current project charter additionally freezes Fixed's 40-factor scoring, 15-minute production inputs, completed-candle semantics, PRIMARY confirmation, selection/publication behavior and existing target/SELL thresholds. The root FIXED_FINAL_LOCK.gitsha protects the exact locked source region. Do not replace the lock or alter a protected policy as a routine optimization.

Important distinction: the historic v7.9.17 log note reports the best documented earlier recommendation price-movement sample (19 calls, 10 reached +0.5%, 9 reached +1.0%). It does not supersede the canonical v7.4.1 source contract, does not establish target-before-stop order and is not realized profitability.

### Fixed capital protection
Current source policies show:
- Common CNC LONG hard stop: −2.0% from actual average filled entry.
- Stepped trail arms at +0.55%.
- Initial protected gain: +0.50%.
- Ratchet step: +0.10%.
- A stop trigger is not a guaranteed fill at the trigger price; gaps and slippage remain possible.
- Existing tighter broker-side protection must not be loosened.

### Working Range is not Fixed
Current Working Range v0.3 source values include:
- RSI ≥75; RVOL ≥1; green-volume share ≥80%.
- Volume acceleration between −0.50 and 30.
- Strict EMA9>EMA20>EMA50, positive EMA9/20 slopes and positive MACD histogram slope.
- Target requirement ≤1.6 ATR; at least 38 minutes to close.
- Candidate age ≤36 minutes; drift from first qualification ≤1.6%; two consecutive observations within five minutes.
- Execution guard: confirmation age ≤120 seconds, maximum confirmation drawdown 0.75%, maximum run-up from first qualification 0.75%.
- Separate exit: −1% hard stop and full target; no Fixed +0.55/+0.50/+0.10 trail.

These are source facts, not a claim that the current values are optimal. Any threshold change requires explicit approval and a new shadow experiment.

### Forecast, Alpha and Beta
- Forecast remains frozen unless explicitly approved.
- Alpha is the exclusive execution/protection account.
- Beta is strictly read-only. The Beta GET-only interceptor is a safety boundary.
- A Beta discovery rescue does not grant order authority.
- Shadow models, Daily Top 5, 5m challengers and counterfactual labels cannot authorize AutoBuy.
- Do not infer two-account capacity from architecture alone: the latest Dec 11 export had zero Beta wire calls.

## 3. What the Dec 11 raw evidence actually says

The two overlapping exports were deduplicated. The later full research backup has 60 entries; the earlier diagnostics ZIP has 52. Of the 52 shared filenames, 27 are byte-identical and 25 differ; the later backup adds eight entries. The replay package documents its dedup keys and horizon rules.

### Fixed recommendation outcomes
Latest v9.0.69 export:
- 44 distinct Fixed recommendation events.
- Sampled first-touch: 22 target-first, 7 stop-first, 15 unresolved/ambiguous.
- Target-first rate is 50.0% of all events, or 75.9% of the 29 resolved events. Always show both denominators.
- No broker orders were sent in this export; this is not realized P&L.
- App-tracker full-session MFE median +1.126%, p90 +4.253%, max +11.317%; MAE magnitude median 1.080%, p90 2.694%, max 5.812%. These are sampled price observations, not fill-based trade returns.

Matched sampled horizons after the recorded scan-start reference (not broker fill), using completed full-market LTP sweeps:

| Horizon | Matured | +0.50% | +0.55% | +1.00% | Full 1.1161% target |
|---|---:|---:|---:|---:|---:|
| 15m | 41/44 | 10/41 | 10/41 | 3/41 | 2/41 |
| 20m | 39/44 | 14/39 | 14/39 | 4/39 | 3/39 |
| 30m | 36/44 | 19/36 | 18/36 | 10/36 | 8/36 |
| 60m | 30/44 | 23/30 | 21/30 | 17/30 | 16/30 |

The 60-minute horizon censors 14/44 events. “Reached” means a sampled LTP observation reached the level; it does not establish intrabar ordering, execution or net profit. The 9:15–9:30 window has no usable dedicated cohort in this export. The available broad buckets are too small to justify 14:30/14:45 cutoffs.

### Discovery and scan latency
- 175 scan attempts: 172 completed, 3 failed/deferred.
- Completed scan duration: median 91.874s, p90 128.324s, max 507.650s.
- Completed scan-start spacing: median 93.457s, p90 132.890s, max 802.551s.
- 3,793 scan observations across 172 scan generations: 766 PRIMARY, 509 SECONDARY, 2,518 RESEARCH; 115 unique symbols.
- 174 market-wide sweeps; median universe 2,648, median valid prices 2,441, median coverage 92.18%. One LTP batch error.
- Market-path baseline is the first app-observed sample, not verified exchange open. Sparse LTP is not a continuous price path.

A nominal 90-second schedule is not a 90-second completion guarantee. Do not reject a valid recommendation solely because one scan was slow without a separately approved rule.

### Publication and first-PRIMARY drift
Across 44 publication records:
- First PRIMARY to publication: median 449.6s, p90 4,953.2s, max 16,404.7s. This includes carried episode age and should be split from current-episode age.
- Current episode to publication: median 274.3s, p90 1,083.5s, max 2,076.8s.
- Source client quote response to publication: median 26.2s, p90 41.9s, max 58.9s.
- First-PRIMARY to recommendation reference price drift: median +0.0068%, p90 +0.8635%, max +1.2756%, min −0.8900%.
- Zero of 44 publication records had a verified exchange quote timestamp.

Client receipt time is not exchange tick age. Scan start, candidate qualification, quote response, notification publication, BUY attempt, broker acknowledgement, fill and verified GTT must remain separate timestamps.

## 4. Working Range — baseline and challenger learnings

Dec 11 Working Range throughput:
- 3,811 evaluations; 144 qualifying observations; 3,667 rejected observations.
- 14 first-qualification events; 11 confirmations; 2 expired; 1 dropped.
- Only 600 recent rejection observations retained out of 3,667 total. This is not a full rejected-candidate archive.
- All 11 confirmations reused the same completed 15-minute candle; repeated scan confirmation did not mean fresh technical candle information.
- Median first-qualification-to-confirmation delay: 2.07 minutes (range 1.42–4.28 minutes).
- Zero additional Groww discovery calls; thresholds unchanged; AutoBuy was off.

Keep these three observation paths distinct:

| Observation source | Target | Stop | Unresolved | Meaning |
|---|---:|---:|---:|---|
| App tracker full session | 8 | 2 | 1 | Original candidate tracker |
| Independent broad full-session sweep | 7 | 3 | 1 | Market-wide sampled LTP path |
| Matched 60m baseline replay | 6 | 3 | 2 | Same 60m horizon and confirmation anchor |

They differ because the candidate tracker and market-wide sweep do not observe identical prices at identical times. Neither is tick-by-tick truth. Never overwrite one with another.

The matched 60m baseline replay: 11 events, 6 target-first, 3 stop-first, 2 unresolved; median MFE +1.622%, median MAE −0.708%; mean simulated net +0.099% after an assumed 0.30 percentage-point round-trip cost, but −0.065% under sampled adverse-stop stress. This is not realized P&L.

Best one-day in-sample challenger was stabilization / normalized continuation: 5 target-first, 0 stop-first, 1 unresolved from 6 matured events; mean simulated net +0.614%. This is the highest observed research result, not a validated champion. It was selected from the same one-day data after trying multiple variants, so overfit risk is high.

Other notable one-day variants:
- Volume acceleration maximum 10: 6/1/2 from 9; mean simulated net +0.410%.
- Green volume share ≥70%: 7/2/3 from 12 matured (13 total); mean +0.254%.
- Baseline: 6/3/2 from 11; mean +0.099%.
- RSI≥70: 7/7/2 from 16; mean −0.206%.
- RSI≥65: 7/7/3 from 17; mean −0.217%.
- Immediate first-qualification entry: 4/6/1 from 11; mean −0.397%.
- Strict adjacent-scan confirmation: 5/5/1 from 11; mean −0.188%.

No challenger changes the production candidate, confirmation, target, entry or exit policies. See the complete 19-variant × 3-horizon CSV in benchmarks/working-range-variant-comparison.csv.

Fixed-to-Working-Range transfer: 44 Fixed events; 28 matured at 60m; 13 target-first, 6 stop-first, 9 unresolved among matured; 16 censored. Of 13 matured target-first cases, 8 failed at least one current Working Range gate. Overlapping rejection reasons: green-volume share (5), MACD slope (3), EMA alignment (1), RSI (1). This is a research opportunity, not proof that those gates should be relaxed.

## 5. Timeframe and timing
- The current Fixed production input is 15-minute completed candles.
- The Dec 11 5-minute shadow comparison contains one pair and zero forward price observations. No 5m superiority claim is supported.
- Do not switch Fixed to 5m at 9:45. Compare 15m baseline, 15m qualification + 5m timing, scheduled switch and adaptive research on the same candidate population and matched horizons.
- Early opening window evidence is inadequate; do not extrapolate from 4 “morning after 09:30” events.
- Late-session 60m bucket after 13:00 has 9 matured events and 2 full target observations. It does not validate a 14:30 or 14:45 production cutoff.

## 6. API, cache and account capacity

Latest Dec 11 actual wire dispatches:

| Account | Category | Wire requests | HTTP 429 |
|---|---|---:|---:|
| Alpha | Live data | 17,496 | 2 |
| Alpha | Historical | 3,816 | 0 |
| Alpha | Non-trading reads | 1,160 | 1 |
| Alpha | Auth | 1 | 0 |
| Alpha | Orders | 0 | 0 |
| Beta | All categories | 0 | 0 |
| **Total** | | **22,473** | **3** |

Endpoint counts: LTP 9,196; quote 8,300; historical candles 3,816; holdings 387; positions 386; order list 386; token 1; user detail 1.

The local app configuration observed in this export was Live Data 10/s and 300/min; Historical 1/s and 45/min; Non-trading 12/s and 360/min; Orders 6/s and 150/min; Auth 3/s and 20/min. These are app governor values, not proof of Groww's hidden endpoint/account limits. Recheck official Groww documentation whenever changing API policy.

There were 19,059 governor waits: Live 16,522 (34,545,677ms aggregate), Historical 1,772 (1,030,792ms), Non-trading 765 (405,693ms). Total aggregate wait is 35,982,162ms (~10.0 request-hours) across requests; it is not elapsed wall-clock time. Maximum individual wait was 13,880ms.

Three actual 429s, with no Retry-After header:
1. 10:14:32 IST — Alpha GET /v1/live-data/ltp, category LIVE_DATA; logged usage 1/s, 27/60s; 90s local cooldown; 596ms response.
2. 11:04:06 IST — Alpha GET /v1/live-data/quote, category LIVE_DATA; logged usage 2/s, 73/60s; 300s local cooldown; 74ms response.
3. 14:52:21 IST — Alpha GET /v1/holdings/user, category NON_TRADING; logged usage 1/s, 4/60s; 90s local cooldown; 665ms response.

Calculated preceding same-category request counts (excluding the rejected request) were 1/27, 2/73 and 1/4 over 1s/60s; last same-category spacing was 597ms, 81ms and 676ms. There was no same-category request in flight at rejection; the holdings rejection overlapped one request from another category. These observations do not identify the provider's hidden limit or prove a specific request caused the rejection.

Research cache counters: 0 hits, 21,312 misses; single-flight duplicate followers prevented: 0. This is a clear optimization measurement, not proof of a specific TTL root cause. Never use cached quotes to authorize execution.

Beta had zero wire calls. The latest session cannot determine whether two accounts are sufficient or whether Beta has useful spare capacity. Do not increase request rates or add accounts until purpose-level dedup, cache reuse, pacing, coverage and Alpha protection priority are measured.

## 7. Safety, GTT and Android

The Dec 11 export had AutoBuy disabled and zero order-category wire calls. Ten OVERNIGHT_PROTECTION_VERIFIED audit events each reported zero tracked holdings and zero active broker GTTs. This is not a successful live GTT protection test.

The watchdog recorded 63 RUNNING, 3 BROKER_API_COOLDOWN, 3 FIXED_SCAN_PROGRESS_STALE, 1 FIXED_WORKER_DOWN and 1 FIXED_WARMING state. Do not hide these states in aggregate “healthy” labels.

P0 acceptance remains open: fresh Alpha executable quote, cash/exposure reservations, deterministic BUY ID and missing/null acknowledgement reconciliation, partial fills, immediate verified GTT, failed GTT and child SELL reconciliation, insufficient-share recovery, explicit UNPROTECTED HOLDING alerts, no new BUY while any app-owned holding is unprotected, RMS margin rejection handling, no blind SELL block, restart/overnight watchdog recovery and broker-confirmed acceptance tests.

Build verification, unit tests and source-parity checks are necessary but do not prove device background behavior, broker protection or profitable execution. Keep test and broker-confirmed results separate.

## 8. Data retention and export
- The factor export contained 3,811 JSONL rows / 55,138,425 bytes; queue barrier completed; 0 dropped tasks; 0 evicted rows in this process; retention cap approximately 60 MiB.
- The full backup ZIP itself was staged and checksum-verified, but the research-backup manifest classified research data as partial/empty: five SQLite research databases had zero business rows. A ZIP status of “verified complete” does not prove the learning databases are populated.
- Archive row counts, checksums, export/import round-trip and restored-row counts must be checked on every release. Never uninstall the only app instance holding local research, order or GTT metadata until restore is verified.
- Public GitHub receives sanitized aggregates and archive hashes, not raw account/position audit files.

## 9. Daily Top 5 (v9.0.71)

Daily Top 5 is a separate research engine, not a Fixed/Working Range replacement.
- Morning list is locked once in 09:00–09:15 IST from prior-session data and news known by the 09:00 cutoff; a missed window must not be backfilled with hindsight.
- Three long slots are reserved; up to two bearish ideas may be shown. Weak evidence must leave a slot empty rather than force a pick.
- Sources: Fixed, Working Range, Equity Watch, historical lows/rebounds, institutional disclosures, news and market/sector context. Correlated Fixed/Range votes count as one evidence family.
- No AutoBuy, no short order and no new Groww calls from the ranking model.
- Initial weights are heuristic; score is not a calibrated probability. DailyTop5 has no live-session benchmark yet.
- Local learning is bounded and requires prior matured outcomes; code does not self-modify. OS scheduling is best effort, not exact-minute guaranteed.
- Full holiday calendar, portable restoration of its new local journal, complete source fallback coverage and multi-day outcome validation remain open.

## 10. Durable engineering principles
- One Fixed worker per service instance; unique scan IDs; event-level recommendation identity. Same stock can produce a genuinely new recommendation event; duplicate processing of the same event must be suppressed.
- Keep market-wide discovery, detail quote, history, holdings, positions, order list, GTT and order mutation purposes separate in telemetry.
- Share safe completed historical bars; single-flight identical in-flight requests; use cache only for research and always bypass it for fresh execution quotes.
- Protect orders/GTT first; low-priority research/prefetch yields.
- Do not classify a successful HTTP response with missing symbols as complete market coverage.
- Unknown/missing inputs stay UNKNOWN, not zero or positive.
- Keep 15m and 5m populations matched; no lookahead; include rejected candidates and non-publications.
- Train only on earlier completed sessions; cluster repeated events by symbol/day; use walk-forward holdouts and realistic fees/slippage.
- Preserve source lineage and build from one explicit branch/commit. Never merge divergent historical PRs simply because their version numbers are higher.

## 11. Open work — do not mark complete without evidence
- P0 live order/GTT/protection failure-path validation.
- P1 API request purpose and cache-hit improvement; exact 429 response/request telemetry; history reuse; single-flight; verified-empty polling only when safe; Beta capacity assessment.
- P1 complete research backup/restore and full rejected-candidate retention; first-PRIMARY continuity; full-market and section outcome reconciliation.
- P1 matched 5m/15m cohorts, time-window analysis and Daily Top 5 live-day evidence.
- P2 Android frame/heap/GC/database/worker profiling on the target device.
- Current P0–P3 acceptance document remains authoritative for the latest branch's partial implementation status.

## 12. Historical cross-version engineering learnings

The version-by-version details are consolidated in HISTORICAL_ENGINEERING_LEARNINGS.md. The most important carry-forwards are: do not serialize all Beta discovery behind one permit; distinguish app queue/governor wait from broker 429; do not assume a connected second account doubles broker capacity; do not treat a ZIP as a complete research backup without populated DB row counts; preserve history before uninstall; retain reset-aware PRIMARY episode attribution; measure repeat recommendations separately without suppressing them automatically; and profile synchronous persistence, telemetry volume and Android frame time before blaming LazyColumn or adding threads.

## Dec 15 evidence correction and v9.0.83
Raw v9.0.81 morning archive reprocessed against actual publication provenance; 0 full-target post-publication observations in 8 events, one +0.50/+0.55, 7 with samples, zero 60m matched. Legacy scan-start anchor was invalid for publication outcomes. See [partial-session benchmark](benchmarks/v9.0.81-2026-12-15-partial.md) and [no-repeat register](NO_REPEAT_REGISTER.md). No strategy threshold promoted. Preserve v9.0.82 swing alerts and add candle after-cost/censoring accounting and restore. Actual device, broker and latency evidence remain required.

## Dec15 Working Range timing and alert eligibility
See benchmarks/working-range-2026-12-14-15-review.md. TAC no offer at confirmation, EPIGRAL tracker missed sampled stop. Both used same completed 15m bar twice. Preserve P3 path and matched independent-day validation; notification research-only, no execution change. Fixed notification dispatch itself was sub-second after order path; earlier research detection is not proven actionable lead.
