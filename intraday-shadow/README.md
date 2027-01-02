# Multify Intraday 3.9.1

Multify 3.9.1 supports NSE delivery and intraday orders. A fresh install starts with real money and recurring authorization off.

## Set up

1. This release installs separately from 3.8.1. Pause new entries and verify positions, triggers and pending orders in Groww. Keep the old monitor until all its positions and orders are settled. Save the old logs, then disable the old alert listener. Enable only the new listener on a fresh trading day. The apps do not share login, permission, trades or the daily loss lock.
2. Use Connect Groww on the phone. Enter the TOTP token, Base32 secret and registered fixed IP, or use the daily token option. Saved values are masked. Reconnect on the same network as needed. The IP comparison uses api.ipify.org without sending the Groww login there.
3. Enable notification access and trade warnings. Set the wallet budget per order. The only short switch is **Open a short on SELL**. It defaults on for fresh installations. An existing off setting stays off.
4. Keep real money off until a broker-approved test validates separate same-symbol CNC and MIS quantities, partial fills, overnight GTT eligibility and expiry, stop resizing, cancellation, recovery and DDPI. The on-device confirmation requires your independent verification. CI uses test brokers.
5. After verification, use Real money on the registered network. Keep enabled 24/7 allows future sessions with the approved account, budget and rules. With it off, confirmation is for the current entry session only. Check the mode line for live status. Entries require fresh notifications during 09:15–15:00 IST on supported trading days. Older or recovered notifications cannot start a real order.

## One daily loss limit

The app checks the full order amount per stock, rounded down to whole shares. No stock-count limit applies. If that quantity exceeds visible depth, funds, broker limits or remaining risk allowance, the app skips the order. The daily risk calculation includes all app-owned products. This limit covers this installation’s trades. Personal trades can still use the same available funds.

The daily trigger is a net loss of ₹2,000 from the start of the IST day. The app counts realized fills, the marked value of open shares and estimated costs, including closing costs. Each new order must fit alongside the downside of existing positions at their stop limits. An unrealized profit cannot fund a new entry. A missing fill or stale quote can prevent new entries. The app continues to supervise exits.

At the trigger the app locks new real entries for the rest of the day, requests cancellation of its outstanding entry quantities and requests exits for its managed shares. Check open positions and pending orders in Groww immediately. The lock persists after a restart. The next day still requires manual activation. Simulation has a separate limit and closes on fresh quotes.

This is a phone-side control. Price gaps, late data, offline periods, order rejections, partial fills and charges can push actual losses past ₹2,000. Only this installation's app trades for the connected account enter the estimate. Manual trades, other apps and earlier installs are excluded. Export your history before switching versions and use the new app from a fresh trading day. Clearing storage or uninstalling erases the journal.

## Daily connection

Enter the Groww TOTP token, Base32 secret and registered IP once in the new installation. Only enter these details on the phone. The app encrypts them with Android Keystore and generates the current six-digit code locally. The daily access token option still requires manual renewal.

With a saved TOTP login the app schedules a network check after 06:05 IST each day and checks again when opened. Android can delay background tasks. Keep the phone on the registered network and allow notifications. If Groww requires approval, complete it on the Groww API keys page and choose **Connect with saved login**. You can see the last successful verification under Groww. **Forget login** clears the local credentials and cancels future refreshes.

Saved credentials permit daily authentication attempts. Groww may require approval on its API keys page. Standby uses a foreground service and rechecks the verified identity, alert listener, DDPI, funds, positions and order book. Android may suspend or stop the service. After a restart, open the app to verify its status. A manual pause or risk fault clears future entry permission.

## Short entry rule

Each new short requires a verified daily change no higher than +3.00%. Missing or inconsistent day change blocks shorts. Protective exits remain available.

## Check price streaming with trading off

Keep Real money, 24/7 standby and Paper trading off. On Home, open **Groww → Check price stream** after signing in on the registered network. During market hours the check can subscribe to one stock from an eligible Multify release recorded today. It never routes a signal or changes positions. It closes the test connection when done.

- **Stream handshake passed** means Groww accepted the connection. The app still needs a stock and a timely market update to verify prices.
- **Price stream verified** requires an independently timed bid and ask for that stock. The result describes the test time.
- **Stream check failed** shows a stage code. Export Logs for that date. Credentials, order topics and raw socket replies are excluded.

During monitoring, a connected session can wait for an alert without an active stock subscription. The screen reports live prices only after fresh depth arrives. While a stream is down or quiet the app retains REST checks. A silent subscription is requested again after five seconds. A missing heartbeat or prolonged silence across subscriptions triggers a reconnect. Phone connectivity and Groww availability still matter.

