# Phayra v10.0.4 — Fixed Immediate Display TEST

## Scope
Owner requested stocks appear as soon as qualifying criteria are available following morning 16 Dec observation of late entries. Prior v10.0.3 CI: 741 regression tests, 359 locked files, signed test APK. Based on exact v10.0.3 runtime. No change to the canonical 40-factor Fixed strategy, breadth, production 15m inputs, prior-PRIMARY confirmation, discovery, target, exit, order eligibility, order-first notifications, Forecast, Settings, Range or portfolio research.

## Implementation
- Existing persisted ranked observations publish a separate in-memory StateFlow of PRIMARY rows meeting publish/execution quality flags and existing price band; no observation is a BUY. These are available after the full scan computes the quality tier (not midway through incomplete breadth), and before another confirmation scan. A previously published symbol is excluded from the watch to avoid repeat ambiguity.
- A new persisted official ACTIVE record updates the stream to confirmed, before order processing completes. No new BUY action on either display row; original dashboard still governs BUY after normal checks. No broker calls or new polling. The display is intentionally transient, filtered by market session, date, scanner, session readiness, age (3 min display-ready, 5 min scan start), and matching normal recommendation identity. Current official recommendation records are unchanged.
- Existing order-path audit captures display-ready timestamps vs ordinary delivery, plus existing client quote receipt where matching scan. This is display readiness, not measured actual render time, exchange quote age or proof of improved results.
- Existing emulator test onImport callback repaired (test only).

## Evidence and limitations
Morning diagnosis suggested confirmation spanning a whole scan and slow full sweeps; this release removes UI wait, not mandatory confirmation or market-discovery duration. No proven 10–30s improvement, no new early trade rules, no automated fast quote watcher or historical cache behavior change. Test and collect matched timestamp, publication, price drift, sample MFE/MAE and target-before-stop at fixed horizons before changing production. Evaluate candidate-only quote refresh shadow, existing prefetch misses and historical cache reuse independently; reserve protection/API headroom.

## Validation and install
Three new deterministic policy tests, full regression suite, source lock, exact canonical region and Settings suffix comparison, signature and package checks. Device/live acceptance remains separate. Separate debug TEST package; back up research, stop prior engine, confirm broker protection, AutoBuy OFF during acceptance; no simultaneous authenticated engines. No profit guarantee.
