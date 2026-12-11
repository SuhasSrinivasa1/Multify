# API management blueprint

Current source constants in engine/GrowwApiBudgetPolicy.kt and actual historical enforcement in data/network/GrowwHistoricalThrottlePolicy.kt:

| Category | Source hard constants /s,/min | App constants /s,/min | Evidence / caveat |
|---|---|---|---|
| Live | 10,300 | 10,300 | Fixed research 60% = 6,180; protection headroom 4,120 |
| Order | 10,250 | 6,150 | Alpha-only |
| Non-trading | 20,500 | 12,360 | Safety reads not sacrificed |
| Auth | 5,30 | 3,20 | Code constants, not newly verified broker limits |
| Historical | not established | 4,180 in budget policy | Separate enforced throttle 1,45; Dec11 observed config 1,45 |

These are source constants, not a fresh official Groww documentation verification. Recheck broker documentation before any API change. Local 5s cooldown constant is not universal recovery; observed endpoint/account cooldowns 90s/300s/90s Dec11. No hidden quota inferred.

Pipeline: account routing -> priority/admission (AlphaResearchAdmissionGate, BetaResearchGate, BetaPriorityPermitQueue) -> category/endpoint pacing (GrowwRateLimitInterceptor, GrowwHistoricalThrottlePolicy) -> wire audit/usage ledger -> recovery gate. GrowwHotDataCacheInterceptor is research cache; never use stale cached execution quote. Singleflight, completed-bar reuse and verified-empty polling are proposals needing matched evidence, not proven savings. Account mode Alpha default; Beta read-only explicit opt-in, no third account recommendation without evidence.

Dec11: 22,473 actual Alpha wire requests; Beta 0; 3 HTTP 429; cache 0/21,312; 172 completed scans. Use ../benchmarks/api-429-events.csv and baseline JSON for actual logs; compare same logged hours, coverage, holdings and market conditions. Measure 1s/60s/calendar minute separately, actual dispatch not logical attempt, request spacing, endpoint purpose, Retry-After, cooldown/recovery, overlapping local wait vs elapsed wall time. Never weaken protection.
