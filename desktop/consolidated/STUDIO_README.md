# Phayra Intelligence Studio

Apple-inspired, native-feeling research workstation, built as a local website with a system-aware light/dark theme. This is a UI and navigation release of the preceding Workstation package, not a new strategy or live trading release. It does not connect to a live Groww scanner or submit orders.

## Install / upgrade

Stop the existing foreground application using Control-C. If installed as a login service, run `python3 service-intelligence.py uninstall` in the old installation folder first. Keep the permanent data directory intact. Extract `Phayra-Alpha-Mac.zip` into Downloads and run:

```bash
cd ~/Downloads/Phayra-Alpha
bash install-intelligence.command --watch-github --news
```

Open http://127.0.0.1:8765/. Username `admin`. The existing password is reused; retrieve it only on your own Mac with `cat "$HOME/Library/Application Support/PhayraConsolidated/website-password.txt"`. No Apple Keychain is required. Existing evidence, learning, local Groww configuration, and backup files are not removed. Optional model and public GitHub flags remain supported; use your existing values with the installer (see WORKSTATION_README.md and INTELLIGENCE_README.md). If you use the login service, reinstall it from the new directory after the foreground version works.

## Screen map

Workspace: Overview (readiness and observed outcomes), Fixed (seven IST slots, search and stock rationale), Working Range (rules, matches and rejection reasons), Candle research (three exploratory shape detectors), Forecast (frozen reference, not running).

Intelligence: News (category and keyword filters, timestamp and source), Equity (imported matched fundamental studies), FII/DII (imported matched institutional studies), Learning (model hypotheses and structured permanent lessons, with raw detail on demand).

Administration: Benchmarks (version registry and source provenance), System & access (credential configuration status, services, scan profiles, API and 429 diagnostics), Guide & coverage (feature map, metric glossary and data location).

All data is rendered locally, with no external assets or JavaScript. Use the Refresh button to see new background results. Automatic full-page reload has been removed deliberately so reading and expanded stock details are not interrupted; evidence collection, backups and configured research jobs retain their prior schedules. The site follows the Mac's system appearance. Search and filter are read-only GET requests. The older /baseline remains available. Data and credential permissions are unchanged. No new GitHub or system permissions are granted.

## Verification and limits

13 Python regression tests passed. In the Linux test environment, all 12 authenticated HTTP routes returned 200; unauthenticated access returned 401; filters and empty states were checked with the recovered archive (12 Fixed records, 32 Range matches, 206 candle shape occurrences, 103 news records). Authenticated HTML was rendered in Chromium at 1440 and 390 pixel widths, with light/dark themes and native disclosure checked. Direct browser navigation to the local test server is blocked by this environment's browser policy, so HTTP and browser rendering were checked separately. Actual Safari on a physical Mac, live external integrations and launchd are not independently tested here. The new UI code is included in this ZIP; it is not pushed to the GitHub branch in this release. The prior committed strategy/research source remains the baseline. No live strategy, scoring or protection rule has changed.
