# v9.0.87 Manual Trade and Portfolio TEST

Release source base 67dd7cc00d46f349e5734aa9951ae3e917aa29e4; delivery overlay f4e38e65d5ce6bf7368768a33b60192764ef4c58.

Includes v9.0.86 Candle historical cache, Working Range evidence corrections, the Portfolio UI correction and new manual MIS +0.60% gross price targets for new verified fills in either direction. Prior open positions are not migrated to new targets. Manual target uses app-side monitor and reconciled market exit, not broker OCO. Existing broker stop and trailing logic remain. Frozen strategies and scanner permissions are not changed. Actual broker limits and mandatory reconciliation remain enforced.

Benchmark baseline v9.0.86: 724 passing JVM Android tests, CI run 49565965911. New regression target: existing suite plus ManualMisTargetPolicyTest. Live market, device performance, broker exit latency and net returns remain unmeasured. No claim of 1% improvement based solely on test count. Separate test package: verify flat or reconcile existing broker positions and stops, backup data, never run two engines, keep AutoBuy OFF initially. Real manual orders remain possible only through authenticated existing guards.
