# Change impact — YYYY-MM-DD / short title

## Learning sources read
- List the exact docs, source-note paths, release notes and code policies reviewed.

## Prior attempts checked
- Experiment IDs and rows in EXPERIMENT_REGISTER.csv reviewed:
- Why this is not a duplicate of a rejected/failed attempt:
- If repeating an experiment, what is materially different:

## Hypothesis and intended scope
- Problem:
- Hypothesis:
- Production, shadow or diagnostics only:
- Explicitly out of scope:

## Benchmark comparison
- Benchmark ID and baseline commit:
- Candidate population and dedup rule:
- Horizon / maturity / censoring:
- Baseline sample and metrics:
- Challenger sample and metrics:
- After-cost expectancy and cost/slippage assumptions:
- Target-first / stop-first / unresolved:
- MFE / MAE / downside / drawdown:
- API calls, cache, governor waits and latency impact:
- If not applicable, explain why:

## Evidence and sample size
- Independent sessions:
- Matured events:
- Repeated-symbol clustering:
- Holdout / walk-forward design:
- Known missing data and limitations:

## Frozen contracts and safety impact
- Fixed unchanged? Forecast unchanged? Working Range thresholds unchanged?
- Alpha-only execution / Beta read-only?
- Fresh quote / BUY acknowledgement / GTT / SELL reconciliation:
- New exposure while unprotected? Must remain impossible.
- Any explicit user approval required? Link the approval record.

## Tests and validation
- Unit / replay / backend tests:
- Source-parity and safety checks:
- Android build / APK / signature / checksum:
- Device validation:
- Broker-confirmed validation:
- Distinguish tests from live broker success.

## Decision
- SHADOW ONLY / ACCEPTED FOR CONTROLLED TEST / APPROVED PRODUCTION CHANGE / REJECTED:
- Remaining risks:
- Rollback commit / APK:
