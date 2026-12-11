# Stock behaviour evidence register

One independent day (Dec11 v9.0.69). See ../benchmarks/working-range-events.csv and variant-comparison.csv for event evidence. These are sampled paths, not actual fills.

| Observation | Evidence | Status |
|---|---|---|
| Normalized continuation | 5 target-first/0 stop-first/1 unresolved, 6 matured, mean +0.614% after assumed 0.30% cost | In-sample research only |
| High volume acceleration | FAZE3Q 12.109 and SAPPHIRE 11.499 stopped first; max10 variant 6/1/2, 9 matured | Hypothesis, not universal veto |
| High RSI alone | Winners can have high RSI; RSI70 variant 7/7/2 of16 and −0.206% | Standalone relaxation rejected for now |
| Same completed candle confirmation | 11/11 confirmations; median about 2.06m | Repeat scan ≠ new technical evidence |
| CROMPTON / SGRL | App tracker and broad sweep disagreed on outcome path | Retain both; no continuous-path assumption |
| Fixed transfer | 8 of13 matured target-first under WR stop failed at least one WR gate | Research rejected-winner cohort |
| Late scanning | Dec11 weak late observations, missing matched opening data | 14:30/14:45 cutoff shadow only |

Record future observations by immutable event ID, symbol/date, regime, first PRIMARY and publication drift, feature values, target/stop order, MFE/MAE, cost assumptions, horizon, censoring and confidence interval. Cluster repeated symbols and days. No permanent symbol blacklist or buy recommendation from this evidence. Preserve losers and unresolved cases.
