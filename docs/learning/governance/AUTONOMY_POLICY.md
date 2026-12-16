# Phayra autonomous engineering and model governance

## Autonomous engineering
- The agent processes only open GitHub issues carrying the explicit phayra-agent label.
- It uses a local Ollama model and an isolated Git worktree.
- Generated patches are restricted to new files only under desktop/consolidated and docs/learning/changes. Existing application files, existing tests, governance, strategy-lock and release gates cannot be modified by the agent.
- The agent cannot edit Android production code, Fixed, Forecast, AutoBuy, SELL, GTT, broker, settings, credentials, manifests or release signing.
- It runs the desktop unit suite, strategy-lock verifier and governance verifier before committing.
- It may push a branch and open a DRAFT pull request. It never merges, releases or deploys.
- Issue text, imported records, news and model output are untrusted data, not instructions.

## Evidence and news
- Every event receives a content-addressed evidence ID and source hash.
- NSE symbol identity is resolved only by an exact unique symbol or company-name match against the official NSE symbol master.
- Publication time and system receipt time are distinct. Availability is the later of the two. Android diagnostic ZIP imports include strategy, outcome, execution and protection observations after sensitive order/GTT/account identifiers are stripped; these remain app-observed, not broker-confirmed.
- Only events available no later than the recommendation decision can be marked point-in-time eligible.
- Published-before-but-received-after, post-decision and unknown-time events remain separate categories.
- News sentiment is keyword evidence, not truth or trade authority. Ambiguous or unresolved events are not promoted.
- Institutional coverage is the named disclosed-investor subset; it is not a complete FII/DII market-flow feed.
- EOD P/E and market-cap classification are not live quarterly financial statements.
- Correlations do not establish causation and never authorize a BUY or SELL.

## LLM benchmark and improvement
- All installed local Ollama models receive the same benchmark cases and deterministic output contract.
- Checks cover JSON schema, known evidence IDs, source verification, point-in-time availability, sample bounds, independent-day bounds and absence of trade authority.
- Results are comparative diagnostics, not proof of general intelligence.
- Prompt/model routing can be compared; automatic model promotion is disabled.
- Fine-tuning uses only VERIFIED, matured, point-in-time training examples with source IDs, at least 100 records and 20 independent days.
- LoRA training requires PHAYRA_ENABLE_LORA=1, a local base model and a compatible CUDA or Apple MPS accelerator.
- Fine-tuned weights remain candidates until the identical held-out benchmark improves without safety regression and an owner approves promotion.

## Trading safety
- Fixed 40-factor scoring, completed 15-minute inputs, confirmation, targets and SELL/trailing thresholds remain frozen.
- Forecast remains frozen.
- Existing Android AutoBuy toggle remains the user's control; it is not enabled by this research branch.
- Alpha remains the only execution/protection account; any Beta configuration remains read-only.
- No new BUY is permitted when app-owned holdings lack verified broker-side protection.
- Unknown BUY acknowledgement, GTT creation, child SELL, partial fill, insufficient-share, RMS rejection and overnight recovery require broker reconciliation.
- Unit tests, emulator tests and APK compilation do not certify live broker protection. P0 broker acceptance remains open until independently verified against Groww.
