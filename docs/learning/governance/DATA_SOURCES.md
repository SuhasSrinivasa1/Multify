# Data source registry (configured sources, not uptime certification)

Verified source locations at d52edf5edae3c0080af0b2cf4e28a386afb13cd4. No live network requests are made by this governance change.

| Source family | Configured resource | Owner in code | Role |
|---|---|---|---|
| NSE EOD | https://nsearchives.nseindia.com/content/cm/BhavCopy_NSE_CM_0_0_0_%s_F_0000.csv.zip | EquityEodResearchRepository | Official daily equity OHLC/volume |
| NSE index | https://nsearchives.nseindia.com/content/indices/ind_close_all_%s.csv | EquityEodResearchRepository | Market/sector context |
| NSE PE | https://nsearchives.nseindia.com/content/equities/peDetail/PE_%s.csv | EquityEodResearchRepository | Valuation |
| Nifty indices | https://www.niftyindices.com/IndexConstituent/ind_nifty100list.csv plus Bank/IT lists | EquityEodResearchRepository | Membership context |
| NSE total market | https://nsearchives.nseindia.com/content/indices/ind_niftytotalmarket_list.csv | EquityEodResearchRepository | Industries |
| NSE symbol master | https://nsearchives.nseindia.com/content/equities/EQUITY_L.csv | NseSymbolRepository | Symbols |
| Groww instrument master | https://growwapi-assets.groww.in/instruments/instrument.csv | NseSymbolRepository | Fallback identity data |
| NSE announcements | https://nsearchives.nseindia.com/content/RSS/Online_announcements.xml | ForecastNewsMonitor / LiveNewsIntelligence | News |
| NSE results | https://nsearchives.nseindia.com/content/RSS/Financial_Results.xml | ForecastNewsMonitor | News |
| BSE announcements | https://www.bseindia.com/data/xml/announcements.aspx | ForecastNewsMonitor | Complementary disclosures |
| NSE PIT and bulk/block disclosure | EquityEodResearchRepository source methods | InstitutionalDisclosureStore | Named institutional evidence; not full FII/DII classification |
| AMFI cap data | tools/fetch_amfi_market_cap.py | Build asset generator | Versioned metadata and source hash required |
| Groww authenticated data | GrowwApi.kt and factory | Alpha/Beta routing | Market/broker data; private operational credentials |

Record URL, retrieval/knowledge/publication time, source day, symbol mapping, parser version, content hash, coverage, status, 403/429 cooldown and fallback. Do not bypass access restrictions or invent classification. Unknown source is missing, not neutral. Fallback providers beyond configured ones require review of provenance, licence/terms, timestamps and rate limits. Daily Top Five no after-cutoff evidence.


## v10.1.0 desktop evidence additions

| Source family | Resource | Use | Limitation |
|---|---|---|---|
| NSE symbol master | https://nsearchives.nseindia.com/content/equities/EQUITY_L.csv | Exact issuer and ISIN resolution for news | Must pass row-count and header validation; stale master is reported |
| NSE announcements | https://nsearchives.nseindia.com/content/RSS/Online_announcements.xml | Timestamped issuer announcements | Headline classification is heuristic; symbol must resolve exactly |
| NSE financial results | https://nsearchives.nseindia.com/content/RSS/Financial_Results.xml | Financial-results event discovery | RSS announcement is not the financial statement itself |
| BSE announcements | https://www.bseindia.com/data/xml/announcements.aspx | Complementary issuer disclosures | Access/format may fail; failures remain visible |

Desktop Phayra stores publication, receipt and availability times separately. It joins evidence only by exact symbol and marks a record pre-decision only when it was actually received by the decision timestamp. Imported institutional/fundamental rows must use governance/EVIDENCE_EVENT_SCHEMA.md. The Android named-investor classification is not a complete FII/DII net-flow feed, and NSE EOD P/E/AMFI market-cap context is not a complete live financial-statement feed.
