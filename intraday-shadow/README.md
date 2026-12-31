# Multify Intraday 3.5.0

Multify 3.5 can send real NSE cash intraday orders to Groww. The Real money switch starts off. Installing the APK, signing in, granting notification access and switching on simulation never authorize real entries.

## Set up

1. Install Multify-Intraday-3.5.0.apk. Android treats com.multify.intraday.study35 as a separate app. The workflow uses a temporary personal signing key for this build. Future builds signed with different keys cannot replace it in place. Preserve any active order supervision before changing installations.
2. Use Connect Groww on the phone. Enter the TOTP token, Base32 secret and registered fixed IP, or use the daily token option. Saved values are masked. Reconnect on the same network as needed. The IP comparison uses api.ipify.org without sending the Groww login there.
3. Allow Android notification access for Multify 3.5 alerts and allow trade warnings. Set the budget using the wallet. Review stock overrides and the Open a short on SELL option. Disable simultaneous simulated entries for live use.
4. Keep real trading off until a broker-approved test verifies the complete entry, partial fill, stop placement and amendment, cancellation and restart path. The automated suite uses a test broker. It cannot validate your actual account. The on-device verification switch records your confirmation for this activation. It cannot inspect external test results.
5. Once verified, use Real money and Enable real orders today on the registered network during normal entry hours, 09:15 to before 15:00 IST. Check the mode line and account alerts. Existing notifications and previously missed orders are never replayed into live trading.

## One daily loss limit

Each stock has independent fills, stops and trailing steps. There is no fixed stock count. The app uses the full configured allocation for each direction, rounded down to whole shares. If that quantity exceeds available depth, funds, broker limits or the remaining daily risk allowance, the app skips the entry. A skipped reversal still allows the original exit. There is no automatic order resizing to fit the loss limit.

The daily trigger is a net loss of ₹2,000 from the start of the IST day. The app counts realized fills, the marked value of open shares and estimated costs, including closing costs. Each new order must fit alongside the downside of existing positions at their stop limits. An unrealized profit cannot fund a new entry. A missing fill or stale quote can prevent new entries. The app continues to supervise exits.

At the trigger the app locks new real entries for the rest of the day, requests cancellation of its outstanding entry quantities and requests exits for its managed shares. Check open positions and pending orders in Groww immediately. The lock persists after a restart. The next day still requires manual activation. Simulation has a separate limit and closes on fresh quotes.

This is a phone-side control. Price gaps, late data, offline periods, order rejections, partial fills and charges can push actual losses past ₹2,000. Only this installation's app trades for the connected account enter the estimate. Manual trades, other apps and earlier installs are excluded. Export your history before switching versions and use the new app from a fresh trading day. Clearing storage or uninstalling erases the journal.

## Daily connection

Enter the Groww TOTP token, Base32 secret and registered IP once in the new installation. Only enter these details on the phone. The app encrypts them with Android Keystore and generates the current six-digit code locally. The daily access token option still requires manual renewal.

With a saved TOTP login the app schedules a network check after 06:05 IST each day and checks again when opened. Android can delay background tasks. Keep the phone on the registered network and allow notifications. If Groww requires approval, complete it on the Groww API keys page and choose **Connect with saved login**. You can see the last successful verification under Groww. **Forget login** clears the local credentials and cancels future refreshes.

Authentication never enables real orders. Live sessions still need daily confirmation. A running trade monitor takes precedence over sign-in. Review outstanding positions directly with Groww before reconnecting.

## Short entry rule

The app skips new shorts when the stock has gained more than 3% from its previous close. Exactly +3.00% remains eligible. The rule applies to bearish releases, SELL reversals and the optional simulated short on BUY. A missing or inconsistent daily change also blocks a new short. A qualifying live SELL still closes the long, including while trailing. Short covers and protective stops stay active. A blocked signal cannot be replayed automatically on a later dip.

## Faster checks and trailing

The app loads today's eligible instruments at activation. A new alert starts independent broker reads concurrently. The writer gives priority to exits and stop changes. SELL can prepare a short estimate during closure. Every short still needs fresh checks after the long has settled. Both directions remain intraday.

A fresh bid or ask can wake the monitor immediately. The app reads stop details and position size in parallel and checks the updated stop with Groww. If several price steps arrive during these checks the strongest valid step wins. A pullback through the requested level starts exit reconciliation. The phone must stay online. An earlier confirmed stop can remain in effect while the next change is pending.

In timings.csv compare elapsed_ms for TRAIL rows at step_bps 50. BODY_WRITTEN marks local submission and CONFIRMED marks broker verification. Measure STREAM and REST separately. These times depend on the phone and network, broker limits and execution. There is no guaranteed completion time.

