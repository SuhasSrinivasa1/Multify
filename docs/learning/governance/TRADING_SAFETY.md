# Trading safety contract and acceptance matrix

Source authority: ../strategy-lock/README.md and docs/P0-P3-WORKING-RANGE-ACCEPTANCE.md. Source freeze is not certification of runtime or broker safety.

| Stage | Required invariant | Acceptance evidence |
|---|---|---|
| Candidate | Approved route only; research labels cannot authorize order | Frozen source parity and eligibility tests |
| Entry | Fresh Alpha executable quote; validate age/price, available cash, deployed cap, reservations and pending exposure | Mock stale quote, cash race, overlapping intents; broker-authorized acceptance separately |
| Dispatch | Deterministic identity, no blind retry after null/missing order ID | Lost acknowledgement reconciliation against broker order list |
| Fill | Partial/full fill and actual weighted average anchor | Broker status and quantity reconciliation |
| Protection | Identified active broker SELL GTT, correct quantity/price; no local-only claim | Create/read and failure cases; never mark protected solely from local intent |
| Failure | Explicit UNPROTECTED HOLDING alert; gate further BUY | Reconciliation, no blind resubmission; monitor remains active |
| Exit | Child SELL and remaining available quantity reconcile; no blanket 24h block | Insufficient shares and trigger without fill fixtures |
| Recovery | Restart/overnight/watchdog and broker state recover | Verified real broker state and independent controlled acceptance |

Fixed current source: −2% hard stop, +0.55% arm, +0.50% protected gain, +0.75% second trigger to +0.60%, thereafter +0.10 percentage-point ratchet. WR separate −1% hard stop/full target, no Fixed ratchet. Stops do not guarantee fills. Never loosen tighter protection. Read actual policy files for exact rounding and transitions.

The 2026-12-11 session had AutoBuy OFF, zero order wire calls and zero tracked holdings in GTT audits. P0 remains OPEN. Existing Univest, manual MIS and Forecast routes require owner review; no change or activation here. No real orders in automated tests.
