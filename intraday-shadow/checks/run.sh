#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
javac -d "$out" app/src/main/java/com/multify/intraday/{ReviewReplay,DayRisk,BrokerWindow,MarketStudy,ResearchFeatures,PatternLab,Actions,StepStop,GrowwLogin,Ticket,QuoteQueue,ShadowEngine,SignalParser,Rules,Safety}.java checks/*.java
for suite in CoreChecks RiskChecks RoutingChecks BrokerChecks StepChecks MarketChecks PaceChecks DailyChecks ReviewChecks; do java -cp "$out" com.multify.intraday.$suite; done
# One authenticated writer, with no background order retries or independent exit senders.
writers=$(grep -rlE 'order(-advance)?/(create|modify|cancel)' app/src/main/java)
test "$writers" = "app/src/main/java/com/multify/intraday/GrowwOrders.java"
grep -q 'setFixedLengthStreamingMode' "$writers"
grep -q 'api.currentIp()' "$writers"
python3 -B tools/test_observe.py
