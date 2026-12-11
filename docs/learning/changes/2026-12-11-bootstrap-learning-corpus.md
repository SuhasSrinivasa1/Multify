# Change impact — 2026-12-11 / bootstrap permanent learning corpus

## Learning sources read
- All 28 uploaded project text notes, preserved verbatim in source-notes/.
- All 26 existing docs/ files on the v9.0.71 branch, including V9 Master validation, 100-question gate, API recovery, Beta capacity, v8.3.24–v8.3.28 research and v9.0.69 outcomes.
- Root build/signing/release-note inventory (68 release notes), source lock files and current Fixed, Forecast, Working Range, GTT, stop/trailing, Beta, Daily Top 5 and research backup contracts.
- Dec 11 daily diagnostics and later full research backup, deduplicated by filename/content hash.
- P3 replay package and all 19 Working Range variants × 3 horizons.

## Prior attempts checked
- All current experiment rows are in EXPERIMENT_REGISTER.csv and the full comparison CSV.
- This PR does not repeat a trading-strategy threshold change. It consolidates prior findings and adds a mandatory learning gate.
- Rejected/inconclusive experiments are preserved rather than deleted or re-labelled as winners.

## Hypothesis and intended scope
- Problem: prior analysis and benchmark facts are spread across many version-specific notes and assistant-generated reports. Future builds can repeat experiments or use stale conclusions.
- Hypothesis: one versioned learning corpus, event/horizon benchmark and per-PR learning-impact gate will make every future build review the prior evidence.
- Scope: documentation, sanitized benchmark data, archived source notes, PR template and CI documentation gate only.
- Out of scope: production strategy, execution, broker, API pacing, APK and app UI changes.

## Benchmark comparison
- Benchmark snapshot: v9.0.69 / 2026-12-11; see BENCHMARKS.md and benchmarks/v9.0.69-2026-12-11.json.
- This PR makes no trading-performance claim and does not claim to beat the benchmark.
- It creates a mandatory comparison process for future code and strategy changes.

## Evidence and sample size
- Repository snapshot: 822 tracked blobs, 299 production Kotlin files, 207 Kotlin test files, 135 workflows, 68 release notes, 26 docs and 25 backend files.
- Source notes archived: 28.
- Dec 11: 44 Fixed recommendation events; one trading day; 15 first-touch unresolved; 14 of 44 censored at 60m.
- Working Range variants: 19 configurations, 11 baseline confirmations; one-day in-sample only.
- No independent multi-day holdout is created by this PR.

## Frozen contracts and safety impact
- Fixed, Forecast, Working Range production policies, stop/trailing thresholds, Alpha/Beta permissions and all broker execution paths are unchanged.
- No orders, broker calls, GTT changes, APK changes or source policy changes.
- Raw account-level ZIP/audit files remain outside the public repo; only sanitized aggregates and archive hashes are committed.

## Tests and validation
- Source inventory and current policy files inspected.
- Benchmark JSON/CSV schema and learning-gate script will be checked in CI.
- This docs/process PR does not claim live-device or broker validation.

## Decision
- ACCEPTED FOR REVIEW as a documentation/process change only.
- Remaining risks: CI gate becomes mandatory for future PRs only after this PR is merged into the active v9.0.71 branch; default main remains an older lineage.
- Rollback: revert this docs/process commit; no app behavior depends on it.
