# Frozen strategy and application logic — v9.0.71

Baseline: [exact source commit](https://github.com/SuhasSrinivasa1/Multify/tree/0ac46360b4522b120c1808f4873c8d2377992e0e), retained on branch strategy-baseline-v9.0.71-20261211. This is a source snapshot, not a new strategy or release. The existing v7.4.1 Fixed canonical lock remains authoritative for its protected region; this wider lock supplements it.

## Exact source inventory and verification

The adjacent source-manifest.json records 340 tracked files with Git blob IDs and modes, directly from the pinned Git tree. It covers the entire Android main source/resources/assets/manifest, backend application, research/replay tools, selected build/dependency files and older Fixed locks. The snapshot commit also contains every existing test, workflow, learning document and release note. Tests may be extended without changing locked runtime code. Device preferences, account credentials, private data, actual broker status and generated external datasets are not part of this source snapshot.

Run from repository root: python docs/learning/strategy-lock/verify.py

The validator reconstructs the manifest from the immutable baseline commit, then compares all in-scope tracked files at HEAD, including additions, deletions and mode/byte changes. It also detects tracked working-tree edits and nonignored new files in scope. It fails closed on drift. Run it before generating build assets. The learning workflow runs on all branches containing it, and the current v9.0.71 build workflow calls it before building. A future build workflow must call it before compilation. Do not regenerate the baseline to make a failure pass. A deliberate revision requires explicit owner approval, a separate reviewed PR with before/after source and matched evidence, a new versioned lock, and retention of this snapshot. Administrative required-check/branch protection is separate from this CI check.

## Source map — exact implementation, not pseudocode

All paths below are relative to app/src/main/java/com/multify/traderpro unless otherwise stated. Browse the exact pinned commit for complete formulas, conditions, defaults and tests. The manifest covers all dependencies and shared code, not only the named classes.

| Logic family | Principal source |
|---|---|
| Fixed 40-factor scoring, indicator semantics, discovery, tiering, ranking and confirmation | engine/FixedLocalStrategyEngine.kt, FixedFinalContract.kt, FixedMarketDiscoveryPolicy.kt, FixedForecastQualityPolicy.kt, FixedForecastPublicationPolicy.kt, FixedRepeatQualificationPolicy.kt; data/repository/TradingRepository.kt locked region |
| Fixed execution eligibility, sizing, quote timing, repeat/anti-chase and publication | engine/Fixed*Policy.kt, AutoBuyEntrySafetyPolicy.kt, ExecutionEntryPriceGuardPolicy.kt, CashAwareCncSizing.kt, BudgetOnlyCncSizing.kt; data/repository/TradingRepository.kt and FixedAutoBuyOrderStore.kt |
| Working Range qualification, distinct-scan confirmation, entry and exit | engine/WorkingRangeCandidatePolicy.kt, WorkingRangeEntryMomentumPolicy.kt, WorkingRangeAutoBuyPolicy.kt, WorkingRangeExitPolicy.kt; data/logging/WorkingRangeRecommendationStore.kt |
| P3 and other shadow research | engine/WorkingRangeP3ShadowPolicy.kt, WorkingRangeP3OutcomePolicy.kt, Fixed*Shadow* and V9*; data/logging/FixedFactorTelemetry.kt, FixedMarketPathTelemetry.kt; tools/working-range-replay-2026-12-11 |
| Forecast and notification learning | engine/Forecast* policies, LocalStrategyEngine.kt; data/repository/Forecast* journals, TradingRepository.kt |
| Univest and Multify source processing | engine/UnivestAutoBuyPolicy.kt, ForecastUnivestLearningPolicy.kt, MultifyFactorFamilies.kt, MultifyReverseEngineering.kt; repository notification/entry paths |
| Common stops, trailing, GTT, SELL, cash and order reconciliation | engine/HardStopLossPolicy.kt, SteppedTrailingPolicy.kt, GttProtectionReadinessPolicy.kt, GttExitReconciliationPolicy.kt, BrokerOrderAcknowledgementPolicy.kt, BrokerEntryCapitalPolicy.kt, BrokerExecutionSafetyPolicy.kt; TradingRepository.kt |
| Explicit manual MIS routes | engine/ManualShortIntradayPolicy.kt, MisIntradayLongPolicy.kt; TradingRepository.kt |
| Daily Top Five | engine/DailyTopFivePolicy.kt, data/repository/DailyTopFiveRepository.kt, worker/DailyTopFiveWorker.kt; docs/DAILY-TOP-FIVE-V1.md |
| Equity watch, near lows, swing, portfolio, institutions, news | engine/HistoricalLowDiscoveryPolicy.kt, AdaptiveLowPatternPolicy.kt, LargeCapEquityResearchPolicy.kt, SwingPullbackResearchPolicy.kt, PortfolioLadderPolicy.kt, PortfolioShadowPolicy.kt, InstitutionalIntelligencePolicy.kt, LiveNewsSentimentPolicy.kt; all repositories/stores |
| Alpha/Beta, limits, pacing, cache, recovery, data integrity | data/network/*; engine/GrowwApiBudgetPolicy.kt, DualMinuteAdmissionPolicy.kt, GrowwRecoveryPolicy.kt, FixedHistoricalWindowStore.kt, SingleApiCapacityPolicy.kt |
| App lifecycle, persistence, export, UI control routes | service/*, worker/*, data/*, ui/*, MultifyApp.kt, AndroidManifest.xml |
| Backend risk, broker, models, replay and service | backend/app/* and locked dependency/deployment config |

## Explicit current rules checked in source

- Fixed canonical contract FIXED-V741-20261021-190239-FINAL, canonical commit ca0eecaf63d2cc3500e11fd73f8de9bf2d87e39f, 107 canonical learning calls, target 1.1161043030113955%, publication price strictly above INR 100; original 15-minute production semantics and 40-factor strategy remain frozen. Current session overlay 09:15–15:30 IST. Exact scoring and confirmation are the source, not a rewritten approximation.
- Common CNC LONG hard stop −2% from entry; stepped trail arms +0.55%, protects +0.50%, **second trigger +0.75% raises stop to +0.60%**, thereafter trigger and stop increment +0.10 percentage point. Existing tighter protection is retained. The earlier illustrative +0.65% second trigger is not the current implementation. Stop triggers are not guaranteed fills.
- Working Range: RSI ≥75, RVOL ≥1, green-volume share ≥0.80, volume acceleration −0.50..30, target requirement ≤1.60 ATR, ≥38 minutes to close, candidate age ≤36m, first-qualified drift ≤1.60%, two distinct scan generations within 5m, EMA9>EMA20>EMA50 and positive EMA/MACD slopes. See assess() for exact price/missing-data and comparison semantics. Execution requires fresh post-activation confirmation, IN_RANGE and NOT_ATTEMPTED, max age 120s, max confirmation drawdown 0.75%, max first-qualified run-up 0.75%. WR separate −1% protection and full target; no common profitable ratchet. P3 does not modify these thresholds.
- Identified active broker SELL smart order required for verified protection; triggered/completed GTT requires child-fill reconciliation. Alpha executes; Beta read-only; preserve fresh Alpha quote, reconciliation, capital checks and protection priority. Actual failure-path acceptance remains open.
- Daily Top Five immutable research-only morning selection 09:00–09:15 IST, prior point-in-time inputs, up to 5 unique names, 3 long reserved slots, at most 2 bearish; no orders. Learning uses prior matured data only, not code self-modification. No validated performance claim.
- Forecast remains frozen under the project instruction. A freeze on its source is distinct from disabling its runtime order paths.

## Conflicts with older notes — do not silently change or activate

Actual v9.0.71 source is the exact archived reference. Three discrepancies need separate owner review; this preservation PR does not resolve them:

1. Univest: old notes call it research-only, but TradingRepository.kt lines 6325–6403 and 6470–6525 invoke autoBuyUnivestViaFixedToggle for fresh official ENTRY events. UnivestAutoBuyPolicy requires Fixed AutoBuy enabled, entry after activation, age ≤120s; re-entry and exits do not authorize orders. The code includes an Alpha execution route; do not infer current device toggle or broker acceptance. Preserve source as-is; do not enable new AutoBuy while reviewing.
2. Manual short: old notes describe removal of shorting; ManualShortIntradayPolicy and TradingRepository.kt executeManualShort (around line 9281) contain an explicitly manual MIS short execution path. It is not Daily Top Five or automated shorting. Source permits new entry before 14:30 and square-off from 14:55, hard stop 1%, mirrored trail; no claim of live enablement or validation. Do not remove or enable it as part of this lock.
3. Forecast: TradingRepository.kt forecastLiveUnlocked() returns true (line 3701), and execution code checks forecastAutoBuyEnabled/safety gates. Frozen does not mean disabled. Previous notes stating Forecast AutoBuy disabled are not proof of runtime settings. Keep the existing safety posture; explicit user review required before changing these routes.

This is not a broker execution audit or certification. Existing P0–P3 acceptance and benchmark rules remain in force; source identity cannot prove real fills, runtime data quality or returns.

## 2026-12-14 explicit TEST revision
The original source manifest and v9.0.78 overlay remain pinned. For the owner-authorized v9.0.79 research TEST, verify.py additionally checks exact runtime source at a9ec5472e95d408721192d346d40c1cb89b173f1, against the five explicitly changed files (version identity, readiness-only calendar/worker, bounded event-specific shadow capture and independent chronology export in repository/service). No change to canonical Fixed locked region, 40 factors, entry/exit thresholds, or Beta read-only. Prior immutable baseline remains unchanged. New revision does not authorize live production promotion; build/device/broker and matched evidence gates remain mandatory.

## 2026-12-14 Candle Research TEST revision
Owner-authorized research-only feature pinned at c67ab804cfb673621ce65b93bfa114b890f86790; exact v9.0.79 parent, previous overlays and original source manifest retained. New CandleResearchPolicy/Store/UI, reuse-only repository/service hooks, view model/navigation and TEST package identity. Canonical Fixed locked repository region checked byte-identical to v9.0.79. No production strategy or order authority change. All device and trading promotion gates remain open.

## v9.0.81 correction TEST
Exact revision a02ae90ea38e2f4d0b899696b72b9376a00c0c34; prior v9.0.80 and v9.0.79 snapshots retained. Candle early bars and scorecards, news-only diagnostics and readiness cadence. No Fixed, Forecast scoring, execution or risk policy changes. No production approval.

## v9.0.82 Swing Entry Alert TEST
User-authorized, isolated research feature: exact EOD-derived EMA20 zone and fresh completed Fixed-sweep LTP touch notification, persistent one-per-setup journal and diagnostics. Fixed scoring, publication, order and protection code unchanged. The source-lock overlay pins exact approved files; older version branches remain historical checkpoints.

## v9.0.83 evidence reliability TEST
Exact runtime revision 5216980bc016612969785e590ff9f9e0cdf78f45, v9.0.82 parent. All earlier locks retained; canonical Fixed source region byte-identical. Diagnostic publication-time, candle net accounting and recovery warnings; existing swing alert preserved. No new strategy or order authority.


## v10.1.0 autonomous research TEST overlay

Owner-authorized release identity delta: commit 63e890a93806f47dcfa815fc15b491cb67f6135a changes only app/build.gradle.kts relative to the v10.0.9 consolidated overlay. The delta changes versionCode/versionName and the side-by-side TEST application ID suffix. The Fixed canonical source region, 40-factor strategy, 15-minute production inputs, confirmation, Forecast, broker execution, stops, targets, SELL and GTT code remain unchanged.

All prior baseline and version overlays remain mandatory. The verifier adds an exact v10.1.0 overlay and checks the working tree against that commit. The original source-manifest.json is preserved; this is an explicit, documented overlay, not a regenerated baseline manifest.
