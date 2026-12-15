# Append-only session learning index
Every uploaded export should receive a dated, deduplicated session note with source hash, version/commit, time coverage, evidence level, counts, matched horizons, API, protection, decisions, unresolved fields and references. Never publish raw private diagnostic exports, credentials, order identifiers, holdings or account details in this public repo. Keep private raw source separate. Distinguish prior analysis from independently reprocessed raw logs.
| Date/scope | Evidence | Learning | Reference |
|---|---|---|---|
| Oct 30 v7.9.17 | Historical summary | Target-ever not first-touch; preserve source contract | BENCHMARKS.md |
| Nov 20 v9.0.21–23 | Historical replay summary | Actual realized loss distinct from sampled returns | BENCHMARKS.md |
| Nov 23 v9.0.39 | Historical source/log review | Single-permit Beta serialization worsened scan latency | HISTORICAL_ENGINEERING_LEARNINGS.md |
| Nov 24–26 | Historical summaries | NSE 403 cooldown; database loss after reinstall; redundant polling; reset-aware repeat provenance | NO_REPEAT_REGISTER.md |
| Dec 11 v9.0.69 | Archived replay | 172 scans; 3 rate limits; provisional WR challengers; no trades | benchmarks/v9.0.69-2026-12-11.json |
| Dec 14 v9.0.78 | Owner supplied report, raw ZIP unavailable here | 109 scans, 10 rate limits; database populated; WR variants did not generalize | benchmarks/v9.0.78-2026-12-14-reported.md |
See MASTER_LEARNINGS.md, SOURCE_INVENTORY.md and source-notes/ for earlier history. Index is not a claim all raw logs are available.

Dec 14 news observation: user received no directional notifications; raw news telemetry unavailable. See benchmarks/v9.0.81-candle-news.md. v9.0.80 build failed; v9.0.81 fixes compile and adds opening and news diagnostics. No new live evidence.

Dec 14 v9.0.82 swing entry-zone alert: implemented a once-per-EOD-setup alert on first qualified completed Fixed-sweep LTP inside existing EMA20 pullback range; no extra Groww requests; below EMA20 invalidates; notification permission and duplicates audited. Existing EOD swing ledger is not an actual alert-price outcome. No baseline hit rate established; see benchmarks/swing-entry-alert-v1.md.

v9.0.82 CI follow-up: permanent learning gate required the eight standard change-note sections; swing entry alert note was expanded to match. Initial Android run is validating regression tests; final branch head includes subsequent journal concurrency and cache-cadence hardening.

v9.0.82 Android CI completed successfully on source-equivalent runtime commit d926d9a: 705 Android unit tests passed, package identity/version and APK signature verification passed, artifact 16782029374 uploaded. Later branch-head changes were documentation/governance-only; source lock remained pinned to runtime overlay ac16b2a. Device notification delivery and real-session behavior remain unverified.

v9.0.82 final APK verification: latest successful rerun 49339639218 (attempt 2) built the current runtime, passed 705 Android unit tests, APK identity and signature verification, and uploaded artifact 16783396578 (ZIP SHA-256 d0dea2fd30fde5052c19f04996ad3454940855b5098b69e459cfc5ce810151d8). First CI attempt hit Maven Central HTTP 429 for MockWebServer; retry passed. Physical device delivery and real-session outcomes remain unverified.

Dec 15 raw v9.0.81 partial export (SHA256 0c7fc6d30039a262279876910486b20818537b517ed377e47dc93d11c36386bd) reprocessed: 12 completed scans median 260.6s, Alpha 2824 requests/4 429, publication anchor falsely counted prepublication target, 18 candle setups 0 resolved, swing v9.0.82 not installed in export. See benchmarks/v9.0.81-2026-12-15-partial.md and changes/2026-12-15-evidence-reliability.md. No raw private logs committed.

Dec15 afternoon v9.0.83 raw partial export SHA256 9af06a4622176d6e3d150ec2459dce2fceeae5336b7e3bbb419eb704ab506b45, 12:50–14:19 IST. [Afternoon benchmark](benchmarks/v9.0.83-2026-12-15-afternoon.md): 20 scans median 147.8s; 3476 Alpha calls/5 429; 6 publication anchors, only one direct sample; 56 candles zero resolved; no swing evaluation and EOD cache unready suspected; duplicate news logs aggregated. Separate morning cohort, not controlled comparison. No runtime changes.

Dec 15 v10.0.0 Clarity TEST: UI-only overlay c80c874; retained existing v9.0.87 engine, Settings and broker paths. Reviewed Dec 11/14 WR evidence and Dec 15 partial cohorts, no new live evidence. See changes/2026-12-15-v10000-clarity.md. Independent WR discovery, news/swing outcomes, portable restore and device acceptance remain open.
