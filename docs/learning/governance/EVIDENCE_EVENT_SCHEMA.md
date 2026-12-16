# Phayra point-in-time evidence import schema

Place one or more JSONL files in the private local directory:
~/Library/Application Support/PhayraConsolidated/evidence-inbox/

Each line is one event:

    {"kind":"institutional","source_id":"NSE-BULK-<immutable-id>","payload":{"symbol":"ABC","isin":"INE...","strategy":"Institutional","source":"https://official-source.example/item","sourceVerified":true,"publishedAtMs":1760000000000,"receivedAtMs":1760000010000,"status":"OBSERVED"}}

Allowed kinds: fixed, factor, news, working_range, candle, institutional, fundamental, equity, swing, forecast and univest.

Required envelope:
- kind: one allowed kind.
- source_id: stable source event identity.
- payload: JSON object; never include broker credentials, access tokens, account numbers or order IDs.

Recommended payload fields:
- symbol and ISIN, where known.
- source URL or source identifier, sourceVerified and content hash.
- publishedAtMs, receivedAtMs and decisionAtMs where applicable.
- strategy, status, sentiment, sample_n and independent-day count.
- immutable recommendation/event ID and reference price.

The importer hashes the file and payload, deduplicates repeated imports, and preserves missing fields as UNKNOWN. A record is point-in-time eligible only if the actual availability time is no later than the recommendation decision. A source URL alone does not prove the issuer match or truth of the headline.

The v10.1.0 desktop branch also imports the existing Android diagnostic ZIP streams, including latest-per-symbol records from the five portable EOD/PE/large-watch/adaptive-low SQLite databases and named institutional bulk/block/promoter disclosures from the private preference backup (Fixed progression, Working Range recommendations, Candle research, Equity/fundamental reports, Forecast, Univest, outcome chronology and decision-evidence journal). Sensitive order/GTT/account IDs are stripped. Place a ZIP in the local inbox for ingestion. Automatic Android-to-desktop file transfer remains open; until it is verified, call this periodic diagnostic-import correlation, not a live streaming feed.
