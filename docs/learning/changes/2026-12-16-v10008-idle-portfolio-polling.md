# v10.0.8 — Idle external portfolio polling and truthful audit labels

Date: 2026-12-16  
Release class: isolated TEST package; not production-approved.

## Why this change

The latest 2026-12-16 diagnostics export contains 2,743 actual Alpha wire requests. The read-only portfolio endpoints each account for 114 requests:

- `/v1/holdings/user`: 114
- `/v1/positions/user`: 114
- `/v1/order-advance/list`: 114

The median spacing between calls to each endpoint was approximately 47.6 seconds. The same export contains 83 `VERIFIED_EMPTY_BROKER_POLL_SKIPPED` audit events, but every one of those records explicitly says the broker inventory/GTT snapshots were **not** verified empty and external broker inventory may be non-empty. The event name was therefore misleading.

## Runtime change

When all of the following are true:

- there are no app-owned or unresolved CNC rows,
- there is no pending entry,
- there is no critical trade in flight,
- the portfolio monitor has fresh inventory and active-GTT snapshots,

the read-only idle external-inventory recheck interval is increased from 45 seconds to 120 seconds.

The audit event now distinguishes:
- `VERIFIED_EMPTY_BROKER_POLL_SKIPPED` when inventory and active GTTs are actually verified empty;
- `EXTERNAL_IDLE_BROKER_POLL_SKIPPED_V10008` when external/manual inventory or GTTs may exist.

## Safety invariants preserved

This change does **not** slow the app-owned holding protection path. App-owned/unresolved rows, pending entries and critical trades do not enter the idle skip path. Every BUY now forces fresh Alpha holdings/positions reads **and** a complete active-GTT list read. An active GTT for the same symbol blocks the BUY; an unavailable or incomplete active-GTT list also prevents order submission. The new `BuyGttConflictPolicyTest` verifies case-insensitive same-symbol blocking and fail-closed blank-symbol handling. Existing app-owned GTT creation, modification, verification and SELL protection paths are unchanged. BUY/SELL, child SELL, GTT creation/modification/reconciliation, stop-loss, trail-arm, ratchet and watchdog thresholds are otherwise unchanged.

The 120-second interval applies only to idle read-only external inventory/GTT observation. It is not a trading-signal or profitability change.

## Frozen areas

No changes to:
- Fixed 40-factor scoring or 15-minute production inputs;
- PRIMARY/SECONDARY confirmation or publication rules;
- Fixed target or entry/BUY thresholds;
- Forecast (remains frozen);
- SELL, GTT or trailing thresholds;
- Alpha-only execution authority or Beta read-only policy.

## Validation

- Updated `IdleBrokerPollingPolicyTest` verifies the 120-second boundary and confirms that app-owned rows, pending entries and critical trades cannot use the skip path.
- CI must pass the complete Android unit suite, frozen Fixed source lock, governance verification, APK identity/signature checks and emulator smoke test.
- Device/broker acceptance remains open. Next-session logs must confirm the new audit label and the expected lower idle inventory read frequency without changing app-owned protection cadence.

## Installation warning

This is a separate side-by-side TEST package. Keep AutoBuy OFF. Do not run two authenticated trading-engine packages at the same time. Verify current Groww positions and protective GTTs before changing installed packages. This APK is not a production release and does not guarantee positive trading results.
