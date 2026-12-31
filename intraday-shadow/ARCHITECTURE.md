# Multify 3.5 execution and recovery

## Local review

ReviewWorker uses unique WorkManager jobs for the session date, after 15:32 and 17:00 IST. While running, the app also schedules recovery in MarketLogs. The same low-priority serial executor processes after-close queries, manual reviews and exports. ReviewStore keeps replaceable date-keyed summaries, anonymized broker comparisons and industry mappings in a separate SQLite database. A refresh excludes that date and future days before aggregating. The live order engine never reads these tables.

DayReview joins captured event IDs to broker intents, stamped observations and terminal records. FillReview uses the original pinned account on the same IST date to compare order details, paginated fills, weighted prices, quantities and net positions after close. Broker keys stay local and out of the report. StudySource uses GET requests only. A separate public industry list fetch does not use broker credentials. All performance summaries are descriptive.

ReviewReplay compares independent long, direct bearish and post-exit opportunities. It uses prior complete bars for signal context, first available fresh depth for entries and sampled quotes or complete minutes for later outcomes. Sparse or ambiguous exits cannot enter paired totals. Missing correlations never imply a zero fill price. No model can send an order.

## Entry authorization

SignalListener accepts notifications from com.multyfi.invest. SignalParser recognizes the paid cash-equity release and Book Profit layouts. Journal records arrival time, post time and a day-specific fingerprint. Unknown messages, re-entry calls, grouped summaries, recovered notifications and repeat alerts cannot authorize a new live order.

LiveDesk owns a serialized queue for live decisions. The session is held in memory and starts only through the confirmation screen. TradeService supplies the foreground notification and wake lock. Replacing the session invalidates queued entries. A fresh post, matching alert ID, switch, same account, fixed network, valid session and open entry window are checked again before writing entry bytes. An authorization never survives process restart. Opening the app with unresolved trades can resume supervision for the original account without arming new entries.

The real and simulated paths are mutually exclusive. The simulation engine uses a separate ledger and cannot call the order writer. Simulation retains independent overlapping positions and can therefore differ from the live exit-then-short sequence.

## Daily authentication

A dated WorkManager request schedules the next 06:05 IST check and requires connectivity. The Android worker and foreground recovery share a single login guard. The worker carries only a due time. It checks the fixed network before requesting a session with the saved TOTP pair, verifies Groww account continuity and respects broker approval failures. The token lifetime is limited by the broker expiry or the next 06:00 IST rollover. Network retries are bounded, with a connection warning if verification fails. Login never grants trade permission.

Groww's [REST introduction](https://groww.in/trade-api/docs/curl) mentions daily approval. Its [Python introduction](https://groww.in/trade-api/docs/python-sdk) describes the TOTP setup as having no expiry. The app respects Groww's response on every exchange.

## Day change and short entries

The fresh Groww quote provides day_change_perc. If last_price and day_change are present, their difference supplies the previous close. Comparing the rupee change with 3% of that price avoids relying on a percentage rounded to two decimal places. A conflict over 0.051 percentage points or unavailable data vetoes short entry. A known rise over 3% also vetoes the reversal when seen in its preview or an executable SELL exit quote. This veto survives a partial exit even if the price retreats before the final fill. Every short plan needs the fresh post-flat or direct quote. The entry record and dispatch path check the decision. SELL exits, short covers, and protective changes are independent of this rule. The simulation journal records when the counter leg is skipped so replay preserves the same budget.

## Broker transport

GrowwOrders is the only production writer for order/create, order/modify and order/cancel. It pins the Android network, uses HTTPS bearer authentication, disallows redirects and sends fixed-length bodies. ReadOnly handles Groww login, account rights, the instrument list, margin, market quotes, order book, positions, order references and details. Android Keystore protects saved login material. Live order metadata stays in application-private storage with Android backup disabled.

The preflight checks current positions, pending orders, active OCO orders, session lifetime, clear cash and MIS funds. Each entry checks the symbol again, inspects depth, spread, tick and circuit limits, computes whole shares, and checks the required margin. A ten-second signal deadline and three-second quote age apply. Entries are DAY limits at the ask or bid. A partial entry requests cancellation of the remainder. Explicit exits use a marketable limit. Exit and protective limits allow approximately 0.30% beyond the reference price, subject to tick and circuit rounding.

## Latency and ordering

The account worker pool runs positions, margin, order book, OCO and bid/ask reads concurrently. The broker margin calculation follows sizing. Live events invalidate account hints. Only an unexpired plan from the current account generation can reach the writer. Newer alerts, exit priority, paused sessions and account changes invalidate entry permission. A changed generation or a pending stop can defer read checks within the original alert deadline. No write can be replayed this way.

