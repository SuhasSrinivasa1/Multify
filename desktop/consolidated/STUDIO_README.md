# Phayra Intelligence Studio — v10.1.0 TEST

This is the local research workstation shipped alongside the separate Android trading app. It does not submit Groww orders.

Read START_HERE.txt for the current installation instructions. The desktop package includes:
- Evidence graph and exact symbol/ISIN point-in-time joins.
- NSE/BSE news polling and keyword-only sentiment classification.
- Android diagnostic ZIP import for Fixed, Working Range, Candle, Forecast, Univest, outcome, execution/protection, EOD/PE and named institutional disclosures.
- Historical benchmark corpus in LLM prompts.
- Local Ollama benchmarking and constrained draft-PR engineering.
- Optional verified-data LoRA candidate training.

The desktop does not provide a real-time mobile event stream. Android diagnostic ZIPs must be copied to the local inbox. Named institutional disclosures are not full FII/DII aggregate flows; EOD/PE imports are not a full live financial-statement feed. The evidence graph is research-only.

The Android APK preserves Fixed/Forecast and existing user-controlled AutoBuy. Broker acceptance issues remain open; keep AutoBuy OFF until G-001 through G-005 are broker-confirmed.