A slow preflight can restart the complete set of read checks up to twice. Every pass uses the original 10-second deadline. A quote must still be at most three seconds old and the account checks must be less than 2.5 seconds old through dispatch. Short eligibility uses the day change's own timestamp. A persistent delay can skip an entry. Order submissions are never retried by this process.

## Faster checks and trailing

The app loads eligible instruments at activation. Concurrent reads check holdings, positions, ordinary and smart orders, prices and funds. The executable bid and ask come from the best valid price and size on each side. Missing top-level fields can be recovered from depth. A stale trade timestamp requires fresher evidence from a new quote or timestamped stream. Underlying depth is never dated using the phone's arrival time.

A fresh bid or ask can wake the monitor immediately. The app reads stop details and position size in parallel and checks the updated stop with Groww. If several price steps arrive during these checks the strongest valid step wins. A pullback through the requested level starts exit reconciliation. The phone must stay online. An earlier confirmed stop can remain in effect while the next change is pending.

In timings.csv compare elapsed_ms for TRAIL rows at step_bps 30. BODY_WRITTEN marks local submission and CONFIRMED marks broker verification. Measure STREAM and REST separately. These times depend on the phone and network, broker limits and execution. There is no guaranteed completion time.

## After-market review

Open **Logs → Daily review**. Use **Choose day** for a previous session. The phone schedules an after-close study from 15:32 IST and a follow-up at 17:00. Android can delay these tasks. The analysis runs locally, yields to live supervision and records gaps. With the verified connection available, refresh the review or export the ZIP after close to recover missing data. Select **Contract note charges** only when you can identify the final charge total for these app trades. Leave it empty for estimates.

Open daily_review.txt first in the exported ZIP. Compare execution and protection timing, missed decisions, concurrent industry exposure, order-book pressure, market conditions, independent strategy replays and Groww verification. The ZIP guide explains each file. The cumulative report replaces repeated dates and counts comparable cases separately from missing or ambiguous observations. Nothing automatically promotes a research result to an order. This version does not scan the full exchange.

The review fetches a public industry list from NSE archives or Nifty Indices separately, without sending the trading symbols or authorization header. Missing coverage remains labelled. The app can verify only its own stored orders for the signed-in account. Same-day Groww data may be unavailable later, so save the ZIP after the trading day. Keep older ZIPs for cross-version comparisons.

## Daily Logs

The new installation has a separate journal. Logs record the first trailing level at signal capture and on the position. The manifest records the current setting when the ZIP is exported.

The **Logs** button is beside the budget icon. Alert capture starts when the notification listener is connected. You can log with both trading switches off. No data is shared automatically. Alerts are stored on this phone. To add price history, connect Groww on the verified network. With the app running, a background task tries to fetch completed minute data from 15:32 IST. Android can suspend the process. The next export can retrieve missing history.

1. After 15:32 IST, open Multify and check the Groww connection.
2. Tap **Logs**, optionally select **Choose day**, then **Save ZIP** and select a destination. The default is today in India.
3. Wait for the ZIP saved message. Upload the complete ZIP for analysis. It contains symbols, quantities, prices, trading results and times. Keep it private.

An offline or intraday export contains available evidence and explicit gaps. Reconnect and export the same date again after closing any active order session to complete the history. Check coverage.csv before analysis. You cannot recover missed notifications or historical order book snapshots this way. The 200 values on each feature row are computed from completed bars on export. A feature stays blank until its window is available.

Use the same Logs button. Version 3.9.1 keeps the previous interface and adds background checks while the app is running with a verified session and no app-managed orders or positions. The two positive CSVs show strictly positive modeled five-minute net outcomes. The strategy scorecard counts all directional trials. It separates precommitted market-hour checks from reconstructions and reports co-occurrence with observed alerts separately. This study cannot place orders. The 80% threshold is a research goal.

The ZIP includes a field guide. Look for signals.csv, features.csv, outcomes.csv, minutes.csv, quotes.jsonl, timings.csv, activity.jsonl, decisions.jsonl, live_positions.jsonl and simulated_positions.csv. Keep comparisons and future outcomes separate. Even without recorded calls, the regular trading-day export can show the comparison basket. Look for gaps in the five-minute notification listener checks before interpreting a quiet day. The 12-stock comparison group covers part of the NSE universe. This release cannot scan the entire exchange for independent orders or learn its own trading rules.

## Trading rules