The price stream feeds bounded per-symbol queues that drain in cross-symbol arrival order. Urgent checks use separate workers to read stop status and net shares together. Routine position reviews have a separate, lower priority worker pool. They and rotating REST book requests run outside the single writer and discard superseded results. Any unresolved status requires reconciliation. Bounded rolling request windows leave headroom for protection, subject to the broker's own limits. Feed order IDs select a position for prompt review. Only broker queries establish execution.

## Daily portfolio risk

LiveRisk reads each reference for the current Groww identity and IST day once, then overlays the writer's mutable legs by reference. This retains a flat long when a short takes the same symbol. DayRisk combines confirmed trades, including split stop and residual exits. Open shares use bid for long, ask for short, or the average fill until a first quote. Prices more than three seconds old block entries. Anticipated charges include an exit and separate brokerage for split exits. The risk check uses the more adverse of the current mark, stop-limit and break-even for each open share. Preflight uses the 2% stop with a 0.30% limit cushion rounded out to an exchange tick. The full planned quantity must fit in the remaining paise. Partial exchange executions are managed at their actual quantity.

The writer drains fresh depth before dispatch and totals the ledger after marks and fills. Entry callbacks recheck the session, aggregate allowance and current protection. Unconfirmed orders prevent admitting another entry. The daily lock is written before requesting exits and expires by IST date. It invalidates pending plans and reversals. Restore uses the existing cancellation, position verification and exit machinery even when entries are locked. The simulation journal records a separate LOSS operation. Exported logs include lock state, trigger net and entry risk in paise.

## Confirmed fills and stops

LiveFlow commits each intent before a network write. Missing responses resolve through an order reference and the returned broker ID. There is no blind re-submission. Identity, product, exchange, side, symbol, quantity, fill and net-position checks guard each action. Only actual filled shares count. A pending broker stop must have matching trigger, price and quantity. Late partial fills can require a quantity amendment. GrowwFeed receives depth and order updates. REST checks reconcile order details and net shares. A rotating quote fallback avoids starving later symbols when the stream is unavailable.

StepStop calculates a 2% initial trigger from the broker average and advances to +50 basis points and then every +10 basis points on both sides. LiveFlow modifies the existing SL order. A desired trigger is distinct from the last confirmed stop. If the stop is rejected, the controller requests an exit where ownership and net shares can be verified, warns the user and pauses new entries. A partial stop fill during an amendment must match the original or requested terms and the same order ID. Only a terminal stop and fresh net quantity allow a residual exit. An uncertain order, stalled cancellation, partial exit or mismatched net quantity requires broker review. No automated order is guaranteed to fill.

On a matching SELL the controller cancels any pending entry remainder, reconciles the protective stop and checks whether it filled during cancellation. It submits an exit only for the verified residual quantity. A fresh reversal requires a terminal long exit, matched closed quantity, zero net shares and a new eligibility check. Only the exit remains authorized if the short expires. Prior-day records can be archived only after a fresh quiet order book and zero net position. They are excluded from confirmed profit history.

## Research data flow

MarketLogs records structured events on a bounded database worker. LogBook uses a separate SQLite file and an allowlist of fields. The export excludes raw notifications, login material, private addresses, account identifiers and order identifiers. It does contain financial results and volumes. A missed diagnostic record increments a process counter. Broker intent is still committed by LiveFlow before the transport runs. The research database is never used to restore or authorize orders.

StudySource issues only GET requests for live quotes or closed one-minute candles on the verified network. It maintains its own cooldown and never changes the trading session on failure. In-session supplemental reads have a small separate request allowance. The full-day fetch yields to active trading. When a scheduled run is lost the export action can complete the history. Android's document picker lets the user select the sole ZIP destination.

MarketStudy calculates 50 descriptive fields using only bars strictly before the cutoff minute. It measures changes over contiguous windows, session position, candle shape, volume, volatility, breadth and index-relative performance. Each alert is paired with other members of a fixed twelve-stock basket and with a 15-minute comparison grid. A separate file reports both directions from the next complete minute after receipt, including gross excursions. The ZIP documents all assumptions, missing values, index substitutions, and possible overlap. The benchmark and outcomes never feed live order decisions.

## Evidence

Android tests exercise the controller through a fake Market implementation. They cover full and partial executions, activation defaults, late signals, races, broker rejection, missed responses, restarts and the exit cutoff. No live credentials or exchange orders are used. Broker-approved end-to-end tests remain a separate prerequisite for activation.

The interfaces follow [Groww orders](https://groww.in/trade-api/docs/curl/orders), [margin](https://groww.in/trade-api/docs/curl/margin), [portfolio](https://groww.in/trade-api/docs/curl/portfolio), [smart orders](https://groww.in/trade-api/docs/curl/smart-orders) and [quotes](https://groww.in/trade-api/docs/curl/live-data).
