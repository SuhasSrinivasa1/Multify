# Phayra autonomous engineering and model governance

The desktop package implements a constrained local engineering loop, a repeatable Ollama benchmark, a point-in-time evidence graph, historical benchmark-corpus retrieval in LLM prompts and an optional LoRA candidate trainer.

## Autonomous PR agent
Only open GitHub issues labelled phayra-agent are considered. A local Ollama model generates a unified diff in an isolated worktree. The path allowlist is new files only under desktop/consolidated and docs/learning/changes. Existing files, tests, governance, strategy-lock, release gates, Android code and broker code cannot be modified by the agent. Existing tests, governance, strategy-lock, Android production code, Fixed, Forecast, broker, AutoBuy, SELL, GTT, Settings and credentials are protected. Fixed tests run before a branch is pushed and a DRAFT pull request is opened. The agent never merges or deploys.

## Model benchmarking
Every locally installed Ollama model receives the same evidence and abstention cases. The deterministic evaluator checks output schema, known evidence IDs, point-in-time availability, sample bounds, independent-day bounds and trade-authority prohibition. Model scores are comparative diagnostics; automatic promotion is disabled.

## Fine-tuning
Only VERIFIED matured examples with source IDs, no lookahead, at least 100 rows and 20 independent days can enter the training dataset. LoRA requires PHAYRA_ENABLE_LORA=1, a local base model and compatible CUDA or Apple MPS hardware. Candidate weights are not promoted automatically.

## Evidence graph
Android diagnostic ZIPs can be imported from the local inbox; the importer maps Working Range, Candle, Equity/fundamental reports, latest-per-symbol EOD/PE/large-watch/adaptive-low SQLite research, named bulk/block/promoter institutional disclosures, Forecast, Univest, outcomes, execution/protection and Fixed chronology, and strips order/GTT/account identifiers. Issuer resolution uses an exact unique symbol or company-name match against the official NSE symbol master. Publication, receipt, availability and decision times are distinct. Unknown and ambiguous events remain unresolved. News keyword sentiment is not truth. Institutional disclosures are not complete FII/DII flows; EOD valuation is not a full live financial-statement feed.

## Trading boundary
No desktop feature can authorize orders. Android Fixed, Forecast, AutoBuy, broker execution, SELL, GTT, credentials and Settings are outside the autonomous agent's allowlist. CI never sends broker orders. The existing daily Android TOTP flow remains separate.