A paid bullish BUY release can only open a CNC long. Its protective sell GTT can close shares. Only a separate, qualifying SELL can initiate an MIS short. The SELL switch covers bearish releases and a matching Book Profit on a delivery trade. The CNC holding retains protection. Book Profit for a standalone bearish short requests a cover. Updating the app leaves existing orders and positions in place.

Each entry uses the full budget. At ₹20,000 per order, a new BUY followed by a qualifying SELL can use up to ₹40,000 in gross entry value, plus fees. Check both products independently in Groww.

The initial stop is 2% from the average fill. In **Trade rules → Start trailing at (%)**, enter 0.01 to 10.00 with up to two decimals. The default is 0.30. The first trigger uses that gain. Each later trigger advances by 0.10 percentage point, subject to tick size. For example, 0.45 gives +0.45%, +0.55%, +0.65%. Both directions use the saved value. Existing positions retain their own setting across restarts. Before the market opens, **Save & keep 24/7** updates an existing standby authorization for the same account and budget. You can save during the pre-open countdown. Once live trading starts, pause new entries before editing. The app advances a broker SL limit on MIS and a downward sell GTT on CNC. DAY is the triggered child order's duration. Verify GTT status, expiry, DDPI and held quantity daily. Activation, fills and net profit are never guaranteed. The phone must stay online to tighten stops. A trigger without evidence of a sale suspends entries for review.

After 15:00 IST the session allows only exits. At 15:10 the monitor requests MIS closure. Delivery is retained with a verified active GTT. Check holdings in Groww, including on the next trading day. Disabling Real money pauses new entries. Exit all requests exits during the market session for app-owned trades only. Check the broker after any error or disconnection. Never run competing order automation in the same account. Simulation is a session model and cannot validate overnight custody.

## Build and checks

The dedicated GitHub workflow uses Java 17, Gradle 8.9 and Android SDK 35. It runs checks/run.sh, Android JVM tests, a non-debuggable release build, alignment checks, package checks and SHA-256 verification. Test doubles stay outside the release APK. No account credentials are embedded or supplied to CI. Sign the verified output offline. The separate 3.9.1 package is com.multify.intraday.trader. The release certificate SHA-256 is 15f71887cafaae7d7ea73b1637d388f8971b52ac657ab8658240ebc478c9c2c3. An in-place update requires the corresponding key. Keep it outside source control.

## Personal trades and Multify alerts

An unrelated personal order, holding or intraday position can remain open when you enable real money. Activation checks the Groww account, network, DDPI, funds, app risk and any existing Multify positions. A fresh eligible Multify notification is still needed for a new entry.

Before each entry, the app checks that stock’s orders, active triggers, holdings and intraday positions against its own records. A personal sell in one company leaves other stocks eligible. If Multify recommends the same company while you have a conflicting personal trade, the app skips the entry and records the reason. Keep any protective orders in place. Avoid manually trading a stock while this installation is already managing it. Unexpected changes to an app position can pause new entries for safety.

With trading off and no positions under management, open Groww → Check broker orders. The read-only check covers today’s recognised Multify equity releases. With no releases, it does not fetch your order book. Personal trades in unrelated stocks are excluded from this report. Each entry uses fresh broker data even if the earlier report was clear. Incomplete account data can still prevent a specific order.

Versions through 3.7.0 use separate storage. Confirm older builds have no open app trades before pausing their automation. Enable only one installation. Credentials, trade history and the daily loss counter do not move between installations. Account for earlier losses before using a new installation.

## 3.8.0 reliability changes

For this package, verify the signing certificate SHA-256 digest 1f082fb4bec51edaa7d9df440bc9ced0520259579a2c54e5455d514cfb31ce4f before distribution. The workflow checks the package and produces an unsigned build for private signing. Never distribute an unsigned build. Keep all key material out of Git and preserve your signing key in a secure vault for future upgrades.

The app checks enabled Multify listeners in this Android profile and checks for unknown Multify order references in today's broker book. This cannot coordinate simultaneous first orders on multiple devices. Use one installation per account. Previous app data is private to each installation. Start the new copy on a fresh trading day if earlier builds traded.

Only a complete Released Equity Intraday Trade with one stock, target, range and stop or an exact matching Book Profit can initiate orders. A short needs a day change whose own timestamp is current, even if streaming depth is newer. The original alert expiry applies to both legs. Verify the ownership of all broker stops and child fills. Ambiguity suspends new entries.

The initial hard stop retains the emergency limit buffer. Once trailing starts, the submitted protective limit is one tick beyond the trigger. This reduces allowed price movement and increases the chance of an unfilled exit. Separately requested exits can use wider limits. Inspect the trigger, limit and actual exit fill in the position view.
