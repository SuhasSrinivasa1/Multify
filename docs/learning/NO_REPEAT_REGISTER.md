# No-repeat register — attempts, outcomes and guardrails

This register prevents repeating a previously tested change without explaining what is materially different. “Not promoted” does not mean the hypothesis is permanently false; it means the same test must not be repeated as if it were new.

| Experiment / implementation | Observed result | Current decision |
|---|---|---|
| Replace 15m Fixed with 5m / switch at 9:45 | Only one 5m pair and zero forward observations in latest export; indicator meaning changes with timeframe | Do not switch production. Continue matched shadow only |
| Immediate first-qualification Working Range entry | 60m: 4 target-first, 6 stop-first, 1 unresolved; mean simulated net −0.397% | Rejected as current entry proposal |
| Require strictly adjacent scan confirmations | 60m: 5 target-first, 5 stop-first, 1 unresolved; mean −0.188% | Rejected as current proposal; retain current confirmation |
| Blanket RSI ≥65 | 7 target-first, 7 stop-first, 3 unresolved; mean −0.217% | Do not use as standalone filter |
| Blanket RSI ≥70 | 7 target-first, 7 stop-first, 2 unresolved; mean −0.206% | Do not use as standalone filter |
| Green-volume share ≥75% | Same 11-event outcome as baseline | No demonstrated effect in this sample |
| Green-volume share ≥70% | 7/2/3 from 12 matured; mean +0.254% | Shadow hypothesis only; changes candidate population |
| Volume acceleration maximum 8 | 6/2/1 from 9; mean +0.294% | Shadow hypothesis only |
| Volume acceleration maximum 10 | 6/1/2 from 9; mean +0.410% | Shadow hypothesis only; do not turn into production veto |
| Volume acceleration maximum 12 | 6/2/2 from 10; mean +0.239% | Shadow hypothesis only |
| Stabilization / normalized continuation (RSI≥65, RVOL 1–5, non-negative RSI slope, 15m range≤2 ATR, other baseline gates) | 5/0/1 from 6; mean +0.614% | Highest one-day in-sample result; NOT validated, do not auto-promote |
| VWAP maximum 4 ATR | 6/3/1 from 10; mean +0.052% | No compelling improvement; do not hard-veto on this sample |
| VWAP maximum 4.5 ATR | Same outcomes as baseline | No demonstrated effect |
| Target requirement maximum 1.8 or 2.0 ATR | Same target/stop counts as baseline, mean +0.082% | No demonstrated improvement |
| Drift maximum 0.75% | Same outcome counts as baseline | No demonstrated improvement |
| 60-minute-to-close gate | Same outcome counts as baseline | No demonstrated improvement |
| New completed 15m candle required | Only one event; censored/stop-stressed result −1.3% | Inconclusive, not a validated improvement |
| Treat all target-ever touches as wins | Ignores whether stop occurred first | Prohibited; use first-touch ordering and censoring |
| Treat app tracker as the only outcome path | Misses some market-wide adverse observations; broad sweeps miss some tracker target observations | Keep tracker and independent sweep side by side |
| Treat sparse LTP as continuous tick path | Sampling gaps can hide intrabar order | Prohibited |
| Treat client quote receipt as exchange tick age | Exchange timestamp absent in 44/44 Dec 11 publications | Keep client and exchange timestamps distinct |
| Raise API request rates after a 429 | Latest 429s occurred at low local recorded counts; hidden limits unknown | Do not increase caps without official docs and matched tests |
| Assume Alpha+Beta means twice the broker capacity | Beta had zero wire calls in latest export | Capacity verdict not established |
| Trust cache effectiveness without hit data | Latest cache counters: 0 hits / 21,312 misses | Measure hit/miss/TTL/inter-request gap before claiming benefit |
| Use cached research quote for BUY/SELL | Stale quote can authorize an unsafe trade | Prohibited; fresh Alpha execution quote required |
| Reduce holdings/order/GTT monitoring unconditionally | Could weaken protection during managed exposure | Optimize only verified-empty state; preserve fresh safety reads |
| Deduplicate by symbol/day | Suppresses genuinely new setups | Deduplicate by recommendation-event identity |
| Resubmit BUY after missing/null order ID | Can create duplicate exposure | Reconcile broker order list before any retry |
| Treat local stop/GTT intent as active protection | No broker-confirmed order ID/status | Require broker-confirmed active identified GTT |
| Treat “ZIP complete” as full learning backup | Latest backup had five empty research databases | Verify populated row counts and restore round-trip |
| Treat a passing CI/APK as live validation | CI cannot prove Android background scheduling or broker behavior | Separate source, device, paper and broker-confirmed gates |

## Additional anti-regression rules

- Do not change Fixed scoring, 15m inputs, confirmation, target or SELL/trailing thresholds without explicit approval.
- Do not allow research-only labels, Daily Top 5 or Beta to execute orders.
- Do not create arbitrary internet fallback sources without provenance, timestamp, licence/terms review, rate-limit policy and a fallback test.
- Do not classify unknown institutional counterparties as FII/DII. Report disclosure and classification coverage.
- Do not force three long picks when fewer than three meet minimum evidence; an empty slot is safer than a fabricated recommendation.
- Do not claim profitability from +0.50%, +0.55%, target-ever or MFE alone.
- Do not call an unresolved or immature event a failure.
- Do not repeat a parameter sweep on the same session and call it independent validation.
