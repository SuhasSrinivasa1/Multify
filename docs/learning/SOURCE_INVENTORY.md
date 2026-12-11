# Source inventory and repository coverage

## GitHub repository snapshot reviewed

Repository: SuhasSrinivasa1/Multify  
Active source line: v9071-daily-top-five-research-20261211  
Base commit for this corpus: fef0516b136234cc9ed1e57afbd834c6bbb26da2

At that snapshot the repository tree contained 822 tracked blobs:

| Area | Count |
|---|---:|
| Production Kotlin files | 299 |
| Android Kotlin test files | 207 |
| GitHub Actions workflow files | 135 |
| Root release-note files | 68 |
| docs/ files | 26 |
| Backend files | 25 |
| Total tracked blobs | 822 |

The review covered the complete repository tree, all 26 existing project docs, root build/signing/release notes, the Fixed/Forecast/Working Range/stop/trailing/GTT/Beta contracts, the Daily Top 5 implementation, relevant service/repository/cache/backup/worker code, and existing verification workflows. This was not a claim of a line-by-line manual audit of every 299 production Kotlin file; that remains a separate code-review task.

## Uploaded project notes

All 28 uploaded .txt learning/analysis/build notes were copied verbatim to docs/learning/source-notes/. The two duplicated upload names were preserved separately with __upload-1 and __upload-2 suffixes. They are historical source notes, not all current requirements.

## Diagnostic and replay exports

| Source | Size | Entries / scope | SHA-256 |
|---|---:|---:|---|
| Phayra-2026-12-11-daily-diagnostics.zip | 10,085,113 bytes | 52 ZIP entries | 43f1f3b6eb00439ef28a90eb1f09efa144f90b46fc6b6f071952071ef7e62f2f |
| Phayra-2026-12-11-research-backup.zip | 16,840,222 bytes | 60 ZIP entries | cea99b2addbf4ae174d1526fe4fa7957c08228d18a553d241fd2eddba8cbdfec |
| Phayra-P3-Working-Range-Replay-2026-12-11.zip | source replay package | P3 replay, CSVs, tests and README | 7c06a7a43c21c3db0a7e4bf0d82f625a3b0d570616308bbc071a6552b3f2eb63 |

The two Dec 11 exports share 52 filenames: 27 shared files are byte-identical and 25 differ; the later research backup adds eight files. The replay uses the later cumulative data and explicit deduplication rules.

Raw ZIPs and full audit JSONL files are not copied into this public repository. They include account-level wire traffic, inventory/position and runtime detail. Sanitized aggregates, event-level research CSVs, archive hashes and dedup results are committed instead.

## Existing project documents retained

The current branch already contains the v9 master validation, 100-question release gate, v9.0.9 API governor report, v9.0.40 Beta capacity guard, independent Alpha/Beta recovery validation, v9.0.5/0.6/0.7/0.8/0.9 reliability scopes, v8.3.24 adaptive timeframe shadow, v8.3.25 parity audit, v8.3.26 5m candle shadow, v8.3.27 single-worker attribution, v8.3.28 −2% hard stop, v9.0.67 evidence continuity, v9.0.69 section outcomes, v9.0.70 P0–P3 acceptance and v9.0.71 Daily Top 5 contract. Existing release notes and workflows remain in place.

## Branching and PR lineage

The default main branch is older than the v9.0.71 active test line. This corpus is therefore committed on a dedicated branch based on v9.0.71 and proposed as a docs/process-only PR into that active line. It is not silently merged into the older default branch or used to merge divergent code branches.

## Reproducible P3 replay source

The standard-library replay implementation, deterministic unit tests and runbook are committed under tools/working-range-replay-2026-12-11/. Re-running it requires the two original private diagnostic ZIPs whose hashes are recorded above; those raw account-level archives are not published.
