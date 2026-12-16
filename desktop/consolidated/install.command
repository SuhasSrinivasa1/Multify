#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
python3 -c 'import sys; assert sys.version_info >= (3,10), "Python 3.10+ required"'
python3 -m unittest -v test_consolidated.py
HOME_DIR="$HOME/Library/Application Support/PhayraConsolidated"
mkdir -p "$HOME_DIR/inbox" "$HOME_DIR/reference"
if [ -d private_evidence ]; then
  for f in private_evidence/*.zip; do
    [ -f "$f" ] || continue
    case "$f" in *Historical_Reference_Pack*) if [ ! -e "$HOME_DIR/reference/$(basename "$f")" ]; then cp "$f" "$HOME_DIR/reference/"; fi ;; *) if [ ! -e "$HOME_DIR/inbox/$(basename "$f")" ]; then cp "$f" "$HOME_DIR/inbox/"; fi ;; esac
  done
fi
echo "Open http://127.0.0.1:8765 in your browser; Control-C stops the service."
exec python3 consolidated.py "$@"
