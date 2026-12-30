# Multify Intraday 2.2.0 Control

Live → Alert actions configures the LONG and SHORT on BUY independently. Both on splits the per-stock cash ceiling equally. Both off records only. The default is long only and close on Book Profit. A separate switch enables a new study after closing a matched long campaign. An independently bearish paid release has its own switch. All trading is simulated. Use Budget to set the default and optional symbol overrides. New stops can be fixed or trailing. A hard stop always remains. Pausing new entries leaves exits active while quote sampling runs.

Install only Multify-Intraday-2.2.0-control.apk. Its app label is Multify Control and its package is com.multify.intraday.control. The single APK is non-debuggable and signed with a CI debug key. It installs independently of older editions. Do not remove an app managing positions or unexported data. To migrate an earlier shadow journal, export the encrypted backup from that app and restore into an empty journal before granting notification access. Disable duplicate shadow sampling. Credentials and Android permissions stay separate.

## Connect the phone

1. Open Live → Groww & real trading → Connect Groww from the registered network. Choose the original Trader Pro login with the Groww TOTP token, Base32 secret and registered IP. Daily access tokens and a key with a six-digit code are also supported. Complete any daily approval required by Groww. Enter secrets only on your own phone. The TOTP pair and IP are saved encrypted only if requested. Use Settings → Disarm and forget session to clear them.
2. Open Signals → Notification access. Select the listener belonging to Multify Control. Under Live → Alert actions select a single LONG or a direct bearish release and enable matching exits. The budget icon sets per-stock limits. Dual and counter positions remain separate simulated experiments.
3. Check Groww account reads the profile, margin, positions and today's standard CASH and active OCO order lists. Check new Multify alerts repeats checks on new notifications and gets a quote and a margin estimate. It shows a draft or the reason for skipping on Live. Quotes can arrive too late. No funds are reserved. The API key and session never go to ipify. The phone IP comparison is separate from broker approval.
4. Start sampling in Settings for simulated entries and trailing exits. The broker check switch works separately. No simulator or account read can turn on real orders. The release gate stays locked pending broker-confirmed integration and protection checks. This APK cannot place, amend or cancel orders or protect positions. Use Groww to manage actual exposure.

## Build

Use JDK 17, Gradle 8.9, Android SDK 35 and Build Tools 35.0.0. Run `bash checks/run.sh` and `gradle --no-daemon :app:testDebugUnitTest :app:assembleRelease` here. The workflow verifies package, version, non-debuggability, APK Signature Scheme v2 and SHA-256. Each ephemeral signing certificate can differ.

Export an encrypted backup from Settings before changing devices. Keep the passphrase separate. Restore into an empty journal. Credentials are excluded. Imported research stays private. Do not commit logs, private datasets or credentials.
