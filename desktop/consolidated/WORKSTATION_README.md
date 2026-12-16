# Phayra Intelligence — Workstation v10.1.0 TEST

The workstation is a local, research-only desktop service. It is not the Android execution engine and cannot submit Groww orders.

Follow START_HERE.txt for install, foreground/background service, GitHub/Ollama setup and Android evidence import. Do not use older paths or commands from archived notes.

Current capabilities include exact symbol/ISIN evidence joins, point-in-time news correlation, diagnostic ZIP ingestion, EOD/PE and named institutional disclosure import, historical benchmark-grounded LLM reasoning, local model benchmarking, constrained code generation and draft PR creation.

Important limits:
- No automatic Android-to-desktop streaming; copy a private diagnostic ZIP into the local inbox.
- Named bulk/block/promoter disclosures are not complete FII/DII aggregate flows.
- EOD/PE imports are not a complete live financial-statement feed.
- LLM and code-generation features require local Ollama; PR creation requires GitHub CLI authorization and a phayra-agent issue label.
- The autonomous developer creates new files and draft PRs only; no merge or deployment.
- Android AutoBuy and broker execution remain separate. Keep AutoBuy OFF until broker-confirmed P0 acceptance passes.
