# v9.0.69 — Unified Research Outcomes

## Scope

This release adds an outcome and evidence layer around existing research sources. It does not change the frozen Fixed 40-factor scoring, production 15-minute inputs, confirmation, target, stop, Alpha execution, Beta read-only routing, or broker protection rules.

## Portfolio Intelligence

- Portfolio research now attempts a read-only Alpha holdings/positions refresh when the screen is opened.
- Inventory readiness is explicit: setup required, re-authentication required, stale, refresh failed, or ready. Missing inventory is never presented as an empty portfolio.
- UP/DOWN pattern classification is independent of paper budget. A zero budget suppresses paper quantity only; it no longer hides an otherwise qualifying research pattern.
- Swing/portfolio research remains shadow-only and cannot create orders or GTT changes.

## Daily stock outcomes

- Fixed and Working Range cards compare the recommendation reference with the matching validated NSE EOD close. If the matching date/close is absent, the card remains waiting rather than guessing.
- Live News stores the first eligible validated NSE EOD close after its captured baseline. Events without a valid baseline timestamp or matching EOD close remain unresolved.
- Equity large-cap/watch cards show the latest paired-close daily move and matured intraday / three-session watch outcomes.
- Historical-low cards show latest EOD daily movement. Market-cap breadth is separated into Large, Mid and Small classifications.
- FII/DII rows show one-session and five-session EOD outcomes, separately for FII, DII and combined disclosed transaction sides. Baselines use the latest EOD close available at disclosure receipt; outcomes use future EOD closes. These are alignment observations, not recommendations or realized P&L.

## Swing lifecycle

Swing watch cards distinguish WAITING FOR PULLBACK, ENTRY ZONE REACHED (still requires independent confirmation), and RESEARCH COMPLETE. The three-session benchmark is measured from the original EOD watch close, not from an executed pullback entry. It is not a trade return.

## Results summary

A new top-bar results icon opens the cross-source scoreboard. It shows denominators, positive/negative/flat or non-hit outcomes, pending observations, independent days, mean directional returns where available, and market-cap daily breadth.

The leaderboard ranks only within comparable outcome horizons and requires at least 20 matured observations across at least 5 independent days. Different horizons are not combined. Insufficient evidence is shown as insufficient evidence, not as a winner.

## Data and interpretation limits

- Client-observed LTP samples are not continuous exchange price paths.
- Daily movement from prior close is not the same as recommendation return from entry.
- FII/DII disclosed transactions are not buy/sell recommendations.
- Live News alignment is measured against sentiment and a captured price baseline; mixed/neutral events are not forced into wins or losses.
- Swing benchmarks do not imply an executed trade.
- Missing symbols, timestamps, EOD closes, and unresolved observations are excluded or marked WAIT; they are not fabricated or treated as losses.
- Bulk/block disclosure imports run after hours; promoter/PIT filings are checked during market hours by the existing scheduled research worker. EOD outcomes mature only after validated exchange closes.

## Safety

No broker order, GTT, stop, target, account-routing or Fixed strategy threshold was changed by this release. Alpha remains the only execution account; Beta remains read-only. Portfolio Intelligence remains paper research only.
