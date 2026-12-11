# Change impact — 2026-12-11 / run replay tests in the permanent learning gate

## Learning sources read
- Permanent learning corpus and release gate.
- Original P3 replay script, runbook and deterministic unit tests.
- Current v9.0.71 CI workflow.

## Prior attempts checked
- The replay tests were previously run locally and passed; they were not yet part of the required GitHub workflow.
- This change does not alter or repeat any trading strategy experiment.

## Hypothesis and intended scope
- Problem: a future edit could break the historical replay while the learning index itself still passes.
- Hypothesis: run the deterministic replay unit tests on every push/PR that invokes the permanent learning gate.
- Scope: CI workflow only.
- Out of scope: production code, trading strategy, API, broker and APK behavior.

## Benchmark comparison
- No benchmark data or metric is changed. The same Dec 11 baseline and 19-variant dataset are used.
- Four deterministic replay tests validate stop-first ordering, censoring, session-close maturity and factor-gate behavior.

## Evidence and sample size
- Four deterministic synthetic tests; no new market observations or trading sessions.
- Original market replay remains one-day in-sample and shadow-only.

## Frozen contracts and safety impact
- Fixed, Forecast, Working Range production thresholds, stop/trailing, Alpha/Beta and broker execution paths unchanged.
- No network calls, orders, GTT changes or APK changes.

## Tests and validation
- CI will run the permanent learning-corpus validator and then python -m unittest -v in the replay-tool directory.
- No device or broker validation applicable.

## Decision
- ACCEPTED FOR REVIEW as a CI-only improvement.
- Remaining risks: deterministic unit tests do not validate a new market session or live broker.
- Rollback: revert this workflow-only commit.
