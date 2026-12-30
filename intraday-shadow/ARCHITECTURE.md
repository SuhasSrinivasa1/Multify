# Multify 3 execution and recovery

## Entry authorization

SignalListener accepts notifications from com.multyfi.invest. SignalParser recognizes the paid cash-equity release and Book Profit layouts. Journal records arrival time, post time and a day-specific fingerprint. Unknown messages, re-entry calls, grouped summaries, recovered notifications and repeat alerts cannot authorize a new live order.

LiveDesk owns a serialized queue for live decisions. The session is held in memory and starts only through the confirmation screen. TradeService supplies the foreground notification and wake lock. Replacing the session invalidates queued entries. A fresh post, matching alert ID, switch, same account, fixed network, valid session and open entry window are checked again before writing entry bytes. An authorization never survives process restart. Opening the app with unresolved trades can resume supervision for the original account without arming new entries.

The real and simulated paths are mutually exclusive. The simulation engine uses a separate ledger and cannot call the order writer. Simulation retains independent overlapping positions and can therefore differ from the live exit-then-short sequence.

## Broker transport

GrowwOrders is the only production writer for order/create, order/modify and order/cancel. It pins the Android network, uses HTTPS bearer authentication, disallows redirects and sends fixed-length bodies. ReadOnly handles Groww login, account rights, the instrument list, margin, market quotes, order book, positions, order references and details. Android Keystore protects saved login material. Live order metadata stays in application-private storage with Android backup disabled.

The preflight checks current positions, pending orders, active OCO orders, session lifetime, clear cash and MIS funds. Each entry checks the symbol again, inspects depth, spread, tick and circuit limits, computes whole shares, and checks the required margin. A ten-second signal deadline and three-second quote age apply. Entries are DAY limits at the ask or bid. A partial entry requests cancellation of the remainder. Explicit exits use a marketable limit. Exit and protective limits allow approximately 0.30% beyond the reference price, subject to tick and circuit rounding.

## Confirmed fills and stops

LiveFlow commits each intent before a network write. Missing responses resolve through an order reference and the returned broker ID. There is no blind re-submission. Identity, product, exchange, side, symbol, quantity, fill and net-position checks guard each action. Only actual filled shares count. A pending broker stop must have matching trigger, price and quantity. Late partial fills can require a quantity amendment. GrowwFeed receives depth and order updates. REST checks reconcile order details and net shares. A rotating quote fallback avoids starving later symbols when the stream is unavailable.

StepStop calculates a 2% initial trigger from the broker average and advances to +50 basis points and then every +10 basis points on both sides. LiveFlow modifies the existing SL order. A desired trigger is distinct from the last confirmed stop. If the stop is rejected, the controller requests an exit where ownership and net shares can be verified, warns the user and pauses new entries. An uncertain order, stalled cancellation, partial exit or mismatched net quantity requires broker review. No automated order is guaranteed to fill.

On a matching SELL the controller cancels any pending entry remainder, reconciles the protective stop and checks whether it filled during cancellation. It submits an exit only for the verified residual quantity. A fresh reversal requires a terminal long exit, matched closed quantity, zero net shares and a new eligibility check. Only the exit remains authorized if the short expires. Prior-day records can be archived only after a fresh quiet order book and zero net position. They are excluded from confirmed profit history.

## Evidence

Android tests exercise the controller through a fake Market implementation. They cover full and partial executions, activation defaults, late signals, races, broker rejection, missed responses, restarts and the exit cutoff. No live credentials or exchange orders are used. Broker-approved end-to-end tests remain a separate prerequisite for activation.

The interfaces follow [Groww orders](https://groww.in/trade-api/docs/curl/orders), [margin](https://groww.in/trade-api/docs/curl/margin), [portfolio](https://groww.in/trade-api/docs/curl/portfolio), [smart orders](https://groww.in/trade-api/docs/curl/smart-orders) and [quotes](https://groww.in/trade-api/docs/curl/live-data).
