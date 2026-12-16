# Phayra Intelligence — 2026.12.16-intelligence.3

**Research-only release. No live orders or persistent broker login.** Extends the consolidated historical workstation; preserves all previous private evidence, source pins and the original benchmark dashboard. Existing Fixed and Forecast logic is not modified. No source files from the Android tree are changed. This is not a complete autonomous trading system.

## Install and use

Python 3.10+ is required. Stop any older Phayra foreground process (Ctrl-C) or remove the older service before starting. Extract ZIP, enter `Phayra-Alpha`, run `bash install-intelligence.command --watch-github`. Open http://127.0.0.1:8765. The app binds only to loopback and generates a unique password on first start. Username `admin`. Retrieve it with `cat "$HOME/Library/Application Support/PhayraConsolidated/website-password.txt"`. Keep that file private (mode 0600); never paste credentials into GitHub, LLM prompts, or chat. Local Basic authentication is not a secure internet-facing deployment. No remote access is configured. `/baseline` preserves the original benchmark UI and `/api/intelligence` returns research JSON with authentication. No browser data entry or broker actions are implemented.

The existing `~/Library/Application Support/PhayraConsolidated` folder is reused. Native ZIPs go into `inbox/`; historical reference ZIP goes into `reference/`; `replay/` accepts actual 5-minute candles.csv and signals.csv (see prior README). Both SQLite evidence databases and daily backups stay local. Keep an encrypted external backup. `--once` imports and produces reports without starting the server. Foreground installer runs all unit tests. Old `install.command` remains for the baseline app; use `install-intelligence.command` for this release.

## Enable optional online and local-model features

- `--news` enables a five-minute poll of the NSE corporate-announcement RSS feed (`https://archives.nseindia.com/content/RSS/Online_announcements.xml`). Official RSS information: https://www.nseindia.in/static/rss-feed . Access can fail; no bypass. Headline keywords are tentative categories; source and publication/receipt timestamps are stored separately. No symbol inference, event materiality or trading signal is invented. Actual feed availability has not been tested on the Mac.
- `--ollama-model MODEL_NAME` enables hourly role-based local hypothesis generation (14 roles in one prompt, **not 14 independently executing agents**). Install Ollama, start it and pull a hardware-compatible model first. No LLM tool access, shell execution or broker authority. Hypotheses are timestamped and retained locally; the model receives categorized aggregate evidence and the latest ten prior lessons, not raw headlines or account details. Output may be wrong; no automatic promotion.
- `--knowledge-repo SuhasSrinivasa1/Phayra-Knowledge` enables hourly synchronization to the designated **public** repository. Run `gh auth login` locally. Only a rebuilt, allowlisted aggregate payload is uploaded: counts, coarse context and time-slot cohorts of at least five observations, and controlled research tags. No symbols, dates, raw IDs, logs, credentials, study returns, arbitrary strings or LLM outputs. Small cohorts are suppressed, but overall aggregate counts are intentionally public. Remote records are validated against the same allowlist and content hash before being imported as descriptive research. At most ten new remote records per cycle, first 1000 directory entries only. Public sync is mocked-tested, not verified against your Mac's login.
- `--auth-daily` performs one Alpha authentication check per IST weekday at or after 08:30, with a persisted day marker and no automatic retries. A successful explicit manual check after 08:30 also suppresses the automatic attempt that day. Groww still requires daily approval. Access tokens are discarded: no live market session, quotes or orders are created.

Example: `bash install-intelligence.command --watch-github --news --knowledge-repo SuhasSrinivasa1/Phayra-Knowledge --ollama-model YOUR_INSTALLED_MODEL`.

To start at login, first run foreground installer successfully, stop it with Ctrl-C, then run `python3 service-intelligence.py install --news --knowledge-repo SuhasSrinivasa1/Phayra-Knowledge --ollama-model YOUR_INSTALLED_MODEL`. Omit flags for services not configured. Status: `python3 service-intelligence.py status`. Remove: `python3 service-intelligence.py uninstall` (data retained). Per-user launchd service requires logged-in user, Mac awake, network available and local credential/model services functioning. Not tested on physical macOS. Do not move the installed directory while service is registered.

## Reasoning and evidence contract

