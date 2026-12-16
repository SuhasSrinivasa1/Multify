# Phayra Autonomous Mac — 0.1 evidence foundation

**Research-only development release, not a complete trading platform.** Based on the v10.0.9 Consolidated TEST commit `fb9a2e1df16212ecb72f1e9f276f71f76554cf0a`. Existing Android and backend files are not modified. No Groww credentials, live orders, GTT changes or automatic code deployment are implemented in this desktop package.

## Install on macOS

Requires Git and Python 3.10+ (install a current supported Python from https://www.python.org/downloads/macos/ if needed). In Terminal:

```bash
git clone --branch phayra-autonomous-mac --single-branch https://github.com/SuhasSrinivasa1/Multify.git PhayraMac
cd PhayraMac/desktop
bash start.command
```

Open http://127.0.0.1:8765. The startup script runs the tests first; it refuses to launch if they fail. Leave Terminal open, keep the Mac awake, and press Control-C to stop. Closing the browser does not stop the server. No broker login is required. For optional local model support, install Ollama separately, start it, pull a compatible model and pass its exact name: `bash start.command --ollama-model YOUR_MODEL`. The model sees only aggregate evidence and cannot run actions.

## Data and recovery

Copy native Android diagnostic ZIPs into `~/Library/Application Support/PhayraAutonomous/inbox/`. The service imports them every minute. SQLite database, verified daily backups and JSON reports are stored beside the inbox, outside the Git checkout. Copy this entire folder to encrypted backup storage with the app stopped. Exact ZIP hashes and exact native audit row hashes prevent duplicate import; recommendation revisions are stored separately from native version+ID identity. Cross-version event identity and real fills require further validation. Only allowlisted fields are retained; the original ZIPs may contain sensitive data, so never commit or publish them. No data is sent to GitHub or the optional external internet; GitHub polling observes remote refs only. Ollama receives aggregate evidence locally.

Use `python3 phayra.py --once` for one-shot offline import/report. To compare post-Fixed 5m timing on valid historical CSVs, the inherited repository tool is available:
```bash
python3 ../backend/app/adaptive_timeframe_replay.py --candles candles.csv --signals signals.csv --stop-pct 2
```
Run from desktop; see inherited script for CSV columns and limitations. This tool does not model live trailing GTTs. For automatic replay, place the two exact CSV files at `~/Library/Application Support/PhayraAutonomous/replay/candles.csv` and `signals.csv`. The periodic service invokes the pinned inherited tool only when file hashes change; results appear in the dashboard and reports folder.

## Architecture / acceptance gates

- Implemented: local loopback UI, SQLite evidence/revision ledger, exact deduplication, allowlisted diagnostics, periodic import, request/429 summaries, source blob hash integrity, daily SQLite backup, read-only Git ref watcher, optional local Ollama aggregate research notes, protection math regression checks.
- Inherited unchanged, not wired into the desktop runtime: Kotlin Fixed engine, Range, Candle, existing Android monitoring and broker code; Python timing replay and other backend tools.
- Required before any claim of full strategy parity: compile reusable JVM modules, compare complete identical inputs and outputs, all 40 factors, 15m inputs, publication/confirmation, target, repeat IDs; same for Range, Candle, Equity and institutional research.
- Required before paper/live trading: licensed point-in-time feed and market calendar, freshness, same-candidate replay with costs, first-touch censoring, paper order ledger, fault injection, single execution owner, broker authentication and reconciliation. No LLM may acquire broker credentials.
- Live release gate: verify applicable Groww/exchange permissions, Alpha-only orders, optional Beta read-only, cash/position caps, idempotent reconciliation, immediate verified GTT, stop-first vs target ordering, watchdog and restart recovery, explicit human approval for risk/strategy changes. Forecast frozen. Univest research only.
- Research objective: 90%+ is aspirational, never a guaranteed outcome. Track net realized return and risk, independent sessions, coverage and sample uncertainty. No performance claim from unit tests.
- Engineering autonomy: next gate is isolated patch/test/PR workflow with no production credentials, no automatic strategy promotion, and a rollback manifest. This version only observes remote Git refs and writes hypotheses.

## Service status

The default start script runs as a foreground Terminal process. On macOS, an optional per-user launchd service can run at login and restart on failure. First stop the foreground process, then run `python3 service.py install` from desktop. Use `python3 service.py status` or `python3 service.py uninstall` (does not erase data). Keep the Mac awake; no guarantee of continuous operation during sleep, logout or network loss. Real market streaming, automatic engineering patch agents, external news/FII/DII ingestion, full autonomous buy/sell, and strategy parity are outstanding. It is deliberately not labeled production-ready.

Tests: `cd desktop && python3 -m unittest -v test_phayra.py`. The source-lock test validates exact Git blob bytes of eight inherited engine files, not full strategy parity. The synthetic import fixture validates overlap handling, not real diagnostic schema completeness.
