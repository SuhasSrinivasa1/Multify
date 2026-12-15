# v9.0.84 Reliability & Performance TEST — requested implementation
Baseline: 5f92821105c605aae41225a0e04e83f00a7c1926 (v9.0.83 + documentation). Isolated test package, no main merge.
- Reuse actual-wire LTP leader response clocks for Fixed research outcomes, without new calls. Cache hit or sweep completion is not exchange tick age. Bounded in-memory journal; missed events still possible.
- Swing alert initialization on the existing background pulse consumer from the existing local EOD snapshot; explicit cache/data states. No new network calls.
- Bounded candle follow-up replaces an existing post-close discretionary research slot, max 8 persisted attempts/day, existing 429 quiet policy, no new setup or notification. Current research backup import reports before/after counts; device restore acceptance still open.
- News local master refresh and structured NSE/BSE filing identity; no unverified BSE-to-NSE mapping, no sentiment or trade permission changes.
- Wire attribution: rolling 1s counts, cross-category in-flight response-header timing and Retry-After. No quota, pacing or cooldown changes.
- Canonical Fixed region byte-identical. No intended production selection, confirmation, trailing, stop or execution changes.
- Historical completed-candle cache optimization, scan latency improvements, full portable database migration, end-to-end GTT tests, and matched 5m/15m profitability remain open. No real trading or profitability claims. Keep AutoBuy OFF and do not run two authenticated engines.
