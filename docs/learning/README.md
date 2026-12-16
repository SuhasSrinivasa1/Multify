# Multify / Phayra — permanent learning and benchmark system

This directory is the mandatory pre-build reference. Start here on every issue, experiment, code change, APK build and release review.

## Reading order
1. MASTER_LEARNINGS.md — current architecture, durable findings and non-negotiable rules.
2. BENCHMARKS.md and benchmarks/v9.0.69-2026-12-11.json — what current evidence measures.
3. NO_REPEAT_REGISTER.md — experiments already attempted and why they must not be repeated unchanged.
4. DECISION_REGISTER.md — decisions, authority and status.
5. RELEASE_GATE.md — required evidence before a change can ship.
6. SOURCE_INVENTORY.md and DATA_PROVENANCE.md — what was inspected and what was deliberately not published.
7. Existing Daily Top 5 and P0–P3 acceptance docs in docs/.
8. Exact archived source note(s) relevant to the change in source-notes/.

## Authority and conflict resolution
Archived source notes are preserved verbatim as historical evidence. They include old proposals, old app states, interim findings and recommendations later superseded. They are not all current instructions.

When sources conflict, use this order:
1. Explicit current user instruction and project safety charter.
2. Current locked production source and its regression tests.
3. Current raw diagnostic export with exact timestamps and event IDs.
4. Deduplicated, reproducible replay from those exports.
5. Versioned project documents and release notes.
6. Archived assistant analysis / hypotheses.

Never silently reconcile contradictory source notes. Record the conflict and why the higher-authority source controls.

## How to add a learning
Every PR must add a dated docs/learning/changes/YYYY-MM-DD-short-name.md using CHANGE_IMPACT_TEMPLATE.md. Strategy or research changes must also update the experiment register and benchmark artifacts. The learning-gate workflow enforces this on future PRs after this corpus is merged into the active development branch.

## Benchmark language
- Observed means recorded in a source export.
- Sampled means observed at discrete broker/client LTP sweep times; it is not a continuous path or exchange tick.
- Matured means the stated observation horizon was available.
- Censored / unresolved means insufficient evidence; never silently count it as a loss.
- Simulated means a counterfactual calculation with explicit fill/cost assumptions.
- Realized means a broker-confirmed fill and exit. Never substitute a target touch for realized P&L.
- Champion means the best in-sample research variant, not a validated production strategy.

## Public-repository data policy
The repository is public. Raw research-backup ZIPs and full audit JSONL files are intentionally not committed because they contain account-level request traces, inventory/position detail and other private operational data. Their SHA-256 hashes, file counts, dedup results and sanitized aggregates are committed instead. The original 28 text notes are archived verbatim because they contain project decisions and historical analysis, not broker credentials.

## Historical engineering notes

Read HISTORICAL_ENGINEERING_LEARNINGS.md for the durable findings from the v6.9–v9.0.69 release history, including API scheduling regressions, cache, exports, backup, repeat-event attribution, Android persistence, news/institutional coverage and order protection.

## Exact strategy source freeze

Before any edit or build read [strategy-lock/README.md](strategy-lock/README.md), verify the pinned source with `python docs/learning/strategy-lock/verify.py`, and record the result. Do not regenerate the manifest to hide a change. The full Git snapshot and exact file fingerprints preserve the current implementation, including source conflicts requiring separate owner review.

## Permanent governance framework

Read [governance/README.md](governance/README.md) and its constitution, issue register, APK identity register, safety contract, factor dictionary, architecture, source registry, benchmark champions, release scorecard, migration and recovery manuals before each change. Run python -B docs/learning/governance/verify.py as well as the existing learning and strategy-lock checks. Formal validated champions are distinct from in-sample research leaders and remain unassigned without matched evidence.


## v10.1.0 Phayra automation

Read governance/AUTONOMY_POLICY.md and governance/EVIDENCE_EVENT_SCHEMA.md before using the evidence graph, LLM benchmark, fine-tuning or autonomous PR agent. The engineering agent is restricted to desktop research and dated change notes and opens draft PRs only. It cannot edit Android trading execution or strategy locks.
