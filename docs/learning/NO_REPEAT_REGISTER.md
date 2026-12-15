# No-repeat register — attempts, outcomes and guardrails

This register prevents repeating a previously tested change without explaining what is materially different. “Not promoted” does not mean the hypothesis is permanently false; it means the same test must not be repeated as if it were new.

| Experiment / implementation | Observed result | Current decision |
|---|---|---|
| Replace 15m Fixed with 5m / switch at 9:45 | Only one 5m pair and zero forward observations in latest export; indicator meaning changes with timeframe | Do not switch production. Continue matched shadow only |
| Immediate first-qualification Working Range entry | 60m: 4 target-first, 6 stop-first, 1 unresolved; mean simulated net −0.397% | Rejected as current entry proposal |
| Require strictly adjacent scan confirmations | 60m: 5 target-first, 5 stop-first, 1 unresolved; mean −0.188% | Rejected as current proposal; retain current confirmation |
| Blanket RSI ≥65 | 7 target-first, 7 stop-first, 3 unresolved; mean −0.217% | Do not use as standalone filter |
| Blanket RSI ≥70 | 7 target-first, 7 stop-first, 2 unresolved; mean −0.206% | Do not use as standalone filter |
| Green-volume share ≥75% | Same 11-event outcome as baseline | No demonstrated effect in this sample |
| Green-volume share ≥70% | 7/2/3 from 12 matured; mean +0.254% | Shadow hypothesis only; changes candidate population |
| Volume acceleration maximum 8 | 6/2/1 from 9; mean +0.294% | Shadow hypothesis only |
| Volume acceleration maximum 10 | 6/1/2 from 9; mean +0.410% | Shadow hypothesis only; do not turn into production veto |
| Volume acceleration maximum 12 | 6/2/2 from 10; mean +0.239% | Shadow hypothesis only |
| Stabilization / normalized continuation (RSI≥65, RVOL 1–5, non-negative RSI slope, 15m range≤2 ATR, other baseline gates) | 5/0/1 from 6; mean +0.614% | Highest one-day in-sample result; NOT validated, do not auto-promote |
| VWAP maximum 4 ATR | 6/3/1 from 10; mean +0.052% | No compelling improvement; do not hard-veto on this sample |
| VWAP maximum 4.5 ATR | Same outcomes as baseline | No demonstrated effect |
| Target requirement maximum 1.8 or 2.0 ATR | Same target/stop counts as baseline, mean +0.082% | No demonstrated improvement |
| Drift maximum 0.75% | Same outcome counts as baseline | No demonstrated improvement |
| 60-minute-to-close gate | Same outcome counts as baseline | No demonstrated improvement |
| New completed 15m candle required | Only one event; censored/stop-stressed result −1.3% | Inconclusive, not a validated improvement |
| Treat all target-ever touches as wins | Ignores whether stop occurred first | Prohibited; use first-touch ordering and censoring |
| Treat app tracker as the only outcome path | Misses some market-wide adverse observations; broad sweeps miss some tracker target observations | Keep tracker and independent sweep side by side |
| Treat sparse LTP as continuous tick path | Sampling gaps can hide intrabar order | Prohibited |
| Treat client quote receipt as exchange tick age | Exchange timestamp absent in 44/44 Dec 11 publications | Keep client and exchange timestamps distinct |
| Raise API request rates after a 429 | Latest 429s occurred at low local recorded counts; hidden limits unknown | Do not increase caps without official docs and matched tests |
| Assume Alpha+Beta means twice the broker capacity | Beta had zero wire calls in latest export | Capacity verdict not established |
| Trust cache effectiveness without hit data | Latest cache counters: 0 hits / 21,312 misses | Measure hit/miss/TTL/inter-request gap before claiming benefit |
| Use cached research quote for BUY/SELL | Stale quote can authorize an unsafe trade | Prohibited; fresh Alpha execution quote required |
| Reduce holdings/order/GTT monitoring unconditionally | Could weaken protection during managed exposure | Optimize only verified-empty state; preserve fresh safety reads |
| Deduplicate by symbol/day | Suppresses genuinely new setups | Deduplicate by recommendation-event identity |
| Resubmit BUY after missing/null order ID | Can create duplicate exposure | Reconcile broker order list before any retry |
| Treat local stop/GTT intent as active protection | No broker-confirmed order ID/status | Require broker-confirmed active identified GTT |
| Treat “ZIP complete” as full learning backup | Latest backup had five empty research databases | Verify populated row counts and restore round-trip |
| Treat a passing CI/APK as live validation | CI cannot prove Android background scheduling or broker behavior | Separate source, device, paper and broker-confirmed gates |

