# Change impact — 2026-12-11 / historical engineering learning consolidation

## Learning sources read
- v9.0.39–v9.0.63 reliability, API, backup, news, portfolio and UI scope docs.
- v8.3.24–v8.3.28 adaptive timeframe, parity, 5m shadow, single-worker and hard-stop docs.
- v9.0.67 evidence continuity and v9.0.69 section outcomes.
- Archived Nov 26 zero-KB export / Fixed / Working Range / Android performance analysis.
- Archived v7.9.42 Univest learning-only, v6.9 tier and shorting-architecture notes, API 429 and parallel BUY/GTT notes.

## Prior attempts checked
- Cross-version fixes are summarized as historical evidence, not reimplemented.
- Known Beta serialization regression, redundant polling, local-vs-broker pacing, stale PRIMARY attribution, zero-hit cache, zero-row backup and local DB migration gaps are recorded to prevent repeating old assumptions.
- No strategy thresholds or production code are changed.

## Hypothesis and intended scope
- Problem: older release findings are archived but not summarized into the permanent learning index.
- Hypothesis: a versioned historical engineering register makes prior performance regressions and safety decisions discoverable before future builds.
- Scope: documentation only.
- Out of scope: app, API, broker, strategy, APK and retention behavior changes.

## Benchmark comparison
- Uses the Dec 11 benchmark baseline already committed.
- Historical Nov 26 and v9.0.39–v9.0.62 measurements are clearly labelled version-specific and not merged into the Dec 11 benchmark.
- No performance improvement claimed.

## Evidence and sample size
- Evidence comes from archived version-specific diagnostics and release scope notes; sample sizes vary by source and are stated in the document.
- Dec 11 remains one trading day; no independent sessions are added.
- Proposals such as 30m versus45m repeat separation and archive cadence remain proposals, not validated changes.

## Frozen contracts and safety impact
- Fixed, Forecast, Working Range thresholds, stop/trailing policies, Alpha/Beta permissions and all broker execution paths unchanged.
- No broker calls, orders, GTT changes or APK changes.
- This PR changes only docs and the no-repeat register.

## Tests and validation
- Learning-gate CI verifies the dated change note and required corpus.
- No app, device or broker test is applicable to this documentation-only change.

## Decision
- ACCEPTED FOR REVIEW as a documentation-only change.
- Remaining risks: older findings may no longer match current source; always re-audit the current code before acting.
- Rollback: revert the documentation commit.
