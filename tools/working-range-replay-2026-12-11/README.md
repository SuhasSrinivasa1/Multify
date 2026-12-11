# Phayra P3 — Working Range replay, 2026-12-11

Research-only; no order, no broker connection, no modification of either production strategy. Python 3.10+ standard library only.

Run from this directory:
- python replay.py /path/to/Phayra-2026-12-11-daily-diagnostics.zip /path/to/Phayra-2026-12-11-research-backup.zip --out results.json --cost 0.30
- python -m unittest -v test_replay.py

Pass cumulative archives in chronological order. Deduplicate factor rows by IST date/snapshot key, market sweeps by date/start/end, Fixed by date/recommendation ID and Working Range by date/symbol/confirmation timestamp. Later exports replace evolving rows. The baseline replay exactly reproduces 144 passing observations and 11 confirmation symbols/prices. The confirmation proxy is the matched client quote-response time (milliseconds different from app confirmation). Full sweeps require 85% price coverage; sample start must be later than entry, observation is conservatively assigned to sweep completion. Horizons use only samples from the same session and require a sample within three minutes before the horizon; otherwise censored. Sparse sweeps cannot certify intrabar order or price fills. Source-specific Working Range candidate tracker may see quotes missed by broad sweeps, and vice versa. CROMPTON and SGRL exemplify this distinction. Do not overwrite broker or tracker state from this replay.

Simulated returns assume threshold fills, or final sampled price for unresolved mature horizons. Default round-trip charge/slippage assumption 0.30 percentage points is a sensitivity parameter, not Groww's actual fee. mean_net_sampled_stop uses first observed adverse crossing price for stops instead of ideal threshold (stress case). wr_entry_slippage_10bps increases entry reference 10 bps, additional to the default 0.30% cost. No actual execution, no capital/correlation constraints, no claim of live profitability. Same-session fixed transfer uses Working Range's -1% stop and equal 60-minute horizons after actual Fixed notification. fixed_original_stop_summary is an alternate -2% threshold experiment, not Fixed trailing replay.

The variants are in-sample exploratory hypotheses. Stabilization requires RSI >=65, RVOL 1–5, positive/flat RSI slope, completed 15m range <=2 ATR, and remaining baseline gates; it does NOT prove a prior spike occurred. One day, two overlapping exports, no opening coverage. Earlier project reports are historical evidence, not raw replay inputs. No live threshold promotion.

Files: results.json full replay including variant events; variant-comparison.csv horizons and outcomes; working-range-events.csv matched confirmation provenance and full-session classification; fixed-to-working-range.csv Fixed-to-WR gate analysis; test_replay.py deterministic tests. The script produces JSON; CSV files are derived views of the supplied result.

Raw input archives are intentionally not committed to this public repository. Their SHA-256 hashes and dedup details are recorded in docs/learning/SOURCE_INVENTORY.md.
