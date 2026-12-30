# Multify Simple 2.4.0

Install Multify-Intraday-2.4.0-simple.apk. It uses the independent Android package com.multify.intraday.simple24. The build is non-debuggable and signed by the CI debug key. No previous installation needs to be removed. Credentials and Android permissions stay with their original installation. Leave any existing protection or open broker positions under their original supervision.

## Using the app

1. In Home, select Connect Groww. Enter the TOTP token, TOTP secret and registered static IP on the phone. Save & connect encrypts them locally and checks the connection. You can use a daily token instead.
2. Allow notification access for Multify Simple 2.4 alerts. Set the budget with the wallet icon. The sliders icon controls whether to open a short on BUY and whether to start a short on SELL. Only the latter is enabled by default.
3. Turn on Follow Multify alerts. Only fresh eligible alerts can start simulated trades. Pausing blocks new entries and keeps monitoring open trades while quotes remain available. Check Alerts for each decision and Trades for closed positions.

The saved Groww screen shows a masked Saved label for each stored item. Edit only the fields you need to change. Blank edits keep the earlier values. Sign-in status is separate. An IP comparison with api.ipify.org is performed without sending Groww credentials to that service.

## Fixed rules

BUY starts a simulated long. The optional short opens on the same quote. When a short can overlap the long, half the stock budget is reserved for each side. SELL means a matching Multify Book Profit alert. It closes an unarmed long, keeps a trailing long under its own stop and opens a short by default if one is absent. The short keeps its half after a long exits. A new short checks the actual intended share count. On low depth or wide spread, an exit proceeds independently while the short may wait up to three seconds for an eligible quote. An existing short is never doubled. A separate bearish release starts a short and a matching Book Profit can cover it. Alerts before the switch, duplicates, unknown sources and stale quotes cannot start trades.

Both directions start with a fixed 2% stop. The reference is the quantity-weighted average entry of each side. A profit of 0.50% sets the first floor. Every completed 0.10 percentage point adds one step. A gap is recorded at the next eligible executable quote. The displayed floor is a trigger level before fees, never a guarantee.

## Price and order checks

Allow trade warnings for updates about interrupted monitoring or skipped signals. The app tries the Groww market-depth and equity order feeds on the registered connection. REST quotes provide a fallback. Groww order updates prompt a read-only comparison of open MIS quantities with pending broker stop orders. The app cannot create stops or manage real orders. Always review the actual order status in Groww.

## Release status

The APK simulates trades from Groww bid and ask quotes. It cannot send real orders, protect a Groww position or guarantee a fill price. One Groww MIS position nets trades in the same symbol. Independent long and short positions only exist in the simulator. Restarting the process pauses new entries. Missing network, session expiry, OS suspension and API delays can interrupt monitoring.

The dedicated GitHub workflow uses JDK 17, Gradle 8.9 and Android SDK 35. It runs checks/run.sh, the Android JVM tests and assembleRelease, verifies the APK signature and identity and publishes a single APK with its checksum.
