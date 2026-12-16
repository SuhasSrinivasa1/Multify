# Phayra v10.1.0 — Research Automation TEST

This package contains the local Phayra research workstation under \`desktop/consolidated/\` and the sanitized historical learning/benchmark corpus under \`docs/learning/\`. Extract the complete ZIP; do not extract only the desktop subfolder if you want benchmark-grounded LLM prompts.

**This is a research and engineering TEST release, not production approval for automated trading.** The Android APK is a separate side-by-side TEST package. The desktop workstation does not submit Groww orders.

## Included capabilities

- Local authenticated research website on \`127.0.0.1:8765\`.
- Live polling of configured official NSE announcements, NSE financial-results and BSE announcement feeds.
- Exact issuer resolution using the NSE symbol master; unresolved or ambiguous names remain unresolved.
- Point-in-time evidence graph joining Fixed, Working Range, Candle, Forecast, Univest, news, outcomes, execution/protection observations and equity/institutional research by symbol/ISIN.
- Import of private Android diagnostic ZIPs, including Working Range/Candle/Fixed JSON and JSONL, outcomes, portable EOD/PE/large-watch/adaptive-low SQLite databases and named bulk/block/promoter disclosure preferences.
- Historical benchmark and no-repeat corpus supplied to local LLM research prompts with file paths and SHA-256 provenance.
- Same-case local Ollama model benchmarking and best-model selection for research.
- Constrained autonomous engineering: labelled GitHub issues, new-file-only code generation, regression checks and draft PR creation.
- Optional LoRA candidate training with CUDA/Apple MPS support and strict verified-data gates.

## Install

1. Stop any older Phayra desktop foreground process with Control-C. If an older login service is installed, uninstall it from its original directory first.
2. Extract the entire \`Phayra-Desktop-v10.1.0.zip\` to a stable folder.
3. In Terminal, enter \`desktop/consolidated\` and run:

   \`\`\`bash
   bash install-intelligence.command
   \`\`\`

4. The installer runs the regression suite and starts the foreground local workstation. Open \`http://127.0.0.1:8765/\`. Username is \`admin\`; the local password is retained in the existing Phayra data directory or generated on first start.
5. To install the optional per-user background login service, stop the foreground process first, then run \`python3 service-intelligence.py install\`. Check with \`python3 service-intelligence.py status\`; uninstall with \`python3 service-intelligence.py uninstall\`.

All private data remains under \`~/Library/Application Support/PhayraConsolidated\`. Do not delete this folder during upgrade.

## Enable the autonomous developer

Install Ollama and pull at least one compatible model. Authenticate GitHub CLI with repository write permission using \`gh auth login\`. Create the \`phayra-agent\` label in \`SuhasSrinivasa1/Multify\`:

\`\`\`bash
gh label create phayra-agent --color 1D76DB --description "Approved Phayra engineering task"
\`\`\`

Apply that label only to issues approved for the agent. It creates new files in its allowlist and opens DRAFT PRs; it cannot modify existing Android/trading files, merge or deploy.

The default installer enables GitHub monitoring, news collection, model benchmarking, autonomous engineering and gated fine-tune preparation. Missing Ollama, GitHub authentication, labels or training data result in WAITING status rather than fabricated success.

LoRA training requires \`PHAYRA_ENABLE_LORA=1\`, a local Hugging Face base model, at least 100 verified examples across 20 independent days, and CUDA or Apple MPS. Candidate weights are never promoted automatically.

## Import Android evidence

Copy a private Android diagnostic ZIP into:

\`\`\`
~/Library/Application Support/PhayraConsolidated/inbox/
\`\`\`

The workstation imports the research streams and latest-per-symbol portable EOD/PE/large-watch/adaptive-low data. It strips order/GTT/account identifiers. App logs are not broker-confirmed facts. This is periodic diagnostic import, not a live mobile streaming connection. Never commit raw ZIPs or account data to public GitHub.

## Important boundaries and open gates

- Android Fixed/Forecast strategy logic, production scoring, confirmation, target, SELL/trailing thresholds and AutoBuy toggle are preserved.
- The Android TEST APK retains the existing user-controlled AutoBuy toggle and daily TOTP flow. Stop the old authenticated Android engine before starting the new one; never run two authenticated trading engines simultaneously.
- Android daily TOTP is scheduled through WorkManager for weekday morning startup (08:45 IST) and checked within the 06:10–09:00 IST policy window. Android may defer work if force-stopped, background-restricted or offline; failed authentication requires manual recovery. The desktop \`--auth-daily\` option is a separate API-key checksum check, not Android TOTP.
- Named bulk/block/promoter disclosures are not complete FII/DII aggregate net flows. EOD/PE data is not a full live financial-statement feed.
- Diagnostic ZIP transfer from Android to desktop is user-mediated; no automatic file handoff is claimed.
- Broker acceptance issues G-001 through G-005 remain open. Do not enable AutoBuy until fresh quote/cash reservation, ambiguous order reconciliation, GTT/child SELL, unprotected holding, overnight recovery and RMS failure paths are broker-confirmed.
- The desktop evidence graph is research-only. News sentiment and evidence joins never create an automatic BUY.

See \`INTELLIGENCE_README.md\`, \`AUTONOMY_POLICY.md\`, and the bundled \`docs/learning/RELEASE_GATE.md\` for details.
