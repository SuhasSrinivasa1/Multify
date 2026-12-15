# Candle strategy revision ledger

| Version | Implemented logic | Evidence / limits |
|---|---|---|
| v9.0.80–84 | Candle geometry library (50 directional), candidate stream derived from Fixed detail/5m shadow; independent follow-up later added | Legacy coupled; never compare as independent discovery. |
| v9.0.85 | 74 directional recognizers (37 symmetric families), independent NSE LTP ranking, 5m / completed 15m aggregation, prior trend EMA, volume, VWAP/ATR, support/resistance, breadth, contextual outcome journal with uncertainty | CI 718 tests; live accuracy unestablished. Source a98238d614c9932fa4611193dc6b6618b5c06c72. |
| v9.0.86 | Same catalog; correct sign-symmetric body floor and separating-lines direction. Add version-tagged 28-day cache, incremental history, completed-session 5/10/20 return, RSI, MACD, day-high distance, time-to-close. Correct publication overlap and conservative outcome accounting. No automatic signal-weight adjustment. | Runtime 72c27f0dd6b65ad58630e4e5d8459d6d77bd930a. Unit tests + live acceptance required. |

Authoritative executable definitions: app/src/main/java/com/multify/traderpro/engine/CandleResearchPolicy.kt, CandleHistoryPolicy.kt, CandleMarketDiscoveryPolicy.kt, and data/repository/CandleResearchStore.kt. Do not add a duplicate pattern merely under a new name. Do not interpret a correct geometric pattern as a guaranteed profitable recommendation. No production authority. For any later rule change append the old/new definition, hypothesis, independent held-out comparison, failures and approval; never rewrite the previous version's results. See dated change records and benchmark ledger.
