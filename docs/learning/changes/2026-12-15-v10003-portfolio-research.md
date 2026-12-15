# Phayra v10.0.3 — Portfolio Research v2 TEST

## 1. Scope and prior benchmark
Owner requested completing the Portfolio research gaps and compact UI after v10.0.2. Prior signed build: 737 unit regression tests, 359 locked runtime files; emulator blocked by Maven Central HTTP 429. No independent matched portfolio trading dataset or actual broker fills available for new model; v1 records retained in original preference keys, v2 starts prospective paper cycles without replay of earlier milestones.

## 2. Portfolio research changes
Separate up/down stage cursors, original-reference +5/10/15% and −10/20/30% levels; +10/15% upward levels are new research assumptions, not evidence-based production changes. Require existing daily trend/support and recent sampled recovery gates. One hypothetical addition per eligible new sample, no same-sample buy and sell, gap skips crossed stages, quantity bounded by paper budget, weighted paper average recalculated, profit milestone resets above already observed price. Budget zero means no paper additions. Shared cap = 3 × configured step budget for current holdings' paper cycles; stable symbol-order allocation, includes 0.5% estimated reserve, no cash authority, not a verified account-wide exposure limit. Actual holdings never modified.

## 3. Protection
Keep +20% original-reference arm, peak-minus-5/8/10 original-reference points. First two protective paper stages use 33% remaining (at least one if shares remain); final stage closes residual paper shares. Block paper additions once protection arms; explicit new shadow assumption. Actual quantity/average changes freeze simulation; user-confirmed reconciliation needs fresh market/inventory and archives previous paper cycle, preserves accumulated paper addition cost, no inferred actual fill. Existing live broker protection unchanged.

## 4. UI/data
Ten chips replaced with two independently composable dropdowns. Compact holdings show average, marked price, return, shares, proposed paper action, next profit/protection and addition zones; detailed methodology and budget collapsed. Managed positions remain distinct. Marked subtotal labels partial coverage and mixed timestamps. Local stored EOD close fallback even when daily OHLC is incomplete; previous sampled price last resort, no synthetic EOD close, no using stale marks for decisions. Still dependent on existing shared fresh market sweeps and inventory; if no cached data, unavailable is explicit. No additional API requests.

## 5. Validation and frozen scope
New deterministic tests: gap skips, duplicate suppression, weighted average, budget, final residual exit, protection and holding change blocks. Original Fixed canonical region, 40 factors, Settings, Forecast, Working Range, production trailing and Alpha/Beta morning auth unchanged. Exact source lock overlay. Real OHLC, RVOL, relative strength, fundamentals, liquidity, corporate action adjustments and matched longitudinal portfolio performance still unverified; no live portfolio order automation. No claim of increased accuracy or profits.

## 6. Acceptance
Full unit regression, build identity/signature and emulator test attempt. Compare prospective paper cohort against v1 on same holdings and horizon, sampled execution costs, MFE/MAE, missed prices, drawdown and capital allocation. Physical device, automatic auth and live order safety acceptance separate. Research-only changes must not enroll external holdings or place orders.

## 7. Installation
Separate debug TEST package; backup research, stop old engine before credentials, verify broker positions/protection, AutoBuy OFF during acceptance. Do not assume private preferences or research journals transfer between packages. Keep previous signed version for rollback.

## 8. Release
Source committed; CI result and APK artifact separate. No production certification.
