# Decision register

| ID | Decision | Status | Evidence / rule |
|---|---|---|---|
| D-001 | Fixed remains frozen to the canonical FixedFinalContract and current 15m/40-factor/PRIMARY rules | LOCKED | FIXED_FINAL_LOCK.gitsha, FixedFinalContract and project instruction |
| D-002 | Forecast remains frozen; learning/shadow outputs cannot change its production behavior | LOCKED | Project instruction and V9 master validation |
| D-003 | Fixed common CNC long hard stop remains −2% from actual fill | LOCKED | HardStopLossPolicy |
| D-004 | Fixed stepped trail remains +0.55% arm, +0.50% initial protected gain, +0.10% ratchet | LOCKED | SteppedTrailingPolicy and release-integrity tests |
| D-005 | Alpha is the only execution/protection account; Beta remains GET/read-only | LOCKED | BetaReadOnlyInterceptor and execution/account routing guards |
| D-006 | A BUY is protected only after broker reports an identified active SELL smart order | LOCKED | GttProtectionReadinessPolicy |
| D-007 | Missing/null BUY acknowledgement requires order reconciliation; never blind resubmit | LOCKED | P0 acceptance contract |
| D-008 | No new BUY while any app-owned holding is unprotected or protection reconciliation is unresolved | LOCKED | P0 acceptance contract |
| D-009 | Recommendation deduplication is event-based, not symbol/day based | LOCKED | Historical duplicate suppression correction |
| D-010 | Research/Forecast/5m/Daily Top 5 signals cannot authorize production orders | LOCKED | Shadow isolation and Daily Top 5 v1 |
| D-011 | Working Range remains separate from Fixed, with its own v0.3 entry and −1%/full-target exit | LOCKED pending explicit approval | WorkingRangeCandidatePolicy, EntryMomentumPolicy and ExitPolicy |
| D-012 | Daily Top 5 is research-only, locks one daily list, does not force weak picks and does not short | ACTIVE TEST | Daily Top 5 v1; no live benchmark yet |
| D-013 | Use actual wire dispatches for API counts; separate cache, wait and logical-call metrics | LOCKED | API_WIRE telemetry |
| D-014 | Do not infer Groww hidden limits from local budgets or a few 429s | LOCKED | Dec 11 429 evidence and v9.0.9 validation |
| D-015 | Fresh Alpha execution quotes bypass research cache | LOCKED | Cache contract |
| D-016 | Low-priority research/prefetch yields to Fixed and position protection | LOCKED | v9 API reliability design |
| D-017 | Raw account/position/audit archives are not committed to public GitHub | LOCKED | Public repository data-minimization rule |
| D-018 | Every PR/build must include a dated learning-impact note and benchmark comparison | NEW PROCESS | This corpus and learning-gate CI |
| D-019 | No strategy challenger is promoted from a single session or in-sample winner | LOCKED | Benchmark acceptance standard |
| D-020 | Build/test/signature verification is distinct from device/live broker validation | LOCKED | Release gate |

## Conflicts preserved, not silently merged

- Older notes propose replacing or adapting live timeframe/strategy inputs. Current instructions freeze Fixed 15m and Forecast; those older proposals remain shadow-only.
- Older notes contain exploratory shorting ideas. The current Daily Top 5 can show bearish research only; it has no short-order authority.
- Historical v7.9.17 performance is not the canonical Fixed source contract; the source contract remains v7.4.1.
- App tracker, independent broad LTP sweep and matched 60m replay are different observation paths; retain all three rather than selecting whichever produces the best hit rate.
