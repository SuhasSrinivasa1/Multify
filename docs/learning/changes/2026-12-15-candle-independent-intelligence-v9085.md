# Phayra v9.0.85 — Independent Candle Intelligence TEST

Baseline: v9.0.84 reliability TEST commit 88a9fb8645830f9e38b7efd06e52f3feb3c76125.
Implementation commit: cf0935adaabd7289c7472fcf8f5fa6fca7db6d29.

## Source-derived design
- Technical Analysis Module 2: candle geometry, prior trend, support/resistance, volume and confirmation; indecision candles are not directional by themselves.
- Module 10 Trading Systems: systematic evaluation and explicit test discipline.
- Multify NSE Intraday Engine Strategy Playbook and Complete Trading System Master Handbook: pattern library as research features, not automatically promoted trading commands; context and outcome validation matter.
- External evidence reviewed: candlestick performance is market- and cost-dependent; RSI/MFI filters are not assumed to add edge automatically.

## Runtime changes
- Independent Candle candidate selection ranks the complete validated NSE LTP snapshot. It does not consume Fixed recommendation candidates, tiers, ranks, factor scores or Fixed shadow references.
- The full-market LTP snapshot remains shared infrastructure and is currently produced by the Fixed full-market sweep. Disabling that collector therefore removes fresh inputs to Candle discovery; this is a shared-data dependency, not a recommendation-selection dependency.
- One Alpha 5m history request per 12 minutes, maximum 8 attempts/day, subject to existing Fixed priority, usage governor, broker readiness, cooldown/429 quiet period and managed-holding protection priority.
- The single 5m response feeds 5m patterns and locally aggregated complete 15m bars. No second 15m historical request.
- 74 directional research recognizers: 37 paired families. Additional gap-heavy/low-frequency book patterns are deferred until prior-session gap evidence and definitions can be validated; no unsupported pattern claims.
- Context features: prior trend/EMA regime, companion timeframe alignment, same-time-of-day volume ratio when available (otherwise explicitly labelled prior-20-bar fallback), VWAP distance in ATR, support/resistance distance, broad-market breadth, and transparent heuristic research-quality components.
- Outcome journal adds MFE/MAE and time-to-entry/exit. Context-conditioned statistics use Beta(1,1) smoothing and 95% Wilson intervals. Thirty resolved events across ten resolved sessions are required before walk-forward review.
- Fixed same-symbol overlap within ±5 minutes is stored as diagnostic annotation only; it does not affect discovery, score or selection. It is not a Pearson correlation estimate.
- Historical v9.0.84 Candle rows are normalized on load; old rows are labelled LEGACY_FIXED_COUPLED and are excluded from independent-overlap denominator.
- Fixed 40-factor scoring, production 15m inputs, confirmation, target, stop, trailing, Alpha execution and Beta read-only contract remain unchanged. Canonical Fixed source region is byte-identical.

## Limitations and safeguards
- Full LTP is client-received data; exchange tick age is not verified.
- LTP alone does not establish spread, order-book liquidity or fillability.
- Same-time-of-day RVOL falls back to prior-20-bar average until at least two comparable prior sessions exist.
- The 0.30% simulated cost assumption is not verified realized brokerage/charges.
- MFE/MAE are OHLC-sampled, not complete tick paths.
- Pattern quality is a heuristic research score, not a probability.
- No automatic pattern weight promotion, no production trade authority, no Fixed/Forecast changes. Keep AutoBuy OFF during device validation.
- Device-level backup restore, notification, live API capacity and broker-side GTT behaviour still require acceptance testing.
