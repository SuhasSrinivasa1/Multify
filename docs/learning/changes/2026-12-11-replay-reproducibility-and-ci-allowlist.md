# Change impact — 2026-12-11 / replay reproducibility and learning-gate integration

## Learning sources read
- Master learnings, benchmark baseline, no-repeat register, data provenance and source inventory.
- The exact P3 replay package and its original standard-library replay.py, test_replay.py and README.
- v9.0.71 Android verification workflow and new learning-gate workflow.

## Prior attempts checked
- Reuses the existing 19-variant, three-horizon P3 experiment set; does not re-run or change a strategy.
- This change preserves the same source script and deterministic tests rather than inventing another replay implementation.

## Hypothesis and intended scope
- Problem: replay results were committed as CSV summaries, but the deterministic script/test harness was only in a local ZIP.
- Hypothesis: versioning the replay code and making the v9.0.71 allowlist accept learning-only files preserves reproducibility without weakening the production source boundary.
- Scope: replay tooling, source inventory and CI allowlist for learning artifacts only.
- Out of scope: strategy, broker, API pacing, AutoBuy, app runtime and APK changes.

## Benchmark comparison
- Baseline: v9.0.69 Dec 11 benchmark and 19-variant × 3-horizon replay already committed.
- This change does not change benchmark numbers, candidate population, horizons or costs.
- No new trading-performance claim.

## Evidence and sample size
- Original replay source and tests copied from the archived replay ZIP.
- Original one-day replay: 3,811 factor snapshots, 174 market sweeps, 144 baseline passes, 11 confirmed Working Range events.
- Four deterministic replay unit tests are included in the source script package; no new market sample is created.

## Frozen contracts and safety impact
- Fixed, Forecast, Working Range production policies, stop/trailing thresholds, Alpha/Beta permissions and broker execution paths unchanged.
- No broker calls, orders, GTT changes or APK changes.
- v9.0.71 build workflow allowlist now accepts docs/learning, the learning gate, PR template and the isolated replay-tool directory only. Existing frozen strategy and TradingRepository checks remain.

## Tests and validation
- Existing P3 replay unit tests retained unchanged.
- Permanent learning-gate CI must pass.
- v9.0.71 Android regression workflow must pass after the allowlist correction; the preceding failure was the old exact-path allowlist rejecting the newly merged learning docs, before Android tests started.
- No device or broker validation claimed.

## Decision
- ACCEPTED FOR REVIEW as a tooling/CI correction only.
- Remaining risks: source replay still requires the two private original diagnostic ZIPs, which are intentionally not published.
- Rollback: revert this docs/tooling commit; no app behavior depends on it.
