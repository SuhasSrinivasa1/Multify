# v9.0.79 performance/research validation — DRAFT, not a release

Base: v9.0.78 e7557e38eea1ac2c750009c1b2d353346488b4a5 (PR 126). Governance: PRs 119–125; immutable strategy baseline 0ac46360b4522b120c1808f4873c8d2377992e0e; canonical Fixed lock remains untouched. No runtime code changed by this evidence/test commit. No APK or live validation. Keep AutoBuy OFF.

Read existing MASTER_LEARNINGS, NO_REPEAT_REGISTER, BENCHMARKS, RELEASE_GATE, governance constitution, source lock, and v8.3.26 shadow design. See ../benchmarks/v9.0.78-2026-12-14-reported.md for provisional source-tagged benchmark. Do not compare differing scan-start/publication reference cohorts or replace old evidence. No raw ZIPs available in this task.

## Implementation inventory and remaining scope

* Pre-market: 08:45 readiness alert for Alpha auth, recovery, instrument map, data and watchdog; explicit operator reconnect only; 09:15 first scan target. Test no credential automation and no market scan before session.
* Backup: ResearchDatabaseBackup already checkpoints WAL, counts tables, verifies integrity/schema and merges missing rows. Extend existing path only after round-trip device test (all 5 DBs, counts/hash/schema, no current order/settings overwrite). Do not uninstall or clear data.
* Outcome reconciliation: retain independent sweep and tracker chronology, explicitly ambiguous same-bar crossings, report event IDs/reset-aware reference, detect discrepancies like APEX/SETL, no silently rewritten history. Test actual SteppedTrailingPolicy (0.55 arm, 0.50 floor, SECOND trigger 0.75 -> 0.60, then 0.10 increments; -2 initial hard stop). Full Fixed target remains an outcome metric, not an invented exit. Synthetic sampled replay tests added; no claim of broker fills or full replay.
* Cache: GrowwHotDataCacheInterceptor already implements hot cache, single-flight, pre-permit key and execution bypass. FixedHistoricalWindowStore already exists. Instrument cache miss reasons/keys, completed candle boundary parity, full vs incremental, single-flight and wire counters. Reuse validated completed prefixes, never reuse execution quotes. Do not blindly raise TTL of partial candles or duplicate implementation.
* Inventory: IdleBrokerPollingPolicy already has 10-min verified-empty after-hours cadence; TradingRepository already uses verified inventory/GTT snapshots and pending-intent checks. Investigate why actual polling still high (snapshot age, other callers, after-hours service). Log purpose/age/source; never slow external/nonempty, unresolved, pending, app-owned or protection polls; invalidate idle state on intents/reconnect/failure.
* 429: preserve existing central and endpoint governor; no cap increase or extra unconditional delay. Add per-wire trace of account/category/endpoint, 1s/60s windows, Retry-After and separate queue vs cooldown wait. Beta read-only capacity experiment only after configuration and provider terms; no third account recommendation.
* Performance: isolate research workload; benchmark p50/p90, actual cadence, coverage, per-stage wall time, heap/I/O and wire counts; target ~90s median without degrading safety/coverage; no claimed speedup until measured.
* Daily Top 5/virtual portfolios: extend existing preview export with immutable as-of journal and virtual outcome, provenance, weights, model version; no order authority; verify backup/export coverage. No duplicate feature engine.
* 5m idea: experiment FIXED_POST_SELECTION_5M_V1, distinct from existing after-scan rotating paired study (FixedShadowSamplingPolicy, FixedFiveMinuteShadowJournal, FixedTimeframeShadowDecisionPolicy, TradingRepository.sampleFixedFiveMinuteShadow). Existing sampling max 1 symbol/12min, 40% headroom, 30min post-429 quiet period; does not guarantee selection-time sample. New proposed event-specific capture when Fixed PRIMARY already qualifies, using last completed 5m as of selection/publication, no future/incomplete bars. Compare A original publication vs B hypothetical 5m continuation/divergence check, C 09:45 switch research, D adaptive research. Prefer existing validated cache, otherwise bounded asynchronous research only with existing admission/quiet period; no waiting or veto on production publish/BUY, no new trade authority. Mark missing/late/no-capacity explicitly; record true evaluation/availability time, candidate ID, 15m/5m tiers, spread, RSI slope, MACD/volume/ATR, 15/30/60m outcomes, added wire/latency, rejected candidates. After-close replay can test features at prior timestamp but cannot claim earlier executable entry. Preserve independent matched cohort, 20 sessions and 100–200 matured events minimum promotion goal; held-out expectancy/downside after costs and no API regression. No silent production change.
* Preserve Fixed 40 factors/15m/confirmation/target 1.1161043030113955%; Forecast, WR, hard stop, trailing, Alpha-only execution and Beta read-only. Existing Univest/Forecast/manual short discrepancies remain owner-review items, not silently enabled or removed.

## Gate status
Source lock unchanged; new test-only code requires CI run. No runtime fixes claimed; no clean-install restore, raw replay, Android build, APK signature or live execution validation completed. Original v9.0.78 remains rollback reference, not a promoted live release. Runtime updates require separately reviewed lock revision with exact diff; no reset/bypass of old manifests. Record failures and unknowns; do not promote or call this a completed APK.

## Learning sources read
Current governance, master/no-repeat, strategy lock, v8.3.26 design, prior project analysis and owner report.
## Prior attempts checked
Existing 5m sampler, readiness reminder, session worker, cache/single-flight, inventory policy, chronology and backup.
## Hypothesis and intended scope
Implement readiness-only 08:45 startup; event-matched 5m reference capture with existing nonblocking budgeted sampler; independent tracker/chronology audit export. Existing after-close sample budget remains. No before-display gate.
## Benchmark comparison
See Dec 14 provisional report; no new live observations or claimed speed gain.
## Evidence and sample size
Two historical sessions reported; no raw ZIPs in this task. New prospective cohort not yet populated.
## Frozen contracts and safety impact
No Fixed strategy, eligibility, quote freshness, execution or risk threshold change. Calendar market/entry windows unchanged. No live order tests.
## Tests and validation
New calendar and trailing replay regression; Android CI and device verification required. Existing earlier draft statement about no runtime changes is superseded by this addendum. Cache, inventory, restore, actual full trailing P&L and comprehensive research export remain open.
## Decision
Research TEST only. No promotion; AutoBuy OFF. Preserve pinned strategy manifest and previous approved overlay; use separately pinned exact runtime delta for this user-authorized TEST.

### CI correction
PR gate run 49296087434 misclassified a newly added app/src/test Fixed trailing replay regression as a runtime engine change. Restrict the broad engine namespace check to app/src/main; exact frozen paths, original source manifest, pinned revision and all existing checks remain. No runtime delta in this correction. The first build run 49296076114 passed its source lock and governance pre-build checks; Android build status is separate.
