# v10.1.0 — Phayra evidence graph, LLM benchmark and constrained engineering TEST

## Parent and scope
Parent: v10.0.9 consolidated, fb9a2e1df16212ecb72f1e9f276f71f76554cf0a. This is a side-by-side TEST package, not a production upgrade. It adds the Phayra desktop research package to the same repository and preserves Android trading logic.

## Implemented
- Point-in-time content-addressed evidence graph for Fixed, Working Range, Candle, news, institutional, equity/fundamental, swing, Forecast and other imported event families.
- Exact NSE symbol-master issuer matching; ambiguous and missing matches stay UNKNOWN.
- Separate published, received, available and decision timestamps; after-receipt and post-decision evidence cannot become pre-decision evidence.
- NSE announcements, NSE financial-results and BSE announcement feed polling, with bounded downloads and source/status records.
- Deterministic local Ollama LLM benchmark for schema, citation, no-lookahead, sample and trade-authority checks.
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
