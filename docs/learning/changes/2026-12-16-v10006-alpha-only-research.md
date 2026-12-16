# Phayra v10.0.6 — Single-Alpha Research TEST

## User context and observed baseline
Owner explicitly confirmed one Alpha account and no Beta account. Do not assume Beta capacity or require a second account. Preserve optional existing Beta read-only configuration and alpha-only order authority. Morning 16 Dec v10.0.3 export: Working Range had 242 evaluations, 70 distinct symbols, zero qualifiers as of 09:37; Candle had zero completed evaluations, 156 deferrals and zero cached symbols. Later owner reports two Range recommendations appearing near peaks; their identities, exact entry paths and outcomes are not yet available. No profitability claim.

## Changes
- Range first qualification is exposed through a presentation-only StateFlow from the existing worker; visible pending rows have a 3-minute freshness check and require active session/scanner/auth. Confirmed cards expose first qualification price and drift; >4 ATR VWAP extension or >=0.5% drift plus declining RSI is a research caution, not an order veto. Existing two independent scans, 36-minute age, 1.6% drift, targets, stop and order rules remain unchanged.
- Candle worker startup uses the existing atomic lazy-job start gate. Local research is before optional network admission. Independent Range uses existing full-market snapshot and cached 5m histories, and independently ranked shared completed 15m bars. Candle selects up to eight available shared 15m histories using absolute move from first sweep baseline, both directions, not Fixed scores, recommendations or rank. Raw completed bars from already-paid evaluations are shared; missing 5m is not synthesized. This is bounded research, not independent full coverage of all NSE candles. Missing bars and stale samples remain excluded.
- Separate visible local Candle and 5m network status. New local matches pass through the existing research alert path. Existing optional 5m fetch budget unchanged, no new broker calls for local sharing. Independent Range candidate reasons, near-qualifier and provenance logged. The timing watcher from v10.0.5 remains bounded and yields to official scans/protection.

## Safety and validation
Canonical Fixed source region, production factors, confirmation, stop/trail and Forecast unchanged. No changes to Settings, Alpha authentication, existing order authority or live strategy thresholds. New warning is a hypothesis, not validated. Single-Alpha contention still may prevent 5m fetches; local 15m coverage depends on existing fresh usable data. User-reported two Range calls require next export for matched outcome validation. Need measure quote-to-display, first-qualification to confirmation, target-first/stop-first and matched horizons; do not infer market peaks from sparse prices. Verify worker single flight and no extra local wire traffic. Full regression and signed APK build; emulator and physical acceptance separate.

## Installation
Separate TEST package, preserve previous APK and export research; stop old authenticated engine before starting the new one, verify existing broker positions and protection, keep AutoBuy OFF for acceptance. No guarantee of profitable or earlier executable entries.

## Learning sources read
Read MASTER_LEARNINGS.md (canonical Fixed contract, execution protection, wire-request counting), NO_REPEAT_REGISTER.md (failed immediate Range entry, blanket threshold relaxations, unsafe cache and API assumptions), BENCHMARKS.md (Dec 11 matched outcomes), the v10.0.5 timing shadow note, and the Dec 16 morning v10.0.3 diagnostic review available in the project. Raw morning archive is not reprocessed for this build repair.

## Prior attempts checked
Immediate Range entry was rejected in the Dec 11 60m replay (4 target-first, 6 stop-first, 1 unresolved; -0.397% simulated mean). A 4 ATR VWAP veto was not compelling. Single-account starvation is addressed with local reuse and presentation, not threshold changes, increased API caps, or a new BUY path. Do not assume Beta exists.

## Hypothesis and intended scope
Separate local evaluation from network admission and expose first Range qualification as non-executable evidence. Reuse already-paid completed bars with valid provenance, retain the optional bounded network budget. Build repair only adds documentation, experiment registration and bounded AMFI fetch retries in CI; no runtime source changes.

## Benchmark comparison
See ../benchmarks/v10.0.6-alpha-only-research-baseline.md. Compare matched current candidate episodes and horizons against the unchanged parent v10.0.5 and historical Dec 11 benchmark; no v10.0.6 live outcomes are available.

## Evidence and sample size
Dec 16 morning v10.0.3 partial review through 09:37 IST: 242 Range evaluations across 70 symbols, zero qualifiers; 156 Candle deferrals and zero successful evaluations. Alpha 2319 actual calls, zero recorded 429; Beta zero. These are reported diagnostic counts, not new replay. No completed challenger sessions, matched events or realized returns.

## Frozen contracts and safety impact
Preserve the exact approved runtime overlay, canonical Fixed 40-factor and 15m strategy, confirmation, target, common -2% stop and +0.55/+0.50/+0.10 trail, Forecast freeze, existing Range execution/exit rules, Alpha-only order authority and Beta read-only guard. Local research and pending display do not authorize orders; protection retains priority.

## Tests and validation
Original run 49719750337 passed canonical Fixed/Settings, exact source lock and governance preflight; AMFI fetch timed out before Android regression. PR gate 49719767197 failed on missing note sections. Restore the required register and benchmark, retry AMFI at most three times with backoff, fail closed if still unavailable; no fallback or test skipping. Require PR gate, Android regression, package/signature verification, emulator smoke; physical and broker validation pending.

## Decision
TEST only, not production approval. Keep AutoBuy OFF during acceptance. No change to live trading thresholds and no performance or profitability claim. Require matched independent-session evidence before promoting any research hypothesis.