- Fixed: native recorded explanation preserved, exact version, native recommendation ID and revision; nearest earlier same-symbol/version/day shadow snapshot per interval and earliest such observation are recorded. Price drift and elapsed time are **not** first PRIMARY, exchange tick age, fill slippage, or proof of root cause. No use of later factor rows. MFE/MAE are sampled extrema, no first-touch or realized P&L claims. Recorded market-regime label is not a new live classifier.
- Working Range: original candidate envelope and overlapping rule rejections from historical snapshots. No independent live scanner, two-observation confirmation or exit execution. Keep separate from Fixed.
- Candle: three explicit exploratory OHLC shapes (bullish engulfing, hammer shape, shooting-star shape) on timestamped, completed adjacent bars, deduplication by version/symbol/interval/bar start. No claim of parity with the 74 original patterns, trend-context validation, predictive accuracy or outcome order. Shapes are not trade recommendations. Archived 5-minute factors are shadow only.
- News: archived news events and optional RSS; unknown direction/symbol for RSS unless independently established. No inferred positive/negative trade signal. FII/DII and company fundamentals do not have live data adapters. Official FII/DII reports are provisional and must be aligned to publication time: https://www.nseindia.in/reports/fii-dii/ .
- Imported matched studies: optionally supply `studies.jsonl` in the data directory. Each row is an external audited result, not generated evidence: `feature` (candle/working_range/news/institutional/fundamentals/entry_timing/api), `condition` (bull/bear/sideways/unknown), `pair_id`, `arm` (baseline/challenger), `day` (IST YYYY-MM-DD), `source_id`, `available_ms`, `decision_ms`, `horizon_min`, `net_pct` (after costs). Pairs must have same decision time, day, horizon; reject future information, conflicts and mismatched pairs. Mean net delta and independent days are descriptive, not independently validated; source identity, baseline construction and execution cost require external audit. Never automatically promote an imported result.
- Local ledger is append-only by content hash of the aggregate. It records changes in descriptive evidence, context-specific outcomes and paired study summaries; separate database retains local source revisions. Hourly LLM notes are saved individually. Retrieved aggregate records do not replace local evidence. Missing raw logs and later versions remain unresolved. No current market breadth feed or causal attribution engine.

## Remaining release gates

Full live strategy parity (Fixed A/B, original Working Range confirmation, 74 Candle patterns, Equity and frozen Forecast), live licensed market feed, point-in-time fundamental and institutional data, independent agent tools and missed-winner replay, actual automated software-development PR pipeline, fully matched horizon independent tests, paper ledger, broker reconciliation, single execution owner and real GTT protection all remain outstanding. Use Alpha as the sole account in any future implementation. No live execution, capital or stop change is authorized by this research release. Fixed remains −2%, original target, +0.55% arm/+0.50% initial trail/+0.75% next trigger followed by +0.10% increments; Working Range separate −1% source policy. Do not confuse unit tests or historical pattern counts with profitability. 90% is aspirational.


## v10.1.0 research automation additions

The consolidated TEST branch adds:
- A content-addressed evidence graph joining imported Fixed, Working Range, Candle, news, institutional, equity/fundamental, swing, outcome, execution and protection events by symbol/ISIN.
- Android diagnostic ZIP import for working_range_recommendations_v9021, candle_research_v1, research, forecasts, Univest, outcome chronology, 5m shadows, Fixed progression, daily shadow review and decision_evidence journal. Sensitive order/GTT/account identifiers are stripped. Client journal events are never labelled broker-confirmed.
- Exact unique issuer resolution against the official NSE symbol master. No fuzzy ticker guessing. Unresolved and ambiguous headlines remain unresolved.
- Separate publication, receipt, availability and decision timestamps. A headline received after a recommendation is never treated as pre-decision information.
- NSE announcements, NSE financial-results and BSE announcement feed polling; sentiment labels are keyword evidence only, not trading instructions.
- A repeatable local Ollama benchmark over the same structured evidence/abstention test cases for every installed model.
- Historical benchmark corpus retrieval (Master Learnings, Benchmarks, No-Repeat Register, Decision Register, Release Gate and governance references) injected into LLM research prompts with source paths and SHA-256 identities.
- A constrained engineering agent that processes only GitHub issues labelled phayra-agent, generates new files only in desktop/consolidated or dated learning changes, runs fixed tests and opens DRAFT PRs. It cannot modify existing application code or tests. No auto-merge or deployment.
- A gated LoRA candidate-training path. It requires verified historical training rows, at least 100 records across 20 independent days, PHAYRA_ENABLE_LORA=1, a local base model and a compatible CUDA or Apple MPS accelerator. Candidate weights are never promoted automatically.

### Local setup

Install Ollama and pull one or more compatible local models. Authenticate GitHub CLI with repository write permission (gh auth login) if you want draft PR creation. Create a narrowly scoped issue and apply the phayra-agent label to request an engineering cycle.

The default foreground installer starts news collection, LLM benchmarking, local-model discovery, labelled-issue engineering and gated fine-tune preparation. If no model, GPU, verified dataset, GitHub authentication or labelled issue exists, the corresponding service reports WAITING rather than fabricating success.

### Android and broker boundary

The Android TEST APK retains the existing AutoBuy toggle, Alpha order authority, broker reconciliation and daily TOTP policy. No new order endpoint or automatic toggle activation is introduced by this research integration. Existing broker acceptance issues remain open until broker-confirmed tests are completed. The desktop engineering agent is not permitted to edit Android trading execution, Fixed, Forecast, AutoBuy, SELL, GTT, settings or credential code.
