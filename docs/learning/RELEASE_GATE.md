# Mandatory release gate

A successful compile is not a successful trading release. Every new version must pass the applicable layers below and publish a dated learning-impact note.

## Gate 0 — Read and record
- Read this learning corpus, current release notes, P0–P3 acceptance doc and the exact policies being changed.
- Add docs/learning/changes/YYYY-MM-DD-short-name.md.
- State prior attempts checked, experiment IDs, baseline, sample, horizon, costs, outcome, censoring, API impact and safety impact.
- If no benchmark comparison is applicable, explain why. “N/A” without a reason fails review.

## Gate 1 — Frozen strategy and execution contracts
- Fixed canonical source lock must remain intact.
- Fixed remains 15-minute completed-candle / 40-factor / original PRIMARY confirmation and target unless explicit user approval.
- Forecast remains frozen.
- Working Range entry/confirmation/target/exit thresholds remain unchanged unless separately approved.
- Common CNC LONG hard stop −2%; Fixed trailing +0.55 arm, +0.50 protected gain, +0.10 ratchet.
- Beta must remain read-only; Alpha alone executes and protects.
- No research model may grant order eligibility.
- No fresh BUY while any app-owned holding lacks verified broker-side protection.
- Missing/null order ID is reconciled before retry; failed GTT/child SELL and insufficient shares must be handled without blind resubmission or silent exposure.

## Gate 2 — Research and benchmark
For every strategy, timeframe, entry, exit or ranking change:
- Same candidate population, point-in-time features and maturity horizon.
- Deduplicated exports and event IDs.
- Repeated symbols clustered by day; rejected and unpublished candidates retained.
- Target-first, stop-first and unresolved reported separately.
- MFE/MAE, time-to-target, +0.50%, +0.55%, full target, cost, slippage and downside stress.
- Independent sessions, walk-forward split and held-out test.
- Minimum project promotion goal: 20 independent sessions and 100–200 matured candidate events; this is a minimum goal, not a guarantee of statistical power.
- Research champion must beat the current baseline after realistic costs and without worsening downside, drawdown, censoring, liquidity, API or latency.
- One-day in-sample results remain shadow-only.

## Gate 3 — API and runtime
- Actual wire requests by account/category/endpoint; 1s, rolling 60s and calendar-minute counts.
- Distinguish local governor waits, HTTP status, cache hit/miss, in-flight dedup and missing data.
- Record Retry-After, cooldown, recovery, parallel traffic and preceding request spacing for every 429.
- Recheck official Groww documentation; local app caps are not broker-published limits.
- Protect order/GTT and current Fixed work before research/prefetch.
- Fresh Alpha execution quotes bypass research cache.
- Beta remains read-only; no capacity claim without actual Beta measurements.
- Report scan attempts, completed scans, durations and start intervals separately; nominal 90s is not completion guarantee.

## Gate 4 — Data integrity and restoration
- Export ZIP opens and passes checksum.
- Every included database has expected schema and nonzero/expected row counts.
- Verify row counts, JSONL line counts, file sizes, checksums and queue barrier.
- Restore into a clean test install; compare restored counts and ensure current settings/orders are not overwritten.
- Never uninstall the only app instance holding local research or broker reconciliation state until restore is verified.

## Gate 5 — Android and build
- Full Android unit tests and relevant backend/replay tests.
- Frozen source parity and safety tests.
- Build from the exact commit SHA used for tests.
- Verify package ID, versionCode, versionName, APK signature, signer fingerprint and SHA-256.
- For in-place production upgrade, confirm stable signing certificate matches installed app. A debug TEST APK with a different application ID/certificate is a separate install and must not be mistaken for a safe upgrade.
- Test target-device background service, notification listener, battery optimization, watchdog, screen rotation, database and export behavior.
- CI success does not establish live broker or trading success.

## Gate 6 — Live acceptance and promotion
- AutoBuy remains OFF until all P0 broker-protection tests are passed.
- Run controlled, explicitly approved broker acceptance only; no real orders in CI.
- Test BUY acknowledgement missing/null, partial fill, actual average fill, GTT create/read, GTT failure, triggered child SELL, insufficient shares, restart and overnight recovery.
- Verify broker state directly, not only app logs.
- Any strategy promotion requires explicit user approval after held-out evidence.
- Record final decision, unresolved issues and rollback build/commit.


## Gate 7 — AI engineering and model governance
- Every local LLM receives the same versioned benchmark cases, prompts and deterministic evaluator.
- Report citation validity, no-lookahead, abstention, sample integrity, trade-authority violations and latency by model.
- No automatic model promotion; fine-tuned candidates require identical held-out benchmark and owner approval.
- Training rows must be verified, matured and point-in-time; require at least 100 records and 20 independent sessions.
- Autonomous engineering is restricted to its allowlist, runs fixed tests and creates DRAFT PRs only. No automatic merge or deployment.
- News, institutional and fundamental evidence never grants order eligibility. Android-to-desktop event export must be verified before calling cross-strategy coverage live.