## Additional anti-regression rules

- Do not change Fixed scoring, 15m inputs, confirmation, target or SELL/trailing thresholds without explicit approval.
- Do not allow research-only labels, Daily Top 5 or Beta to execute orders.
- Do not create arbitrary internet fallback sources without provenance, timestamp, licence/terms review, rate-limit policy and a fallback test.
- Do not classify unknown institutional counterparties as FII/DII. Report disclosure and classification coverage.
- Do not force three long picks when fewer than three meet minimum evidence; an empty slot is safer than a fabricated recommendation.
- Do not claim profitability from +0.50%, +0.55%, target-ever or MFE alone.
- Do not call an unresolved or immature event a failure.
- Do not repeat a parameter sweep on the same session and call it independent validation.

## Historical version-line regressions and proposals to remember

| Attempt / issue | Historical evidence | Carry-forward rule |
|---|---|---|
| Serialize every Beta request behind a single permit (v9.0.39) | Three scan durations rose 117.5s → 136.7s → 155.1s; Beta's measured 172s aggregate wait included 144.3s local queue wait | Use bounded concurrency with central admission and priority. Never serialize the entire network request as a shortcut. |
| Assume 48 detailed candidates fit inside a 90s scan at 8 historical calls/min | 48 independent history requests cannot be serviced in that interval at that budget | Reuse safe completed history prefixes, pace per endpoint, expose coverage and do not invent missing factors. |
| Remove central API admission because endpoint delays were redundant | v9.0.62 removed redundant post-response delays but retained central admission | Remove only measured duplicate waits; never bypass shared rolling windows. |
| Increase app limits after 429 because observed traffic is below local ceiling | v8.3.8/v8.3.9 and Dec 11 show 429s at below-local-budget counts | Endpoint/account/credential/network quotas may differ; official docs and raw 429 telemetry required. |
| Treat a 403 as an archive-format problem or retry continuously | v9.0.51 NSE/Niftyindices/archive hosts returned 403; cooldown and existing data preservation worked | Persist cooldown, do not bypass access restrictions, preserve existing archive and do not add Groww calls. |
| Treat a zero-session import as an empty market history | New installation lost 23 prior sessions; 132 weekdays remained missing after failed NSE imports | Research DB migration and portable restore are P0 data continuity requirements. |
| Trust ZIP success or filename as proof of backup completeness | Dec 11 staged ZIP verified, but five research DBs had zero business rows | Verify per-table row counts, checksums and clean-install restore. Never clear or uninstall first. |
| Repeat recommendation = duplicate stock/day | Nov 26 sample: repeats appeared weaker at 60m (1 target-first, 3 stop-first among 8 matured) but were not proven redundant | Preserve event identity; study 30m vs45m repeat separation in shadow. Do not suppress repeats solely by symbol/day. |
| Carry first PRIMARY timestamp across intervening non-PRIMARY state | Nov 26 audit found inflated repeat-event drift if the reference was not reset | Reset episode provenance correctly; report first-ever, current-episode and confirmation timestamps separately. |
| Assume a LazyColumn is the reason for slow UI | Nov 26 source review flagged repeated whole-state JSON serialization and synchronous SharedPreferences commits; frame telemetry was empty | Profile main-thread frame time, DB/SharedPreferences commits, GC and I/O before changing UI list or adding workers. Version-specific finding; re-audit current source. |
| Archive every 20 recommendations / 3h and clear immediately | This was a proposed policy, not a validated implementation | Checkpointing is reasonable only with verified atomic archive, hashes, row counts and restorable backup; never clear source data based on an unverified ZIP. |
| Treat Univest notification or re-entry as a fresh executable BUY | v7.9.42 learning-only notes preserve unmatched notifications and verified returns separately | Univest is research-only; parse emoji ticker formats, pair entry/exit by event, and do not generate duplicate executable orders. |
| Allow a research/Forecast short idea to create a short order | Older v6.9/v7.x notes describe tiers and exploratory shorting; later architecture removed short execution | Daily Top 5 may show bearish research, but no short order authority. |
| Assume a local stop intent means GTT protection | Historical notes show deferred/failed GTT paths and unresolved child SELL risks | Immediately reconcile actual broker order ID/status; explicit unprotected alerts; block new exposure. |
| Use one global boolean for concurrent critical BUY/SELL operations | Historical parallel-buy review flagged the race | Use a concurrency-safe operation count and per-symbol coordination plus atomic cash reservation; test all race/failure paths before enabling AutoBuy. |
| Defer GTT creation to a periodic position monitor | Historical safety review identified the exposure window | Attempt protection immediately after confirmed fill and verify broker-side status; do not continue silently on failure. |
| Auto reauthenticate after 401/403 without operator visibility | v9.0.61 invalidates stale token and requires explicit reconnection | Keep auth recovery visible; no automatic credential/TOTP action. |
| Use fixed after-hours polling interval regardless of holdings | v9.0.51/Dec 11 show many holdings/positions/order reads during verified-empty state | Slow only when inventory is freshly verified empty, no pending intents/orders, no GTT and no external exposure; restore safety cadence immediately otherwise. |


