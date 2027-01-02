# Multify 3.9.1 execution and recovery

## Local review

ReviewWorker uses unique WorkManager jobs for the session date, after 15:32 and 17:00 IST. While running, the app also schedules recovery in MarketLogs. The same low-priority serial executor processes after-close queries, manual reviews and exports. ReviewStore keeps replaceable date-keyed summaries, anonymized broker comparisons and industry mappings in a separate SQLite database. A refresh excludes that date and future days before aggregating. The live order engine never reads these tables.

DayReview joins captured event IDs to broker intents, stamped observations and terminal records. FillReview uses the original pinned account on the same IST date to compare order details, paginated fills, weighted prices, quantities and net positions after close. Broker keys stay local and out of the report. StudySource uses GET requests only. A separate public industry list fetch does not use broker credentials. All performance summaries are descriptive.

ReviewReplay compares independent long, direct bearish and post-exit opportunities. It uses prior complete bars for signal context, first available fresh depth for entries and sampled quotes or complete minutes for later outcomes. Sparse or ambiguous exits cannot enter paired totals. Missing correlations never imply a zero fill price. No model can send an order.

## Entry authorization

SignalListener accepts notifications from com.multyfi.invest. SignalParser recognizes the paid cash-equity release and Book Profit layouts. Journal records arrival time, post time and a day-specific fingerprint. Unknown messages, re-entry calls, grouped summaries, recovered notifications and repeat alerts cannot authorize a new live order.

LiveDesk serializes writes. One-session authorization lives in memory. Standby persists only an explicit opt-in bound to an account and configuration hash. A new session requires a fresh Groww verification. Manual pause, changed identity and safety faults revoke authorization. Notification recovery cannot send orders.

An entry carries the originating notification ID and direction. The final dispatch gate checks both against the latest eligible alert for this symbol. A BUY can only open delivery. There is no deferred short after a fill, GTT confirmation, restart or price update. A new short requires a separate bearish release or matching Book Profit with the SELL switch on. A Book Profit on a direct short covers it.

Simulation uses a separate ledger. Historical flags retain their original sizing for journal replay. The controller strips the old counter-entry and extra-position bits from settings and new decisions. Migration clears recurring authorization for changed settings. New trades use one full budget for each eligible order.

## Daily authentication

WorkManager requests a daily credential refresh after 06:05 IST. The foreground monitor can also request a refresh if no unsettled order requires review. It can start before 09:15. Standby never bypasses broker approval or the entry window.

Groww's [REST introduction](https://groww.in/trade-api/docs/curl) mentions daily approval. Its [Python introduction](https://groww.in/trade-api/docs/python-sdk) describes the TOTP setup as having no expiry. The app respects Groww's response on every exchange.

## Day change and short entries

ShortRule uses Groww daily change and the last price to verify the previous close. Each short requires a verified gain of at most 3%. Missing data blocks new short exposure. Covers and risk exits remain available.

## Broker transport

