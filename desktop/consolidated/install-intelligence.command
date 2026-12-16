#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
umask 077
python3 -c 'import sys; assert sys.version_info >= (3,10), "Python 3.10+ required"'
python3 -m unittest -v test_consolidated.py test_intelligence.py test_workstation.py test_evidence.py test_benchmark.py test_engineering.py test_fine_tune.py test_learning_corpus.py test_android_archive_ingest.py test_research_archive.py
HOME_DIR="$HOME/Library/Application Support/PhayraConsolidated"
mkdir -p "$HOME_DIR/inbox" "$HOME_DIR/reference"
if [ -d private_evidence ]; then
  for f in private_evidence/*.zip; do
    [ -f "$f" ] || continue
    case "$f" in *Historical_Reference_Pack*) if [ ! -e "$HOME_DIR/reference/$(basename "$f")" ]; then cp "$f" "$HOME_DIR/reference/"; fi ;; *) if [ ! -e "$HOME_DIR/inbox/$(basename "$f")" ]; then cp "$f" "$HOME_DIR/inbox/"; fi ;; esac
  done
fi
exec python3 intelligence.py --watch-github --news --benchmark --ollama-auto --autonomous-engineering --fine-tune "$@"
