# Regression dataset and replay protocol

The public repository has sanitized Dec 11 aggregates, 57 variant/horizon rows, 11 WR events and deterministic replay source under tools/working-range-replay-2026-12-11. Raw account-level inputs remain private; archive checksums are in ../SOURCE_INVENTORY.md. The original two cumulative exports are one independent day, not two.

New fixtures/replay-cases.json is explicitly synthetic, not a market benchmark. It exercises target first, stop first even if target later, exclusion of sweeps started before entry, incomplete maturity and after-close censoring. The governance verifier executes the existing locked Python replay against the fixture, with a 0.30 percentage-point assumed cost. Expected results are fixed; a failure is not a reason to rewrite expected values.

For real market tests retain exact input archive hashes, parser/version, symbol/day/event IDs, actual publication and confirmation clocks, full eligible and rejected population, independently sampled path, explicit same-session horizon, missing/coverage information, cost and slippage. Deduplicate cumulative exports; retain alternative anchors separately. Do not compare scan-start and notification-anchor cohorts as equivalent. Keep realized P&L distinct.

Required future fixture families (not all implemented by this docs PR): stale quote; missing/null acknowledgement; partial fill; failed GTT; child SELL; insufficient shares; concurrent cash reservations; 429 recovery; DB schema upgrades; backup round-trip; Daily Top Five as-of lock and no lookahead. Existing Android tests remain the source for current mock coverage; live broker acceptance is separate.
