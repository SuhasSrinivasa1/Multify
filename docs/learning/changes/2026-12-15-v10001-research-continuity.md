# Phayra v10.0.1 — Research continuity TEST (15 December 2026)

## 1. Scope and provenance
Owner requested cumulative functional improvements in addition to v10.0.0 clarity. Base fbdd99fa7ced8d18f1d41675ff97664b287db7e5 (CI run 49581599690 passed and artifact 16901021198 available). Reviewed overlay 1525c1a2deec1f583c7d64b1610ac4028ea4643a. Separate test package, not production-approved.

## 2. Historical evidence and no-repeat checks
Retain v10.0.0 change note and all earlier evidence. Dec11 Working Range baseline 60m: 11 mature, 6 target first, 3 stop first, 2 unresolved; mean net +0.099%, adverse sampled-stop stress -0.065%. Do not promote a threshold based on the same sample; Dec14 generalization failed. Dec15 v9.0.81/.83 partial cohorts: 32 completed scans, medians 260.6/147.8 seconds, 6300 Alpha requests and 9 HTTP429, zero Beta. 74 candle setups, none resolved; 516/697 unresolved news rows in afternoon. No matched live v10 evidence. Keep v9.0.84–86 reliability and history improvements intact. No repeat of full history downloads, retrospective alerts, fake first-touch returns, or hidden API budgets.

## 3. Functional changes
- Independent Working Range challenger: own full-sweep open-move ranking, top 8 overall plus top 8 with cached candles, bounded and deduplicated. Reads completed local 5m candles aggregated to 15m; requires 50 bars and latest completed current-session bar; separate audit of missing/rejected/qualified observations. No extra Groww calls. Shares the existing Candle worker's admission/cadence and history cache; not a fully independently scheduled live scanner. No executable confirmation or trade authority, no changes to existing WR thresholds/exits. Sampled cache coverage and differences in feature warmup are explicit. Confirmation/outcome pairing and matched independent full-universe trial remain open.
- News: separate versioned 5/15/30/60m samples from actual Alpha/Beta client request-start and receipt after issuer/sentiment became known, exclude BSE-only unresolved symbols from NSE outcomes. Do not overwrite existing legacy sweep outcomes or change Forecast classification or alerts. No market/sector adjusted benchmark or new validated prediction rule yet.
- FII/DII: record first observed combined five-session top-20 rank bands 1–3, 4–5, 6–10 and 11–20 per category/side/day when all five sessions have reports, separately from original top-ten cohort. No claim of full institutional flow or exhaustive source coverage; preserve prior ranks; no automatic promotion.
- Swing: first observed zone price from persistent journal, exact 3/5/10/20 future saved-session close, missing symbol day remains WAIT; separate from hypothetical preferred-price touch and actual broker fill. Display separate result modes, no trade authority. Corporate actions not adjusted, no intraday stop-order inference.
- Backup: include historical Daily Top Five day and outcome files as checksummed, size-bounded archive in the existing research backup. Validate schema, name, date, checksum and entry count before mutation; restore absent historical files only, local day wins, do not pair outcomes with conflicting day. No active capture, settings, credentials or trade state imported. Existing portable SQLite, candle journal and other research restoration remain. Candle history cache portability, all-store migration and real-device restore remain open.

## 4. Frozen safety
Fixed final canonical region and Settings must be byte-identical to earlier release; all prior exact locks remain. No orders, GTT, stop, target, scanner thresholds, account routing or automated permissions changed. Existing Alpha executes, Beta read-only. Prior manual +0.60% gross target preserved. New data is research-only and may not enable trading.

## 5. Acceptance and test plan
CI exact source lock, prior governance, Android JVM suite, new deterministic missing/future candle and rank checks, checksum/traversal/count restore validation, exact forward EOD horizon checks. Build APK, verify signature/package/checksum. Android emulator smoke includes empty Fixed/Range, Equity Swing click, isolated journal round trip. Physical target phone every screen/click, dark/light, large font, rotation, screen reader and actual migrated research rows still required. No connected Groww credentials in CI; no actual trades to manufacture test results. Use previous log schema for matched per-window scan/429/slippage/SELL/GTT and actual broker evidence. Keep independent days, censored records, and costs; unknown metrics stay null.

## 6. Benchmark and results
Existing v10.0.0 CI passed; this release has not yet established live accuracy, API reductions, scan interval, broker success or physical-device measurements. Prior benchmarks remain immutable. Compare same candidates, days, horizon, holdings, market regime, cost and data completeness; 20 independent days and at least 100–200 matured events before research promotion review. No scorecard uplift based on source or test count.

## 7. Risk and rollback
Back up and verify historical rows. Separate test identity; stop old trading engine before authenticating new, reconcile positions/orders/stops, AutoBuy OFF. Never run two authenticated engines. Roll back to v9.0.87 or verified v10.0.0 if needed. Historical-only import does not recreate active broker orders or protection; never uninstall old app prior to verified restore.

## 8. Release status
Functional research and backup overlay committed. Build, emulator and physical/live acceptance are separate. Complete live strategy independence and improved recommendation accuracy cannot be declared before prospective evidence. This is a cumulative TEST, not a final production approval.
