# Benchmark register — what future versions must beat

Snapshot date: 2026-12-11. These are not all comparable cohorts. Machine-readable source: benchmarks/v9.0.69-2026-12-11.json.

## 1. Historical Fixed reference (v7.9.17)

The archived repository review reports 19 Fixed calls from the 2026-10-30 export: 10/19 reached +0.50% (52.6%) and 9/19 reached +1.00% (47.4%). Eleven of 19 also had an adverse movement of at least 2%; the summary does not establish whether target or adverse movement occurred first. These are maximum favourable price movements, not realized net profits. Preserve this as a historical comparison, not the current code source contract.

## 2. Current Fixed benchmark — v9.0.69, 2026-12-11

44 recommendation events; sampled first touch was 22 target-first, 7 stop-first and 15 unresolved. The 60-minute matured subset was 30/44: 23 reached +0.50%, 21 reached +0.55%, 17 reached +1.00% and 16 reached the 1.1161% full target. This is sampled LTP from scan-start reference, not fill-based P&L. Fourteen events are censored at 60m. No orders were sent in this export.

Use the complete horizon table and scan/API benchmarks in Master Learnings. Do not compare this one-day cohort directly with the older v7.9.17 session as if it were a controlled A/B test.

## 3. Working Range baseline and highest observed challenger

| Cohort (matched 60m) | n | Target-first | Stop-first | Unresolved | Mean simulated net |
|---|---:|---:|---:|---:|---:|
| Current baseline | 11 | 6 | 3 | 2 | +0.099% |
| Stabilization / normalized continuation | 6 | 5 | 0 | 1 | +0.614% |
| Volume acceleration ≤10 | 9 | 6 | 1 | 2 | +0.410% |
| Green volume share ≥70% | 12 | 7 | 2 | 3 | +0.254% |

The stabilization row is the highest in-sample result, but it has only six matured events from one session and was selected after multiple variant trials. It is a research champion, not a promotion benchmark or production recommendation.

The baseline's sampled adverse-stop stress mean was −0.065%, versus +0.099% under ideal threshold fills. All simulated net values assume 0.30 percentage-point round-trip costs and threshold fills (or final sampled price for unresolved matured horizons); actual Groww costs, spread, slippage and fills may differ.

## 4. Other historical realized-trade evidence

The v9.0.21–v9.0.23 2026-11-20 replay recorded 12 Fixed events and one broker-recorded closed trade: ASIANHOTNR, ₹326.50 BUY and ₹319.93 SELL, −₹584.73 gross and −₹719.57 after estimated costs. This one trade is evidence of an actual loss, not a sufficient win-rate benchmark.

## 5. Required comparison standard for every new version

A new strategy or timing challenger must:
1. Use the same candidate population and point-in-time inputs as the baseline.
2. Deduplicate repeated exports and repeated event IDs; cluster repeated symbols by trading day.
3. Use the same fixed horizons and explicit maturity/censoring rules.
4. Report target-first, stop-first, unresolved, +0.50%, +0.55%, full target, MFE, MAE and time-to-target separately.
5. Report net expectancy after realistic charges, spread, entry/exit slippage and adverse stop crossing. Separate simulated and broker-realized P&L.
6. Include false positives, rejected candidates, no-publication cases and censored observations.
7. Use walk-forward independent sessions and a held-out period; the current minimum project promotion goal is 20 independent sessions and at least 100–200 matured candidate events. These are minimum evidence goals, not a guarantee of statistical power.
8. Demonstrate no material downside, drawdown, data coverage, API, scan latency or protection regression.
9. Preserve Fixed/Forecast and execution invariants unless the user explicitly approves a separate strategy change.

“Beat the benchmark” means a matched, after-cost, out-of-sample improvement without safety or operational regression. A higher one-day target-hit percentage alone does not pass.

## 6. Benchmarks that do not yet exist

- Daily Top 5 live-session accuracy, direction accuracy and net outcomes: NOT ESTABLISHED.
- A matched multi-day 5m versus 15m comparison: NOT ESTABLISHED (latest export: one pair, zero forward observations).
- A validated 14:30 or 14:45 cutoff: NOT ESTABLISHED.
- A two-account Alpha/Beta capacity verdict: NOT ESTABLISHED (latest export Beta had zero wire calls).
- Verified live GTT success rate: NOT ESTABLISHED (latest export had zero tracked holdings during GTT verification).

## 7. December 15 partial-session baseline and corrected clock
[v9.0.81 Dec15 raw partial benchmark](benchmarks/v9.0.81-2026-12-15-partial.md). 12 completed scans median 260.6s; 2824 Alpha wire requests, 4 429s; 8 Fixed events, 0 full targets after actual publication in available receipt samples; 18 candle setups, no resolved net outcomes. Legacy scan-start cohort superseded for publication-clock interpretation only; do not combine incomparable windows or infer profitability.

## 8. Dec15 v9.0.83 afternoon partial benchmark
[Raw afternoon benchmark](benchmarks/v9.0.83-2026-12-15-afternoon.md). 20 completed scans median 147.8s; 3476 Alpha calls, 5 429; 6 new recommendations, two provisional +0.55 and no full target; one direct observation. 56 candle events, 0 resolved; swing cache not verified. Do not compare morning and afternoon as controlled A/B.