## After-market review

Open **Logs → Daily review**. Use **Choose day** for a previous session. The phone schedules an after-close study from 15:32 IST and a follow-up at 17:00. Android can delay these tasks. The analysis runs locally, yields to live supervision and records gaps. With the verified connection available, refresh the review or export the ZIP after close to recover missing data. Select **Contract note charges** only when you can identify the final charge total for these app trades. Leave it empty for estimates.

Open daily_review.txt first in the exported ZIP. Compare execution and protection timing, missed decisions, concurrent industry exposure, order-book pressure, market conditions, independent strategy replays and Groww verification. The ZIP guide explains each file. The cumulative report replaces repeated dates and counts comparable cases separately from missing or ambiguous observations. Nothing automatically promotes a research result to an order. This version does not scan the full exchange.

The review fetches a public industry list from NSE archives or Nifty Indices separately, without sending the trading symbols or authorization header. Missing coverage remains labelled. The app can verify only its own stored orders for the signed-in account. Same-day Groww data may be unavailable later, so save the ZIP after the trading day. This installation has a fresh local history. Keep older ZIPs for cross-version comparisons.

## Daily Logs

Multify 3.5 uses a separate installation and storage area. Sign in again and give Multify 3.5 notification access. Check open orders in the original app first. Once the original account is flat with no pending orders, keep earlier trading automation off. Never run two order senders together.

The **Logs** button is beside the budget icon. Alert capture starts when the notification listener is connected. You can log with both trading switches off. No data is shared automatically. Alerts are stored on this phone. To add price history, connect Groww on the verified network. With the app running, a background task tries to fetch completed minute data from 15:32 IST. Android can suspend the process. The next export can retrieve missing history.

1. After 15:32 IST, open Multify and check the Groww connection.
2. Tap **Logs**, optionally select **Choose day**, then **Save ZIP** and select a destination. The default is today in India.
3. Wait for the ZIP saved message. Upload the complete ZIP for analysis. It contains symbols, quantities, prices, trading results and times. Keep it private.

An offline or intraday export contains available evidence and explicit gaps. Reconnect and export the same date again after closing any active order session to complete the history. Check coverage.csv before analysis. You cannot recover missed notifications or historical order book snapshots this way. The 50 values on each feature row are computed from completed bars on export. A feature stays blank until its window is available.

The ZIP includes a field guide. Look for signals.csv, features.csv, outcomes.csv, minutes.csv, quotes.jsonl, timings.csv, activity.jsonl, decisions.jsonl, live_positions.jsonl and simulated_positions.csv. Keep comparisons and future outcomes separate. Even without recorded calls, the regular trading-day export can show the comparison basket. Look for gaps in the five-minute notification listener checks before interpreting a quiet day. The 12-stock comparison group covers part of the NSE universe. This release cannot scan the entire exchange for independent orders or learn its own trading rules.

## Trading rules

A qualifying BUY opens a long. A matching Book Profit SELL requests a long exit even if trailing has started. By default, after the exit and zero net MIS shares are confirmed, the same fresh SELL can start a short. A direct bearish release can open a short. Book Profit on a direct short covers it. Independent long and short positions in one stock are available only in simulation.

With reversal on, each direction gets half the stock budget. A ₹20,000 setting means up to ₹10,000 for the long and up to ₹10,000 for its replacement short. A direct bearish entry can use the full stock budget. Multiple stocks can trade at once. The ceiling applies to entry sizing per stock. Losses and execution prices can differ from the plan.

Each side uses a 2% initial broker stop-limit from the average fill price. The phone follows the executable bid for a long and ask for a short. The first profit trigger is +0.50% and each completed +0.10 percentage point advances the requested stop, with exchange tick rounding. Groww must confirm the new trigger. The phone must stay connected for further changes. There is a gap between entry execution and confirmed protection. Fast moves, delayed prices or rejected orders can leave a position exposed. Trigger levels do not guarantee execution or net profit.

After 15:00 IST the live session allows exits only. At 15:10 IST the monitor starts requesting intraday closure. Turning Real money off pauses new entries. Existing app trades still require monitoring. Exit all live trades requests exits for app-owned trades only. Always verify positions, pending orders and cancellations in Groww, especially after warnings or connection loss. Never run competing order automation in the same account.

## Build and checks

The dedicated GitHub workflow uses Java 17, Gradle 8.9 and Android SDK 35. It runs checks/run.sh, Android JVM tests, a non-debuggable release build, APK signature verification, package checks and SHA-256 verification. Test doubles stay outside the release APK. No account credentials are embedded or supplied to CI.
