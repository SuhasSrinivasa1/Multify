# Data provenance, deduplication and privacy

## Deduplication

The Dec 11 daily diagnostics and full research backup are overlapping exports, not two independent trading sessions. Their 52 common filenames were compared by SHA-256: 27 identical and 25 different; the later 60-entry research backup adds eight entries. Use the later cumulative version for the latest state and do not sum identical rows from both archives.

The P3 replay deduplicates:
- Fixed factor rows by IST date and snapshot key.
- Market sweeps by date/start/end.
- Fixed recommendation events by date and recommendation ID.
- Working Range events by date/symbol/confirmation timestamp.
- Repeated candidate outcomes by event identity and matched horizon.

The replay assigns a sample to a horizon only when the sweep starts after the entry reference, uses same-session samples, requires ≥85% market-path coverage and a sample within three minutes before the horizon. Sparse LTP cannot prove intrabar ordering.

## Dec 11 evidence files and counts

- system_audit.jsonl: 92,653 rows.
- fixed_factor_snapshots.jsonl: 3,811 rows; 55,138,425 exported bytes; SHA-256 585b43f22218ad49db6fbdae71de3da35e16ffbdde3cafe0fcc33fc1821650df; queue barrier complete, 0 dropped tasks and no unterminated source files in this export.
- fixed_scan_observations.json: 3,793 observations across 172 scan timestamps.
- fixed_market_path.jsonl: 174 full-market sweep records.
- research_outcome_chronology.jsonl: 4,045 rows tracking 44 Fixed recommendation events.
- working_range_recommendations_v9021.json: 3,811 evaluations, 144 qualifying observations, 3,667 rejections, 14 first qualifications, 11 confirmations; only 600 recent rejection observations retained.
- fixed_5m_shadow_pairs.json: one pair; fixed_5m_shadow_comparison_summary.json records zero forward observations.
- Five research SQLite databases in the full backup had zero business rows. The ZIP was staged/checksum-verified, but the research-data manifest reports partial/empty research data.

## Privacy and publication

Raw system_audit.jsonl, full preference snapshots and raw research-backup archives remain outside this public repository. They contain account-level operational details. Public artifacts contain aggregate counts, sanitized 429 records, event-level research samples without account IDs and source archive hashes. Never add API keys, passwords, TOTP seeds, signing keys, account identifiers, real order IDs or raw account/position exports.
