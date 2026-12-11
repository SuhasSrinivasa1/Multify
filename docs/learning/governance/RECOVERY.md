# Disaster recovery and rollback runbook

1. Identify active branch and exact source SHA; preserve original source baseline and learning corpus. The default main is older. Clone/fetch full history, verify source lock and learning gate. Recover dependency/tool versions from pinned build files. Verify external generated assets separately.
2. If broker exposure exists, do not uninstall/stop the only active protection monitor blindly. Use operator/broker verification of holdings, pending orders, fills, GTT and unprotected states. Do not create orders during recovery tests.
3. Preserve local backups, app settings and private original archives; record SHA-256, sizes, schemas, rows, provenance. Verify research restore in isolated test installation. Do not assume Daily Top Five or Room state is covered by a research ZIP.
4. Use GOLDEN_APKS.json to locate the exact archived binary in private durable storage or still-available CI artifact. Reverify package, version, signer and hash. CI artifact retention is limited; GitHub metadata is not binary escrow. Rebuilding may generate a different signer/hash.
5. Keep one authenticated trading engine at a time; separate TEST packages cannot update production in place. Keep AutoBuy off during validation; restore only operator-approved safe settings after reconciliation.
6. Run all applicable gates, device and broker acceptance separately; document recovery results and gaps. If no verified rollback exists, preserve data and escalate instead of inventing an upgrade path.

Do not publish tokens, passwords, TOTP, private keys, holdings, order identifiers or private backups to the public repo. Use approved private backup storage. This is a runbook, not a completed disaster recovery exercise.
