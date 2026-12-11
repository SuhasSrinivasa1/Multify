# Change impact — 2026-12-11 / permanent governance framework

## Learning sources read
- Current learning corpus, P0-P3 acceptance, Daily Top Five v1, strategy lock, benchmark JSON/CSV, exact Fixed factor source, API budget and throttle, Room schema and migration registration, research backup, source registry code, Daily Top Five and UI routes.
- Prior v9.0.70/.71 delivered local APK bytes, SHA-256 and packaged signature/badging reports; v9.0.71 delivery CI and previous source-lock Android/learning CI verified.

## Prior attempts checked
- No strategy attempt repeated. This adds governance on top of existing learning and source-lock workflow.
- Preserves known source discrepancies rather than silently reconciling them.

## Hypothesis and intended scope
- A versioned constitution, issue register, build identity, regression fixtures, source dictionary, architecture, API and data policy, stock evidence, version ledger, migration/UI/recovery and research contracts make future reviews more consistent.
- Documentation and CI only. No runtime or build-configuration change, no new APK requested.

## Benchmark comparison
- No new market observations. Existing Dec11 benchmark and in-sample variants preserved exactly. Formal champions unassigned. Proposed quality weights total 100; actual score unknown. Existing source verification is not live acceptance.

## Evidence and sample size
- 40 exact factor expressions, 18 open issue records, 3 local APK hash entries (two with packaged signer/badging reports), 5 synthetic replay scenarios, 57 existing variant/horizon rows.
- Synthetic scenarios are not market data. One-day research evidence remains limited. Not a line-by-line new audit of every model/indicator; source lock and exact source references remain authoritative.

## Frozen contracts and safety impact
- All 340 locked files unchanged; no trading code, thresholds, UI runtime, API, permissions, credentials, order or device setting changed.
- No raw private archive uploaded. APK register is metadata; no binary escrow. Portable learning export and admin required checks remain open.

## Tests and validation
- Existing source-lock, learning and replay CI plus governance verifier on PR and pre-build. New verifier checks structural references, exact factor expressions, benchmark denominators and event net aggregates, scorecard structure and five deterministic replay cases.
- No real orders, device or broker validation in this change.

## Decision
- Documentation/process change; preserve live acceptance restrictions. No market strategy promotion. Rollback: revert governance-only commits; original source/learning snapshots remain.

## Validation correction
The first governance CI found a short CSV row (new_completed_bar, 15m). The original local P3 replay variant-comparison.csv has ever_target=0 and four blank return/MFE/MAE fields, because no event matured. Restored that missing zero exactly; no changed outcome, denominator or return. The original broken row remains available in Git history. Do not fill blank metrics with zero.