## Additional historical cross-version items

- v9.0.39 Beta single-permit serialization was an application-created bottleneck; do not repeat global network serialization. Use bounded concurrency and a shared governor.
- v9.0.40 detail queue wait was separate from discovery throughput; do not promise a 90-second full scan if dozens of sequential historical calls are required.
- v9.0.51 NSE 403 recovery should persist cooldown and preserve data; do not bypass source access controls or increase Groww traffic.
- Earlier app installs lost 23 local EOD sessions when the app was uninstalled; do not uninstall before verified portable DB migration.
- Nov 26 repeat recommendations looked weaker in a small 60m sample; run matched 30m/45m shadow tests, do not suppress repeats by symbol/day.
- Nov 26 PRIMARY progression could retain stale first-PRIMARY across a non-PRIMARY state; keep reset-aware episode attribution.
- Historical source review flagged synchronous whole-state JSON persistence and absent frame telemetry; profile current device before changing UI lists or adding workers.
- 20-event/3-hour auto-archive was a proposal only; never clear working data before atomic verified archive and restore.
- Do not automatically reauthenticate after 401/403; invalidate token and require visible operator action.
- Per-symbol BUY coordination and synchronized cash reservations may improve distinct-stock concurrency, but no parallel-order change is safe without immediate broker-verified GTT, concurrency-safe critical-operation tracking and failure-path tests.
- Do not defer protection to a later monitor or treat local protection intent as broker GTT.
- Univest is learning-only; re-entry and duplicate notification are not a new executable BUY. Old five-recommendation setting was a maximum, not quota.

## Dec 15 v9.0.81 raw partial-session recurrence
- Never infer publication as scan-start +90 seconds. The ALUFLUOR target sample was 34s before publication. Require actual per-event publication anchor, distinguish per-request client start and sweep completion; unknown excluded. Legacy raw records retained. Regression test required.
- Never equate target touch with after-cost win. Candle setup counts, trigger, ambiguous, censored, target/stop and net win/loss are separate. Missing bars must not be losses. Restore by event identity without replaying alerts.
- Never assume empty broker inventory from zero app-owned rows or zero active GTTs. Log verified-empty reason, snapshot ages and external inventory counts; preserve protection polling.
- Never call a nominal 90-second scheduler a completed 90-second scan. Discovery median 226.5s; 12 completed scans median 260.6s. Zero Beta in this session; no account capacity conclusion.
- Do not assume cache TTL is sole cause; sampled 16 never seen, 3 expired. Instrument misses, preserve same-account candle provenance and execution cache bypass.
- Daily token expiry is 06:00; notify on disconnected recovery before premarket, never auto-submit credentials. A remote GTT cannot be asserted verified without authenticated broker evidence.
- Aggregate repeated news duplicate log messages while retaining feed counts; do not weaken symbol/sentiment eligibility or fabricate alerts.
- Do not rebuild an existing swing notification engine because an older installed build lacks it. Confirm package/version and retain v9.0.82 implementation.

