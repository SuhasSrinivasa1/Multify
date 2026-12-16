# Phayra Intelligence — Workstation UI update

This release changes the presentation, not the frozen strategies or trading thresholds. It is a research website; live market scanning, orders, GTT, full Fixed parity and independent trading agents remain unavailable.

## Install / update
Stop the previous foreground service with Control-C. If previously installed as a login service, run `python3 service-intelligence.py uninstall` in its original folder. Extract the new ZIP into Downloads, then:

```sh
cd ~/Downloads/Phayra-Studio
bash install-intelligence.command --watch-github --news
```

Open http://127.0.0.1:8765/. Username admin. Existing password and databases are reused from `~/Library/Application Support/PhayraConsolidated`. Do not delete that folder. Read the password locally with `cat "$HOME/Library/Application Support/PhayraConsolidated/website-password.txt"`. Do not share it.

## Local Groww configuration (no Apple Keychain)
Run `python3 credentials.py setup --account alpha` from the extracted folder. Hidden terminal prompts write the actual values directly into `~/Library/Application Support/PhayraConsolidated/credentials.local.json` (mode 0600). This is plaintext on your disk, not encrypted; use FileVault / encrypted backups and keep it outside Git. Never commit it or include it in support exports. You can edit it directly using `nano` and preserve mode 0600. System & access displays only configured/not configured. No credentials are passed to browser, agents, research reports or GitHub.

`python3 credentials.py check --account alpha` performs a single explicit token-authentication request to Groww's documented approval endpoint, discards the token and prints only a status. No orders or quote requests are made. Only Alpha is supported. Groww requires daily approval even when a key and secret are stored. The optional `--auth-daily` flag schedules one check per IST weekday after 08:30; the check and does not wire a live trading adapter into the research website.

## GitHub and autonomy
The website retains its local admin login. GitHub access remains via `gh auth login` and your authorized designated public knowledge repository; use `--knowledge-repo SuhasSrinivasa1/Phayra-Knowledge` for structured learning sync. `--ollama-model MODEL_NAME` enables the optional local LLM. Both flags can be combined with the install command. Do not grant the model unrestricted GitHub or broker credentials or run as root. No Apple system permissions are required. The public aggregate allowlist gate remains in place. The new UI is server-rendered, self-contained, uses no external fonts/assets or JavaScript, and is protected by the existing loopback authentication. The older benchmark page remains at /baseline.

## Views
Overview, Fixed, Working Range, Candle research, News, Equity & FII/DII, Learning, Benchmarks, System & access. Fixed recommendation details expand on demand; counts and slots are explicitly historical and missing data is not fabricated. Time displays are IST. News rows and unvalidated notes are escaped, never executable.
