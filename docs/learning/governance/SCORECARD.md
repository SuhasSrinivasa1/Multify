# Release quality scorecard (100-point proposed weighting)

| Dimension | Points | Required evidence |
|---|---:|---|
| Trading strategy accuracy | 25 | Matched independent held-out target-first and net risk-adjusted performance |
| Capital protection/execution safety | 25 | All P0 acceptance, broker-confirmed GTT and failure/restart tests |
| API efficiency | 15 | Same coverage/hours/holdings, wire cost and 429/recovery |
| Scanning speed | 10 | Median/p90/p95 and quote/publication latency matched |
| Learning effectiveness | 10 | Walk-forward baseline and challenger, no lookahead |
| Application stability | 5 | Device crash/freeze/watchdog and recovery telemetry |
| Data integrity/continuity | 5 | Verified schema/row counts and restore |
| UI/responsiveness | 5 | Device frames, accessibility, navigation and screenshots |

Weights are governance criteria, not measured scores. For each dimension document baseline, observed metric, evidence, reviewer and score (0 to maximum) with rationale. UNKNOWN remains null; never award full points for missing evidence or normalize away unknowns. Do not publish a total until all eight measured. Critical protection, source integrity and data loss failures override any total. Documentation-only changes need not produce new market results. Current score is UNASSESSED, production release blocked on P0. See scorecard.json for machine-readable rubric.