## Dec15 v9.0.83 afternoon recurrence — evidence only
- Do not fix contaminated publication outcomes by silently starving the tracker. Only 1 direct sample for 6 published events; retain per-batch request-start/receipt clocks from already-paid discovery sweeps, log every skip reason, separate provisional versus direct observations.
- Do not equate a candle scorecard with complete outcome tracking. 20/56 missing-bar censored, 5 horizon-censored, 0 resolved. Revisit pending symbols in bounded research, preserve original horizon and ambiguity, require actual restore evidence across packages.
- Never silently return when swing alert cache is not armed. Zero EOD sessions and no swing events in afternoon export; log setup readiness and explicit no-data state. Restore/rebuild eligible setup cache without relying on the UI. No extra full-market polling.
- Never equate RSS transport success with useful news; 516/697 today rows unresolved; one positive unresolved/stale, no notification post. Keep aggregated duplicates and validate exchange-code mapping/parsed item coverage.
- Do not claim a full-day or two-account benchmark from two partial Alpha-only intervals. 90s cadence still missed; five new 429 despite low observed category counts. Preserve safety.

## Dec 15 v9.0.85 source review — v9.0.86 remedies
- Do not repeatedly download the complete history on a warm symbol; persist validated completed OHLCV, overlap incremental requests, reject conflicts and never trade on cached quotes.
- Do not treat the 60/night warmup cap as completed NSE coverage. Report partial coverage and stale cache separately; never bypass cooldown or protection, or automatically authenticate.
- Do not treat historical context as retrospective live signals. Version and separate legacy and current outcomes; use real publication anchors; exclude terminal-bar post-exit excursions and unknown outcomes.
- Do not allow a dropped/rejected Working Range observation to silently count toward confirmation. Fail closed for new BUY while still reconciling existing reserved broker intents; preserve thresholds.
- Do not confuse the 1% benchmark goal or synthetic date-span proxy with a measured speed/accuracy gain. Match workloads and keep unknown dimensions null.

## Dec 15 portfolio display clarification
- Never label actual Alpha broker inventory or managed positions as paper trades. Distinguish actual holdings, current execution eligibility, and hypothetical averaging/protection levels. Removing a blanket UI label must not enable execution, misrepresent simulated quantities as fills, or hide research-only boundaries.

## Dec 15 manual MIS target
- Never calculate a manual profit target from pre-order LTP or Fixed's canonical MFE target. Use verified average entry fill and +0.60% gross movement in the correct direction, independent of scanner state. Keep older open positions unchanged unless explicitly migrated.
- Never post a standalone full-quantity target order while an independent full-quantity stop is live; both might execute and reverse exposure. Persist exit prepare before cancelling the stop, verify exact remaining broker quantity, and reconcile by durable reference after uncertain submission. Broker-native OCO requires its own acceptance gate. Do not claim app-managed target as broker-held or guaranteed net profit. Preserve real broker rate limits even for manual execution.

## Dec 15 v10.0.0 presentation-only audit
- Do not equate a five-row disclosure display with improved rank accuracy; preserve the ten-row benchmark and all research evidence. Research WATCH is not executable BUY.
- Do not mistake separate UI filters or independent qualification for independent candidate discovery; Working Range still consumes Fixed detail evaluations. Study an independent candidate cohort in shadow before changing live inputs.
- Do not reimplement v9.0.84–86 reliability/Candle changes from old evidence; validate current runtime first. Keep Settings and all runtime policies unchanged for UI-only test.
