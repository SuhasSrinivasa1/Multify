#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
command -v python3 >/dev/null || { echo "Install Python 3.10+ first."; exit 1; }
python3 -c 'import sys; assert sys.version_info >= (3,10), "Python 3.10+ required"'
python3 -m unittest -v test_phayra.py
echo "Open http://127.0.0.1:8765 in your browser. Keep this Terminal open."
exec python3 phayra.py --watch-github "$@"
