#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
javac -d "$out" app/src/main/java/com/multify/intraday/{ShadowEngine,SignalParser}.java checks/CoreChecks.java
java -cp "$out" com.multify.intraday.CoreChecks