GrowwOrders is the only production writer. It pins the Android network, account and login generation and restricts writes to the declared ordinary orders and [Groww smart orders](https://groww.in/trade-api/docs/curl/smart-orders). Credentials never follow an arbitrary redirect. Only the socket token request supports a single 307 or 308 to the exact alternate same-host path with a trailing slash. The initial request uses the canonical path without a trailing slash.

ProductBook compares intraday and delivery quantities separately, checks overnight holdings, and matches app-owned pending protection. StockScope filters broker rows to the alert or managed stock and follows full pages before using the evidence. Unrelated open orders, positions and holdings do not veto activation. A conflict in the requested stock prevents that entry. Missing identities, incomplete or changing pages and unknown ownership fail closed. Each delivery BUY and independent SELL short is checked separately. Previously opened positions retain their protection and reconciliation history. Startup reconciles any existing app delivery against the journal and its active GTT. The read-only review uses today’s recognised releases solely for display, never to initiate an order. Paper trading does not audit or manage personal orders. A delivery purchase requires DDPI and CNC margin. Any new short needs fresh MIS margin.

## Latency and ordering

Independent reads run concurrently. DepthBook uses the maximum valid bid and minimum valid offer with their own quantities. A stale last trade may be superseded by an independently timestamped stream book. No timestamp is synthesized. The original alert deadline bounds subsequent reads and the entry for that signal.

FeedAuth handles the SDK socket token layout and equivalent wrappers without logging values. An unavailable or malformed account subject disables order pushes. Broker confirmation reads remain authoritative. Both control text and binary frames pass through the same bounded decoder. An authenticated PONG establishes a session. Only a fresh, correctly addressed depth update establishes per-symbol price availability. The read-only connection check is isolated from entry and stop processing.

The read-only margin estimate can start while inventory loads. Only the exact price and full quantity for this pass may use it. A changed input requires a new estimate. The final plan still checks funds, inventory, limits and risk. EntryPrices may request another full read when price or account evidence expires. LiveDesk rechecks ownership, risk, account generation, session, latest signal and the original deadline. The writer also checks the tighter price and account deadline before sending a body. Stale preflights cannot retry a write. Dedicated workers handle fallback quotes for stops independently of position reviews.

The price stream feeds bounded per-symbol queues that drain in cross-symbol arrival order. Urgent checks use separate workers to read stop status and net shares together. Routine position reviews have a separate, lower priority worker pool. They and rotating REST book requests run outside the single writer and discard superseded results. Any unresolved status requires reconciliation. Bounded rolling request windows leave headroom for protection, subject to the broker's own limits. Feed order IDs select a position for prompt review. Only broker queries establish execution.

## Daily portfolio risk

LiveRisk reads each reference for the current Groww identity and IST day once, then overlays the writer's mutable legs by reference. This retains a flat long when a short takes the same symbol. DayRisk combines confirmed trades, including split stop and residual exits. Open shares use bid for long, ask for short, or the average fill until a first quote. Prices more than three seconds old block entries. Anticipated charges include an exit and separate brokerage for split exits. The risk check uses the more adverse of the current mark, stop-limit and break-even for each open share. Preflight uses the 2% stop with a 0.30% limit cushion rounded out to an exchange tick. The full planned quantity must fit in the remaining paise. Partial exchange executions are managed at their actual quantity.

The writer drains fresh depth before dispatch and totals the ledger after marks and fills. Entry callbacks recheck the session, aggregate allowance and current protection. Unconfirmed orders prevent admitting another entry. The daily lock is written before requesting exits and expires by IST date. It invalidates pending plans and reversals. Restore uses the existing cancellation, position verification and exit machinery even when entries are locked. The simulation journal records a separate LOSS operation. Exported logs include lock state, trigger net and entry risk in paise.

## Confirmed fills and stops

LiveFlow records each write before dispatch. Standard orders use a unique reference per E, A, S or X operation. Unconfirmed GTT creation is never replayed. A GTT trigger is distinct from a fill. A separate sale requires proof of cancellation and net shares. Unresolved status requires review in Groww.

StepStop calculates a 2% initial trigger from the broker average. The first profit step is a configurable 1 to 1,000 basis points with a default of 30. Both sides advance in increments of 10 basis points relative to that first level. A fresh alert captures the percentage before entry. The live writer checks it against the authorized session and persists it with the order intent. Existing and carried positions read their original value on recovery. The simulation journal records the fraction for each decision, including a delayed post-SELL entry. Historical review reads the order or alert value. A standby edit keeps the same authorized account, budget and direction flags. Live arming and rule edits use the same lock. LiveFlow modifies the existing SL order. A desired trigger is distinct from the last confirmed stop. If the stop is rejected, the controller requests an exit where ownership and net shares can be verified, warns the user and pauses new entries. A partial stop fill during an amendment must match the original or requested terms and the same order ID. Only a terminal stop and fresh net quantity allow a residual exit. An uncertain order, stalled cancellation, partial exit or mismatched net quantity requires broker review. No automated order is guaranteed to fill.

An initial MIS short waits for the CNC fill and active GTT. Book Profit keeps delivery shares and adds at most one MIS sell, using a fresh short when the earlier one is flat. Multiple fills share a weighted price and a single non-loosening stop sized to confirmed quantity. MIS exits start at 15:10. DeliveryStop verifies expiry and holdings across sessions, retaining historical snapshots and marking carried daily risk from the prior close. The live journal does not assert a fill from a zero holdings balance alone.

## Research data flow

MarketLogs records structured events on a bounded database worker. LogBook uses a separate SQLite file and an allowlist of fields. The export excludes raw notifications, login material, private addresses, account identifiers and order identifiers. It does contain financial results and volumes. A missed diagnostic record increments a process counter. Broker intent is still committed by LiveFlow before the transport runs. The research database is never used to restore or authorize orders.

StudySource issues only GET requests for live quotes or closed one-minute candles on the verified network. It maintains its own cooldown and never changes the trading session on failure. In-session supplemental reads have a small separate request allowance. The full-day fetch yields to active trading. When a scheduled run is lost the export action can complete the history. Android's document picker lets the user select the sole ZIP destination.

MarketStudy calculates 200 descriptive fields using only bars strictly before the cutoff minute. It measures changes over contiguous windows, session position, candle shape, volume, volatility, breadth and index-relative performance. Each alert is paired with other members of a fixed twelve-stock basket and with a 15-minute comparison grid. A separate file reports both directions from the next complete minute after receipt, including gross excursions. The ZIP documents all assumptions, missing values, index substitutions, and possible overlap. The benchmark and outcomes never feed live order decisions.

## Background comparison study in 3.9.1

IdleStudy makes a paced, verified-network candle request on the existing research executor only when no app-managed position, preflight, recovery, export or other priority work is active. A new alert pauses collection. The narrow armed-and-idle exception only admits historical candle reads. Late responses are discarded if trading takes priority. Live and simulated execution do not consume study data.

The local log database stores versioned predictions before each next-minute test. The worker freezes the first complete five-minute outcome and resumes missing observations from cached bars. PatternExport separates forward checks, paid buys, bearish releases, post-exit shorts and same-time controls. Positive examples require strictly positive estimated net. Denominators include losing and flat cases. The screen looks only at earlier dates. No count of observed patterns establishes a count of vendor algorithms. Details are embedded in the daily log guide.

## Evidence

Android tests exercise the controller through a fake Market implementation. They cover full and partial executions, activation defaults, late signals, races, broker rejection, missed responses, restarts and the exit cutoff. No live credentials or exchange orders are used. Broker-approved end-to-end tests remain a separate prerequisite for activation.

The interfaces follow [Groww orders](https://groww.in/trade-api/docs/curl/orders), [margin](https://groww.in/trade-api/docs/curl/margin), [portfolio](https://groww.in/trade-api/docs/curl/portfolio), [smart orders](https://groww.in/trade-api/docs/curl/smart-orders) and [quotes](https://groww.in/trade-api/docs/curl/live-data).

## Regression requirements for 3.9.0

Use the 3.6.2 audit fixtures for late fills, unknown GTT replies, broker child orders, strict action headings and stale day changes. Store each order intent before writing. Acknowledgement recovery uses the saved reference, contract, side and terms. Triggered GTT sells must have exact identity and fill evidence in addition to flat inventory. Leave ambiguous or partially completed exits for review, with no replacement sale. Use sparse smart-order IDs for status reads before deciding stock conflicts.

A monitoring sweep can coalesce position reads for 250 ms and invalidates them on account generation changes. Order decisions and protective writes must use independent fresh reads. The app separately paces live data, account and order calls, observes global backoff and yields background research to active supervision. Evening jobs maintain a pending-day record and retry missed reports. A passive opt-in alone does not prevent research.

Before live use, check one physical device and approved broker evidence for same-symbol CNC plus MIS, two cumulative shorts, cancellation races, overnight GTT sales, reconnect, the daily loss latch and a signed in-place upgrade. Do not send live orders in CI.
