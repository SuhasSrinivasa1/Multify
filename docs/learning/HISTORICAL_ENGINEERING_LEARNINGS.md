# Historical engineering learnings across versions

This document consolidates version-specific findings from existing release notes and the 28 uploaded source notes. These are historical observations, not automatically current implementation facts. Re-check the active source and current telemetry before changing anything.

## 1. API scheduling, Beta capacity and scan throughput

### v8.3.8–v8.3.9: local budgets do not explain every 429
- Historical Nov 9 log: Alpha quote endpoint returned HTTP 429 when the local governor reported 45 requests in the preceding minute against an app ceiling of 210/min.
- Alpha/Beta batches were split 27/26 in that export. A second account did not prevent a provider rejection.
- A global/category budget does not prove that an individual endpoint, account, credential, network or shared application quota will accept a request.
- Remove genuinely redundant margin-read call sites only after auditing every dependent BUY guard. Do not remove holdings, positions, order or GTT reconciliation needed for safety.
- The later v8.3.9 cooldown proposal used 90 seconds for the first isolated 429 without a longer server instruction, then escalating 5/15/60-minute recovery. These are local recovery policies, not provider-supplied limits.

### v9.0.39: avoid application-created serialization
- Three scans were 117.5s, 136.7s and 155.1s; discovery phase increased 76.5s → 98.8s → 112.3s while detail research stayed around 38–43s.
- Beta queue recorded 112 positive waits and 172.0s aggregate wait; 144.3s was local priority-queue wait, 28.1s pacing wait.
- A single permit serialized all Beta LIVE requests. This was an application bottleneck, not proof of a broker limit.
- Carry-forward: use bounded in-flight concurrency with a central governor, priority and cancellation. Do not hold a single global permit across the entire network call.

### v9.0.40: detail capacity is a separate bottleneck
- Historical Beta capacity audit recorded 117 live requests in 160 seconds, approximately 53.1 minutes of queued work and 14.7 minutes of governor waiting in aggregate.
- The app's detail queue can be the bottleneck even when discovery is healthy.
- A 90-second scan intent is not achievable by issuing dozens of sequential historical calls. Reuse safe completed history prefixes and report partial coverage rather than inventing data.

### v9.0.60–v9.0.62: recovery and single-account modes
- v9.0.60 introduced conservative Beta-only infeasible-sweep admission, prefetch guards, reset-aware dual-reference reporting, news resolution and progress-time alerts without adding Groww requests.
- v9.0.61 invalidates tokens after 401/403 and keeps authentication recovery manual/visible. The ten-minute heartbeat applies only to a truly empty portfolio; external holdings, pending orders and critical protection paths retain their safety cadence.
- v9.0.62 made Alpha-only the default, with explicit Beta opt-in only after manual successful authentication; it removed redundant post-response batch delays while retaining central admission and per-window pauses. No performance gain was claimed until live validation.
- Stop scanning before changing account mode; in-flight calls may finish. Never let a stale Beta token be used through an Alpha compatibility path.

### v9.0.9 and Dec 11: actual wire counts are the evidence
- Keep rolling 1s, rolling 60s and calendar-minute budgets distinct.
- Report local governor wait, queue wait, HTTP 429, Retry-After, cooldown and recovery separately.
- The Dec 11 429s occurred below local app caps. Do not infer hidden Groww limits or increase limits from this sample.
- Alpha executes/protects; Beta is GET-only. A zero-Beta session cannot prove two-account capacity.

## 2. Historical data, archive access and backup continuity

### NSE 403 and lost local history
- v9.0.51 export recorded HTTP 403 from NSE, Niftyindices and archive hosts. The importer persisted cooldown, suppressed retries and preserved existing data, with zero extra Groww calls.
- The new installation showed zero archived sessions after the previous installation had 23 sessions; 132 weekdays were missing because local history was not migrated and downloads were denied.
- A 403 does not identify whether the block is IP, session, request header or another source-side restriction. Do not bypass controls or hammer endpoints.
- Portable research DB backup/migration is a major data-continuity requirement.

### Zero-KB and partial backup lesson
- Earlier export analysis identified a zero-KB archive as a separate failure class. A filename, successful job status or ZIP shell is not proof of complete data.
- Check nonzero byte size, ZIP integrity, SHA-256, table row counts, JSONL line counts, queue barrier and restore into a clean installation.
- The Dec 11 full backup ZIP passed staging/checksum verification but five research SQLite databases contained zero business rows. The manifest correctly classified research data as partial/empty.
- Never clear data or uninstall the source installation until a populated restore is verified.

### Export/retention proposals are not permission to delete
- A Nov 26 proposal suggested checkpoints every 20 recommendations or three hours, plus a nightly final archive.
- It is a proposal, not a validated retention policy. Any checkpoint must be atomic and verified before working data is pruned. Keep the original source until round-trip restore passes.

## 3. News, institutional and portfolio research boundaries

- v9.0.58 introduced independent exchange RSS capture, conservative sentiment and 1/3/5-hour counts without new Groww requests. BSE-only identifiers were not mapped to NSE quotes; unclassified disclosures must remain unclassified.
- Full FPI registry import and broad BSE mapping remained incomplete. Do not label unknown counterparties FII/DII.
- Portfolio features in v9.0.58–v9.0.60 were cached preview/shadow research, not order automation. No broker transaction ledger, funds reservation, actual averaging fills or guaranteed GTT protection was established.
- Daily bars were unadjusted; corporate actions and complete 5m/15m OHLC paths were not available in those shadow studies.
- Local portfolio/research journals were not automatically portable in earlier versions. Preserve local DBs and verify export/restore.
- News sentiment is evidence, not an order. Preserve source URL, published time, first-seen time, symbol mapping and classifier provenance. A source failure must not be represented as a neutral/positive result.

