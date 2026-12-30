# Multify Intraday 3.0.0

Multify 3 can send real NSE cash intraday orders to Groww. The Real money switch starts off. Installing the APK, signing in, granting notification access and switching on simulation never authorize real entries.

## Set up

1. Install Multify-Intraday-3.0.0.apk. Android treats com.multify.intraday.live3 as a separate app. The workflow uses a temporary personal signing key for this build. Future builds signed with different keys cannot replace it in place. Preserve any active order supervision before changing installations.
2. Use Connect Groww on the phone. Enter the TOTP token, Base32 secret and registered fixed IP, or use the daily token option. Saved values are masked. Reconnect on the same network as needed. The IP comparison uses api.ipify.org without sending the Groww login there.
3. Allow Android notification access for Multify 3 alerts and allow trade warnings. Set the budget using the wallet. Review stock overrides and the Open a short on SELL option. Disable simultaneous simulated entries for live use.
4. Keep real trading off until a broker-approved test verifies the complete entry, partial fill, stop placement and amendment, cancellation and restart path. The automated suite uses a test broker. It cannot validate your actual account. The on-device verification switch records your confirmation for this activation. It cannot inspect external test results.
5. Once verified, use Real money and Enable real orders today on the registered network during normal entry hours, 09:15 to before 15:00 IST. Check the mode line and account alerts. Existing notifications and previously missed orders are never replayed into live trading.

## Trading rules

A qualifying BUY opens a long. A matching Book Profit SELL requests a long exit even if trailing has started. By default, after the exit and zero net MIS shares are confirmed, the same fresh SELL can start a short. A direct bearish release can open a short. Book Profit on a direct short covers it. Independent long and short positions in one stock are available only in simulation.

With reversal on, each direction gets half the stock budget. A ₹20,000 setting means up to ₹10,000 for the long and up to ₹10,000 for its replacement short. A direct bearish entry can use the full stock budget. Multiple stocks can trade at once. The ceiling applies to entry sizing per stock. Losses and execution prices can differ from the plan.

Each side uses a 2% initial broker stop-limit from the average fill price. The phone follows the executable bid for a long and ask for a short. The first profit trigger is +0.50% and each completed +0.10 percentage point advances the requested stop, with exchange tick rounding. Groww must confirm the new trigger. The phone must stay connected for further changes. There is a gap between entry execution and confirmed protection. Fast moves, delayed prices or rejected orders can leave a position exposed. Trigger levels do not guarantee execution or net profit.

After 15:00 IST the live session allows exits only. At 15:10 IST the monitor starts requesting intraday closure. Turning Real money off pauses new entries. Existing app trades still require monitoring. Exit all live trades requests exits for app-owned trades only. Always verify positions, pending orders and cancellations in Groww, especially after warnings or connection loss. Never run competing order automation in the same account.

## Build and checks

The dedicated GitHub workflow uses Java 17, Gradle 8.9 and Android SDK 35. It runs checks/run.sh, Android JVM tests, a non-debuggable release build, APK signature verification, package checks and SHA-256 verification. Test doubles stay outside the release APK. No account credentials are embedded or supplied to CI.
