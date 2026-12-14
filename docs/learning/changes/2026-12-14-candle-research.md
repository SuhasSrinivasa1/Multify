# v9.0.80 Candle research TEST
## Learning sources read
Permanent source lock, prior v9079, existing FixedCandle/FixedFeatureSnapshot, five-minute shadow and research navigation; TA-Lib function catalog https://ta-lib.org/functions/ and https://ta-lib.org/api/candlestick-outputs/ are naming references, not numerical parity. Definitions are explicitly geometric V1 hypotheses, not calibrated trading signals.
## Prior attempts checked
No duplicate scanner. Existing Fixed full-market LTP sweep does not have OHLC for every stock. Reuse detailed completed 15m evaluations and optional live 5m shadow. No 1m/3m or BSE live feed yet, no synthetic sub-bars.
## Hypothesis and intended scope
50 directional labels / 25 mirrored predicate families, completed contiguous same-session bars; conditional entry past pattern extreme with ATR buffer, opposite extreme stop, 1.5R target; wick/body fractions, support/resistance, relative volume, context. Research page and grouped long/short notifications; no order action. Journal evaluates later available completed bars; ambiguous entry/exit, missing paths and horizon/session censoring separate from target/stop; 0.30% cost hypothesis. Bound journal to 5000, not full durable history. No automatic threshold mutation. Rule precision, coverage, alert pacing, persistence restoration and per-pattern calibration need validation.
## Benchmark comparison
No new market data; Dec14 reported benchmark retained. Prospective comparison against matched context/no-pattern baseline; 20 independent sessions and 100–200 mature events minimum project promotion goal, also report per-pattern uncertainty and multiple testing.
## Evidence and sample size
Synthetic tests only. No claim 50 patterns profitable, no gap-up prediction or validated TA-Lib equivalence. Existing source lock must continue to pass.
## Frozen contracts and safety impact
Fixed, Forecast, Working Range, Alpha execution and Beta read-only unchanged. No live order permission; no additional wire calls. Notification only for prospective uncrossed trigger, not an instruction to trade. No auto-short route.
## Tests and validation
Catalog, completed bar, gap and engulfing checks added. Android CI, signature, device tests and actual matched replay pending. Existing v9.0.79 is fallback TEST.
## Decision
Research preview only. Keep AutoBuy OFF. Future work: separate BSE instrument source, validated 1m/3m feed/aggregation, richer per-pattern fixtures, partial coverage counters, daily/weekly holdout scorecard, export/restore long-term journal, contextual calibration and alert suppression. Do not self-modify live rules or fabricate patterns.