## 4. Repeat recommendation and entry-time attribution

- Nov 26 sample: first recommendations 32 events / 25 matured at 60m / 5 target-first / 5 stop-first; repeat recommendations 14 / 8 matured / 1 target-first / 3 stop-first. This justified a 30m versus 45m repeat-separation shadow test, not automatic repeat suppression.
- The same audit found the first-PRIMARY reference could survive an intervening non-PRIMARY state, inflating repeat-event drift. Use reset-aware current-episode attribution and retain first-ever PRIMARY separately.
- Capture immutable first qualification and confirmation feature snapshots; don't rely on a mutable last snapshot to explain an earlier entry.
- The Dec 11 v9.0.69 export has 44 Fixed recommendation events but no verified exchange quote timestamp in 44/44. Client receipt is not exchange tick age.

## 5. Android performance and persistence

- Nov 26 source review flagged repeated whole-state JSON deserialize/serialize and synchronous SharedPreferences commit for individual recommendation updates as a code-level performance suspect.
- That historical observation is version-specific; it does not prove the same code path remains in v9.0.71.
- The same export showed large audit/factor/path files and 144,034 audit records; aggregate governor waits were not wall-clock time.
- UI frame telemetry was empty in that sample. A LazyColumn does not prove the screen is free of main-thread disk/JSON work.
- Before adding workers or changing UI lists, measure Android frame time, main-thread disk work, heap/GC, database transaction time, worker concurrency and I/O on the target device.

## 6. Execution, parallel BUY and GTT safety

Historical parallel-buy review identified:
- A global BUY mutex serializing distinct symbols.
- Deferred GTT creation by the position monitor.
- Failed GTT paths that could continue monitoring without verified server protection.
- A shared Boolean for critical operations, unsafe under concurrent BUY/SELL.
- Existing broker-order reconciliation that must not be removed.

Carry-forward design principles:
- Per-symbol order coordination plus synchronized cash reservation.
- A concurrency-safe active-operation counter.
- Immediate GTT attempt after confirmed fill and broker-side verification.
- Critical UNPROTECTED HOLDING alert and no further BUY while unresolved.
- Reconcile missing/null BUY acknowledgements and child SELLs; never blind-resubmit.
- Verify insufficient-share SELL recovery and avoid a blanket 24-hour SELL block.
- No CI test may place a real order. Separate mock, paper, device and broker-confirmed tests.

## 7. Forecast tiers, Univest and shorting

- Older v6.9 notes introduced PRIMARY / SECONDARY / RESEARCH tiers; PRIMARY alone was eligible for the then-Forecast BUY path, while SECONDARY was a watchlist and RESEARCH was counterfactual only. “Five recommendations” was a maximum, not a quota.
- Later user instructions froze Forecast and removed shorting architecture. Do not re-enable an older Forecast or short execution path from historical notes.
- v7.9.42 Univest remained learning-only. Preserve unmatched notifications for diagnosis, pair official entry/exit events, parse emoji/ticker formats, and do not treat re-entry or duplicate notifications as a new executable BUY.
- Daily Top 5 bearish ideas are research-only; they do not authorize short orders.

## 8. Build, signing and release hygiene

- Multiple historical TEST APKs used different debug certificates or application IDs. A passing build does not mean it can update the installed app in place.
- Verify package ID, versionCode, versionName, signer fingerprint and SHA-256 against the installed package before upgrade.
- Export and restore research and reconcile broker holdings/GTT before uninstalling any app that may own positions.
- CI/source parity, Android tests, device tests and broker-confirmed protection are separate gates.
- v9.0.63 Material UI changes were presentation-only; no strategy or broker behavior changed. Visual/accessibility claims require device screenshots, font scaling and TalkBack checks.

## 9. Version lineage summary

| Version line | Durable learning |
|---|---|
| v6.9 | PRIMARY/SECONDARY/RESEARCH tier separation; no forced quota; learning snapshots |
| v7.9.42 | Univest learning-only; preserve unmatched events; do not create duplicate executable BUY |
| v8.3.8–v8.3.9 | 429 can occur below local budget; remove redundant reads only, preserve inventory/protection |
| v8.3.24–v8.3.28 | Adaptive timeframe remains shadow; preserve parity; one worker; −2% stop and GTT safety |
| v9.0.39–v9.0.40 | Avoid global Beta serialization; separate discovery and detail capacity |
| v9.0.58–v9.0.63 | News/portfolio shadow; no extra Groww requests; preserve data and manual auth; UI-only changes stay separate |
| v9.0.67 | Capture original entry and quote provenance; event IDs survive restore; partial backup coverage explicit |
| v9.0.69 | Independent section outcomes and sampled maturity |
| v9.0.70 | P0–P3 research-only Working Range changes and independent outcome export |
| v9.0.71 | Daily Top 5 research-only, morning cutoff, immutable daily list, local bounded learning |

These summaries do not replace the original version docs or archived notes. Use them to find the exact source before modifying the relevant code.
