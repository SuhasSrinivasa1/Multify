# Multify Simple 2.3.1

The only screens are Home, Alerts and Trades. The wallet controls per-stock capital. Trade rules provide two switches. Research, sampling controls, replay, comparisons and advanced diagnostics are absent from the UI. There is no learning or automatic adaptation. Legacy event code remains for deterministic history and regression tests.

## Notification processing

SignalListener accepts com.multyfi.invest. On reconnect it records existing alerts as recovered without creating new trades. The database stores each parsed signal and rejects repeats. Notification receipt sends the symbol to a single prioritized quote queue, with SELL first. The instrument master is preloaded when following starts. There is no per-alert history, profile or order-list request on this path. A new alert wakes the quote worker. With one open symbol the nominal interval between request starts is 350 ms, subject to shared pacing, network delay, broker backoff and Android scheduling. This is quote polling. There is no latency or execution guarantee.

Each new entry requires the active time window, a fresh complete quote, eligible instrument, user budget, adequate top-of-book size, and valid spread. Entries pause on a process restart or network change. Session exits and ongoing stops take precedence over paused entries. The ledger stores the rule set with each event and rebuilds the same stop after restart.

## Stop and SELL ordering

StepStop uses a quantity-weighted entry price. A simulated entry fills once at the bid for short or ask for long. Subsequent marks use the opposite side. Gain is measured from that basis before fees. The long and short formulas mirror each other. A hard stop triggers at 2% from the average entry on either side. At +50 basis points the first protected level is +50. The floor advances by 10 basis points for each completed step. Rounding is inward to a valid tick. An initial touch or a repeated quote at the new level does not immediately close a position. A fall back to the previously locked level or through it triggers an exit at the observed bid or ask.

A matching SELL first evaluates the current quote for every open side. It closes an unarmed long. A trailing long keeps its own exit. A surviving short retains its own stop without adding quantity. A missing short can start on this same quote if the switch, budget and new-entry checks permit it. A SELL following a standalone bearish recommendation is a cover signal. Intraday closure and stale-data handling still apply.

## Credentials and execution

Saving validates formats, stores the token pair and address in an Android Keystore-backed encrypted record, then checks the network and Groww. A saved login survives IP mismatch and token expiry. Empty edits reuse the corresponding saved field. The UI never retrieves a secret to display it. Optional daily-token mode stores its address encrypted separately. No raw login value enters the trading journal or the workflow. No production order mutations are packaged.

References include https://groww.in/trade-api/docs/curl , https://groww.in/trade-api/docs/curl/live-data and https://groww.in/blog/static-ip-api-trading-setup .

## Integration tests

MisTrial and MisTrialChecks live only in the Android test source set. They construct the documented MIS LIMIT entry, SL stop-limit, amendment, cancellation and LIMIT exit payloads. The test broker receives each request in memory. The tests persist references before dispatch, read the broker ID by reference after a lost response, distinguish acknowledgement from fills, resize the existing stop on a new fill, reconcile a stop that wins a cancellation race and check the remaining position before closing. A stop-limit may fail to execute. These checks do not validate order acceptance, exchange fills, real network loss, actual Keystore hardware or background execution on a phone.

The APK contains no order mutations. Before a live release, run the same scenarios with broker-confirmed responses in a controlled, approved environment. Cover long and short partial fills, stop rejection, price gaps, cancellation, restart, current broker position and closing reconciliation. Require ownership and single-writer checks, independent monitoring of unprotected quantities, and a tested emergency exit before activating a live session. Neither a phone IP match nor an earlier CNC/GTT order proves MIS coverage.
