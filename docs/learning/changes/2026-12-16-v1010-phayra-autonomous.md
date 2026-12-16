# v10.1.0 — Phayra evidence graph, LLM benchmark and constrained engineering TEST

## Parent and scope
Parent: v10.0.9 consolidated, fb9a2e1df16212ecb72f1e9f276f71f76554cf0a. This is a side-by-side TEST package, not a production upgrade. It adds the Phayra desktop research package to the same repository and preserves Android trading logic.

## Implemented
- Point-in-time content-addressed evidence graph for Fixed, Working Range, Candle, news, institutional, equity/fundamental, swing, Forecast, Univest, outcome, execution and protection event families.
- Android diagnostic ZIP ingestion for Working Range recommendations, Candle research, Equity/fundamental reports, latest-per-symbol EOD/PE/large-watch/adaptive-low SQLite records, named institutional bulk/block/promoter disclosures, Forecast, Univest, outcome chronology, Fixed progression, 5m shadows, daily shadow review and decision-evidence events. Sensitive order/GTT/account identifiers are stripped.
- Exact NSE symbol-master issuer matching; ambiguous and missing matches stay UNKNOWN.
- Separate published, received, available and decision timestamps; after-receipt and post-decision evidence cannot become pre-decision evidence.
- NSE announcements, NSE financial-results and BSE announcement feed polling, with bounded downloads and source/status records.
- Deterministic local Ollama LLM benchmark for schema, citation, no-lookahead, sample and trade-authority checks.
- Historical benchmark and no-repeat corpus injected into research-role prompts with document path and SHA-256 provenance.
- Constrained autonomous code generation and draft PR creation for issues explicitly labelled phayra-agent. The allowlist excludes all Android trading/runtime and broker execution code.
- Optional gated LoRA candidate training from VERIFIED matured examples, with sample/day thresholds and no automatic promotion.
- New desktop UI pages for evidence, LLM benchmarks and autonomous engineering.
- New Android TEST package version 10.1.0, separate application ID suffix, with original AutoBuy control and existing daily TOTP flow preserved.

## Existing Android data coverage
Android source already contains NSE/BSE news ingestion, official NSE EOD/PE and AMFI market-cap context, named-client bulk/block institutional research, AutoBuy execution controls, order reconciliation and GTT protection checks. The named FII/DII classification is a conservative subset and not a complete investor-category feed. EOD P/E/market cap are not a complete live fundamental statement feed.

## Safety boundaries
No Fixed, Forecast, execution, stop, target, GTT, order or Settings source was changed. The sole in-scope source-lock delta is app/build.gradle.kts (versionCode/versionName and side-by-side TEST application ID); docs/learning/strategy-lock/verify.py records this as a new exact v10.1.0 overlay while preserving the original baseline and all previous overlays. No broker API call is made by CI. The desktop agent cannot modify those source files. AutoBuy is not enabled by this branch. Alpha-only execution and optional read-only Beta rules remain as in the parent.

## Tests
Desktop deterministic tests added for evidence identity, exact issuer matching, point-in-time edges, benchmark abstention, invalid/future citations, engineering path allowlist and fine-tuning dataset gates. Android existing regression and emulator tests run in CI. Build and tests are necessary, not proof of broker acceptance.

## Outstanding / not claimed complete
- P0 G-001 to G-005 broker acceptance remains open: fresh executable quote/capital reservation, missing/null order ID, partial fills, verified GTT, child SELL, insufficient shares, RMS margin, unprotected holdings and overnight recovery.
- No Groww real-money order is placed or tested by CI.
- No full FII/DII net-flow feed or complete company financial-statement feed is claimed.
- LoRA training runs only if sufficient verified training data and local GPU/dependencies exist.
- Autonomous PR creation waits for local Ollama, gh auth and a labelled issue; PRs are draft and never auto-merged.
- No strategy profitability improvement is claimed.


## Learning sources read
- docs/learning/MASTER_LEARNINGS.md
- docs/learning/BENCHMARKS.md
- docs/learning/NO_REPEAT_REGISTER.md
- docs/learning/RELEASE_GATE.md
- docs/learning/governance/CONSTITUTION.md
- docs/learning/governance/TRADING_SAFETY.md
- docs/learning/governance/OPEN_ISSUES.csv
- docs/learning/strategy-lock/README.md and exact verifier

## Prior attempts checked
The prior Phayra desktop branch had research-role prompting and a read-only GitHub watcher but no code-generation/PR workflow, no deterministic multi-model benchmark and no issuer-linked point-in-time graph. Existing Android news, institutional and EOD research remains the source of mobile-side market intelligence. This release does not duplicate the broker market-data collectors. The earlier source-lock and CI failures were retained and corrected through explicit overlays and test discovery, not bypassed.

## Hypothesis and intended scope
A shared content-addressed event graph with exact issuer identity and publication/receipt/decision timestamps will reduce false joins and look-ahead. A fixed LLM benchmark will expose citation, abstention and sample-integrity failures. A constrained new-file-only agent can generate reviewed engineering proposals without permission to modify production trading code. Optional LoRA training can improve a candidate model only after sufficient verified historical examples exist.

## Benchmark comparison
No model has yet been run on the user's local Ollama installation, and no candidate model has been promoted. The new suite compares all installed models on the same five deterministic cases. This release establishes the evaluation protocol; it does not claim a measured accuracy improvement. Existing trading benchmarks and all Fixed performance baselines are unchanged.

## Evidence and sample size
No new market-session cohort or broker trade was collected for this release. The evidence graph and LLM benchmark tests use deterministic synthetic fixtures. Real issuer-linked outcomes, Android-to-desktop export coverage, and local model scores remain pending. No simulated or realized trading return is claimed.

## Frozen contracts and safety impact
The Fixed 40-factor contract, completed 15-minute inputs, PRIMARY confirmation, Forecast freeze, existing target/SELL/trailing logic, Alpha-only execution, optional read-only Beta and AutoBuy toggle remain unchanged. The source-lock overlay approves only app/build.gradle.kts identity metadata; the canonical Fixed source region remains byte-identical. The engineering agent may add new files only in its allowlist and cannot edit existing application, tests, governance, strategy-lock, credentials or broker files. No real-money order is sent by CI.

## Tests and validation
The release workflow runs desktop Python compilation and unit tests, original source-lock history plus the exact v10.1.0 metadata overlay, governance verification, Android unit tests, APK identity checks and emulator continuity smoke. CI is still pending after the latest source-lock and test-runner corrections. Broker-confirmed Groww acceptance is not part of CI and remains open.

## Decision
TEST branch only. Do not treat this build as production-approved or as proof of live broker protection. Keep AutoBuy OFF during acceptance. Do not run two authenticated trading engines simultaneously. Require successful CI, device installation checks, daily TOTP confirmation and separate broker-confirmed GTT/order acceptance before real-money use.
