# P0–P3 acceptance backlog (draft research branch)

Base: v9.0.69 section outcomes, commit d092de7572c02442ec7adfbf9e1edb89b0a35ade.
This is NOT a production release or a live trading permission. Fixed and Forecast production contracts, Working Range v0.3 candidate policy, order guards and exit policy remain unchanged. No AutoBuy enablement.

## P0: Release-blocking trade safety — not completed by P3
- Verify fresh Alpha executable quote, timestamp and book, cash/holdings/pending reservations, deployed cap and concurrent exposure.
- Exercise BUY deterministic ID and missing/null acknowledgement without resubmission, partial fill, actual fill anchor, create/read GTT, failed GTT and child SELL reconciliation, insufficient shares, explicit UNPROTECTED HOLDING, block further BUY until protection verified, RMS margin classification, no blind SELL block, restart/overnight recovery.
- Mock all failure paths and verify broker-authorized controlled acceptance separately. A session with no orders cannot pass live acceptance. No real order in CI.

## P1: Performance and research integrity — partially addressed
- P3 independent sweep outcome export and confirmation scan provenance committed here; never overwrite live or tracker state.
- Still open: final Fixed outcome sweep alignment; 429 sanitized response headers/body/request id, endpoint admission and wait accounting; historical completed-bar cache reuse and singleflight; inspect price-band quote purpose with symbol request IDs before changing universe; verified-empty inventory heartbeat only when no pending/managed exposure; preserve fresh execution and all protection calls; fix first-PRIMARY export continuity; reconcile category budgets with broker and local rules; Beta remains read-only and actual architecture is Alpha-only until approved validation.
- Still open: archive content/row coverage and round-trip research restore; passive Forecast news toggle semantics; full session capture; matched 5m/15m and cutoff shadow comparisons. No new API or strategy thresholds on this branch.

## P2: Android
- Frame/heap/GC/db transaction and worker latency profiling; bounded archives and UI working set; no optimization claim without measured same workload.
- Full Android regression suite and frozen-source boundary must pass; actual device and live protection untested.

## P3: Fixed-to-Working-Range intelligence
- Two overlapping Dec 11 archives, 3811 unique evaluations, 144 baseline passing observations, 11 confirmations; all 11 reused the same completed 15m candle.
- Off-thread single-observation baseline/challenger labels added with null data fail-closed. Research-only variants do not confer confirmation or order eligibility.
- Immutable first/confirmation bar and actual scan timestamps added to Working Range export (legacy unknown stays null).
- Independent 15/30/60 minute broad-sweep outcome export using confirmation anchor, 85% coverage, sweep start strictly after confirmation, same-session path, three-minute maturity tolerance. Original tracker is preserved. No additional broker calls. Tests for stop-first, missing observations, duplicate sweeps and late sessions.
- Offline paired study: 60m baseline 6 target-first, 3 stop-first, 2 unresolved; broad full-day path 7/3/1 vs candidate tracker 8/2/1. Alternative acceleration <=10: 6/1/2 of 9; stabilization RSI>=65 + positive RSI slope + range <=2 ATR + RVOL<=5 (other gates preserved): 5/0/1 of 6; green share>=70%: 7/2/3 of 12 matured (13 events). These are in-sample hypotheses, not certified filters. First qualification alone and blanket RSI70 performed worse. No changes to actual gates.
- Next acceptance: retain candidate population including rejects and non-publications, prior setup context, fresh ask/spread/depth, 5m confirmation only from actual complete bars with explicit budget; train only on past completed sessions; walk-forward independent days, costs/slippage, adverse sampled crossing stress, event-cluster uncertainty, portfolio constraints and holdout evaluation. Do not auto-promote any rule. Repeat events shadow only. Production change requires explicit approval and separate versioned safety tests.

## Status
Source changes and tests in this draft cover P3 evidence and export only. Earlier P0–P2 work remains release-blocking as marked. No new APK/version promotion until complete regression and signing verification. Never characterize this as 100% trading accuracy.

## Research preview packaging
- Version 9.0.70-p3-research-preview, uniquely suffixed debug application ID; not an in-place production update.
- Corrected idle inventory pending-entry predicate to include unresolved Working Range order intents as well as Fixed and Forecast, preventing idle throttling from classifying a pending Working Range order as an empty state. Existing protective and external-inventory cadence unchanged.
- Release remains partial: P0 live validation, other P1/P2 implementation and acceptance remain outstanding. No claims of comprehensive remediation.
