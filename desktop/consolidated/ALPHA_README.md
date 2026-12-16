# Phayra Alpha — local credentials and recovery

The desktop research workstation supports one local Alpha Groww API key/secret solely for an explicit authentication health check. Run:
  python3 credentials.py setup
  python3 credentials.py status
  python3 credentials.py check
The token is discarded; this desktop check does not create a persistent broker session, fetch live quotes or submit orders. Credentials remain in ~/Library/Application Support/PhayraConsolidated/credentials.local.json with restrictive permissions. Never commit credentials or private archives.

Optional desktop --auth-daily schedules one API-key approval-checksum request per IST weekday after 08:30, with no automatic retry. This is NOT the Android soft-token/TOTP flow.

Android v10.1.0 retains its existing TOTP generator and morning authentication worker. WorkManager nominally starts the trading service at 08:45 IST weekdays; the foreground service checks once per minute within 06:10–09:00 IST. One attempt per account/day is persisted before network dispatch. Android may defer work when force-stopped, background-restricted or offline; failed authentication requires manual recovery. Verify broker profile and authentication state in the Android app.

The desktop autonomous engineering agent uses GitHub CLI authorization, local Ollama and the phayra-agent issue label. It can generate new files and open draft PRs only. It cannot access Groww credentials or modify Android trading/execution code. Public learning synchronization excludes raw account logs, holdings, orders, GTT IDs and credentials.
