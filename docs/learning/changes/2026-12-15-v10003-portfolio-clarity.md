# Phayra v10.0.3 — Portfolio clarity TEST

## Scope
Owner feedback from actual phone screenshot: too many visible buttons on Portfolio. Screenshot showed ten always-visible status/strategy filter chips (ALL, PROFIT, LOSS, FLAT, UNKNOWN, UP, DOWN, TRAIL, WAIT, BLOCKED) in three rows, in addition to the app's standard top and bottom navigation.

## Change
Replace ten always-visible filter chips with one outlined "Filter · [selection]" button and a popup menu. All ten existing filter values and the original row-selection predicate are preserved exactly. The selected filter remains visible and state is saveable. No filtering capability removed. New UI test verifies menu starts closed, one control is shown, selection changes to Profit.

## Not changed
No Settings changes, no top or bottom navigation changes, no portfolio calculations, no holdings refresh behavior, no broker endpoints, no Fixed/Forecast/Working Range logic, no Alpha/Beta auth or trading authority. No portfolio data or labels are removed. Existing holding details remain expandable.

## Validation
Exact source-lock overlay compares against v10.0.2 head b17d0ac14238deebd3648a8f214f282f37297d93. Only PortfolioIntelligenceScreen, the existing isolated Android smoke test file, and build version/package metadata are approved source paths. Existing 737 unit tests and all prior locks rerun. Emulator UI test remains subject to Android test dependency resolution; previous run failed before tests began due Maven Central HTTP 429 for Hamcrest and kotlinx-coroutines-test.

## CI
A pull-request validation workflow is also installed on the v10.0.2 base branch so this cumulative UI change is built and tested against the PR head, not an earlier branch snapshot.

## Release status
v10.0.3 TEST APK only after CI build, test and signature checks. This is a focused visual decluttering improvement; not a new strategy or a production certification.
