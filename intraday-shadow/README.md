# Multify Intraday 2.1.0 Shadow

Live → Alert actions configures the LONG and SHORT on BUY independently. Both on splits the per-stock cash ceiling equally. Both off records only. The default is long only and close on Book Profit. A separate switch enables a new study after closing a matched long campaign. An independently bearish paid release has its own switch. All trading is simulated. Use Budget to set the default and optional symbol overrides. New stops can be fixed or trailing. A hard stop always remains. Pausing new entries leaves exits active while quote sampling runs.

The standard artifact keeps the original package. The preview APK uses com.multify.intraday.shadow.preview for installation alongside an older version. Both use the same source and new debug key. Use only one for collection at a time. Turn off sampling on the old installation. Use its encrypted backup to restore into a clean preview before granting notification access if desired. Credentials and Android permissions are separate.

This independent Android app uses package `com.multify.intraday.shadow`. It cannot place, amend or cancel broker orders. The simulator has no connection to Groww. Never rely on this app to protect account positions.

Use JDK 17, Gradle 8.9, Android SDK 35 and Build Tools 35.0.0. Run `bash checks/run.sh` and `gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug` here. The dedicated workflow checks identity and APK Signature Scheme v2 and publishes a debug APK with its checksum. A new debug certificate may prevent an in-place update.

With no credentials the replay desk and notification journal work offline. Grant notification access to capture the exact paid source. Only opt in to read-only quotes after verifying the session and network. Enter a daily token or approved key and current six-digit TOTP on the device. Never enter the seed. Quote snapshots depend on process uptime, feed entitlement and connectivity. Experiments are hypothetical and include estimated costs. All parameters require review.

Export an encrypted backup from Settings before changing devices. Keep the passphrase separate. Restore into an empty journal. Credentials are excluded. Imported research stays private. Do not commit logs, private datasets or credentials.
