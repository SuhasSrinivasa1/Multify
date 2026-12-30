#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
javac -d "$out" app/src/main/java/com/multify/intraday/{Actions,StepStop,GrowwLogin,Ticket,QuoteQueue,ShadowEngine,SignalParser,Rules,Safety}.java checks/*.java
for suite in CoreChecks RiskChecks RoutingChecks BrokerChecks StepChecks; do java -cp "$out" com.multify.intraday.$suite; done
if grep -RE 'order(-advance)?/(create|modify|cancel)' app/src/main/java; then exit 1; fi
python3 -B tools/test_observe.py
