#!/usr/bin/env python3
"""Fail closed if the exact approved runtime/research source snapshot drifts."""
import json
import pathlib
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parents[3]
MANIFEST = pathlib.Path(__file__).with_name("source-manifest.json")
BASELINE = "0ac46360b4522b120c1808f4873c8d2377992e0e"
PREFIXES = ["app/src/main/","backend/app/","tools/"]
EXACT = ["app/build.gradle.kts","build.gradle.kts","gradle.properties","settings.gradle.kts","backend/requirements.txt","backend/Dockerfile","backend/docker-compose.yml","FIXED_FINAL_LOCK.gitsha","FIXED_INPUT_SEMANTICS_V772.gitsha","scripts/verify_v8323_fixed_lock.py"]

def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT)

def in_scope(path):
    return path in EXACT or any(path.startswith(p) for p in PREFIXES)

def tree(ref):
    entries = {}
    for row in git("ls-tree", "-r", "-z", ref).split(b"\0"):
        if not row:
            continue
        meta, raw_path = row.split(b"\t", 1)
        mode, typ, oid = meta.decode("ascii").split()
        path = raw_path.decode("utf-8")
        if in_scope(path):
            entries[path] = (mode, oid)
    return entries

def differences(expected, actual):
    return sorted((p, "ADDED" if p not in expected else
                   "REMOVED" if p not in actual else "CHANGED")
                  for p in expected.keys() | actual.keys()
                  if expected.get(p) != actual.get(p))

# Owner-approved 2026-12-11 research preview. Original baseline remains intact.
REVISION = "e91a51bc35207f03d2da848f06d167dbd28dcd0c"
APPROVED = set(["app/build.gradle.kts","app/src/main/java/com/multify/traderpro/engine/IntelligencePreviewPolicy.kt","app/src/main/java/com/multify/traderpro/data/repository/IntelligencePreviewRepository.kt","app/src/main/java/com/multify/traderpro/ui/screens/TraderViewModel.kt","app/src/main/java/com/multify/traderpro/ui/screens/DailyTopFiveScreen.kt"])

# Owner-authorized 2026-12-14 research TEST, exact delta against previous approved overlay.
# Original baseline and v9078 overlay checks remain mandatory.
PERFORMANCE_TEST_REVISION = "a9ec5472e95d408721192d346d40c1cb89b173f1"
PERFORMANCE_TEST_APPROVED = set(["app/src/main/java/com/multify/traderpro/engine/NseEquitySessionCalendar.kt","app/src/main/java/com/multify/traderpro/worker/TradingSessionStartWorker.kt","app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt","app/src/main/java/com/multify/traderpro/service/TradingEngineService.kt","app/build.gradle.kts"])

# Explicit user-authorized Candle Research TEST; all previous revision checks retained.
CANDLE_TEST_REVISION = "c67ab804cfb673621ce65b93bfa114b890f86790"
CANDLE_TEST_APPROVED = set(["app/build.gradle.kts","app/src/main/java/com/multify/traderpro/engine/CandleResearchPolicy.kt","app/src/main/java/com/multify/traderpro/data/repository/CandleResearchStore.kt","app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt","app/src/main/java/com/multify/traderpro/service/TradingEngineService.kt","app/src/main/java/com/multify/traderpro/ui/screens/TraderViewModel.kt","app/src/main/java/com/multify/traderpro/ui/screens/FixedLiteApp.kt","app/src/main/java/com/multify/traderpro/ui/screens/CandleResearchScreen.kt"])

# Explicitly requested correction TEST; earlier exact snapshots still checked.
CANDLE_NEWS_REVISION = "a02ae90ea38e2f4d0b899696b72b9376a00c0c34"
CANDLE_NEWS_APPROVED = set(["app/build.gradle.kts","app/src/main/java/com/multify/traderpro/engine/CandleResearchPolicy.kt","app/src/main/java/com/multify/traderpro/data/repository/CandleResearchStore.kt","app/src/main/java/com/multify/traderpro/ui/screens/CandleResearchScreen.kt","app/src/main/java/com/multify/traderpro/data/repository/LiveNewsIntelligence.kt","app/src/main/java/com/multify/traderpro/data/repository/ForecastNewsMonitor.kt","app/src/main/java/com/multify/traderpro/service/TradingEngineService.kt"])

# Owner-authorized isolated swing entry alert TEST; prior snapshots remain immutable.
SWING_ALERT_TEST_REVISION = "ac16b2ac5937d6fb19b54aa04c8b6e09c34c9df2"
SWING_ALERT_TEST_APPROVED = set(["app/build.gradle.kts","app/src/main/java/com/multify/traderpro/engine/SwingEntryAlertPolicy.kt","app/src/main/java/com/multify/traderpro/data/repository/SwingEntryAlertJournal.kt","app/src/main/java/com/multify/traderpro/data/repository/EquityEodResearchRepository.kt","app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt","app/src/main/java/com/multify/traderpro/ui/screens/EquityResearchScreens.kt"])

# Explicit user-authorized evidence/reliability TEST; all earlier snapshots remain immutable.
EVIDENCE_TEST_REVISION = "5216980bc016612969785e590ff9f9e0cdf78f45"
EVIDENCE_TEST_APPROVED = set(["app/build.gradle.kts","app/src/main/java/com/multify/traderpro/engine/PublicationOutcomeEvidencePolicy.kt","app/src/main/java/com/multify/traderpro/engine/FixedSampledOutcomeResearchPolicy.kt","app/src/main/java/com/multify/traderpro/engine/CandleOutcomeAccountingPolicy.kt","app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt","app/src/main/java/com/multify/traderpro/data/logging/FixedMarketPathTelemetry.kt","app/src/main/java/com/multify/traderpro/service/TradingEngineService.kt","app/src/main/java/com/multify/traderpro/data/repository/CandleResearchStore.kt","app/src/main/java/com/multify/traderpro/ui/screens/CandleResearchScreen.kt","app/src/main/java/com/multify/traderpro/data/repository/ForecastNewsMonitor.kt","app/src/main/java/com/multify/traderpro/data/network/GrowwApiUsageLedger.kt","app/src/main/java/com/multify/traderpro/data/network/GrowwHotDataCacheInterceptor.kt"])

# Explicitly requested v9.0.84 research reliability TEST; previous locks remain mandatory.
RELIABILITY_TEST_REVISION = "71bcfe5f1ddbdcb78d69606a52c8695700dea22c"
RELIABILITY_TEST_APPROVED = set(["app/build.gradle.kts","app/src/main/java/com/multify/traderpro/data/network/ResearchLtpBatchJournal.kt","app/src/main/java/com/multify/traderpro/data/network/GrowwHotDataCacheInterceptor.kt","app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt","app/src/main/java/com/multify/traderpro/data/repository/CandleResearchStore.kt","app/src/main/java/com/multify/traderpro/service/TradingEngineService.kt","app/src/main/java/com/multify/traderpro/data/repository/EquityEodResearchRepository.kt","app/src/main/java/com/multify/traderpro/data/repository/ForecastNewsSymbolResolutionPolicy.kt","app/src/main/java/com/multify/traderpro/data/repository/ForecastNewsMonitor.kt","app/src/main/java/com/multify/traderpro/data/network/BrokerWireAuditInterceptor.kt"])

# Explicit owner-authorized v9.0.85 independent Candle Intelligence TEST.
CANDLE_INDEPENDENCE_REVISION = "2fa1c71ca7a8b2436fd917d5e021c7852f7d69a7"
CANDLE_INDEPENDENCE_APPROVED = set([
    "app/build.gradle.kts",
    "app/src/main/java/com/multify/traderpro/engine/CandleMarketDiscoveryPolicy.kt",
    "app/src/main/java/com/multify/traderpro/data/repository/CandleMarketDiscoveryStore.kt",
    "app/src/main/java/com/multify/traderpro/engine/CandleResearchPolicy.kt",
    "app/src/main/java/com/multify/traderpro/data/repository/CandleResearchStore.kt",
    "app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt",
    "app/src/main/java/com/multify/traderpro/service/TradingEngineService.kt",
    "app/src/main/java/com/multify/traderpro/ui/screens/CandleResearchScreen.kt"
])

# Owner-authorized v9.0.86 historical Candle context and Working Range reliability TEST.
CANDLE_HISTORY_REVISION = "72c27f0dd6b65ad58630e4e5d8459d6d77bd930a"
CANDLE_HISTORY_APPROVED = set([
    "app/build.gradle.kts",
    "app/src/main/java/com/multify/traderpro/engine/CandleHistoryPolicy.kt",
    "app/src/main/java/com/multify/traderpro/data/repository/CandleHistoryCache.kt",
    "app/src/main/java/com/multify/traderpro/engine/CandleResearchPolicy.kt",
    "app/src/main/java/com/multify/traderpro/data/repository/CandleResearchStore.kt",
    "app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt",
    "app/src/main/java/com/multify/traderpro/service/TradingEngineService.kt",
    "app/src/main/java/com/multify/traderpro/ui/screens/CandleResearchScreen.kt",
    "app/src/main/java/com/multify/traderpro/data/logging/WorkingRangeRecommendationStore.kt",
    "app/src/main/java/com/multify/traderpro/engine/WorkingRangeEvidenceGate.kt"
])

# Owner-authorized presentation-only clarification; all execution policy stays frozen.
PORTFOLIO_DISPLAY_REVISION = "d02353f131ff9454316283ca919d355e1c5a260b"
PORTFOLIO_DISPLAY_APPROVED = set([
    "app/src/main/java/com/multify/traderpro/ui/screens/PortfolioIntelligenceScreen.kt",
    "app/src/main/java/com/multify/traderpro/ui/screens/FixedLiteApp.kt"
])

# Owner-authorized manual MIS fill-based target only; automated strategies remain frozen.
MANUAL_MIS_TARGET_REVISION = "a53aa26e856c1ee6aed727fc1290b6a8148c23a9"
MANUAL_MIS_TARGET_APPROVED = set([
    "app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt",
    "app/src/main/java/com/multify/traderpro/engine/ManualShortIntradayPolicy.kt",
    "app/src/main/java/com/multify/traderpro/engine/ManualMisTargetPolicy.kt",
    "app/src/main/java/com/multify/traderpro/ui/screens/FixedLiteApp.kt"
])

# Delivery identity only; no additional runtime change.
MANUAL_TRADE_DELIVERY_REVISION = "f4e38e65d5ce6bf7368768a33b60192764ef4c58"
MANUAL_TRADE_DELIVERY_APPROVED = {"app/build.gradle.kts"}

# Owner-authorized v10.0.0 presentation TEST; all older exact snapshots remain mandatory.
CLARITY_REVISION = "c80c874eb1de803e8f969e7f48b32b7f15f3a46b"
CLARITY_APPROVED = set([
    "app/build.gradle.kts",
    "app/src/main/java/com/multify/traderpro/ui/screens/CandleResearchScreen.kt",
    "app/src/main/java/com/multify/traderpro/ui/screens/DailyTopFiveScreen.kt",
    "app/src/main/java/com/multify/traderpro/ui/screens/EquityResearchScreens.kt",
    "app/src/main/java/com/multify/traderpro/ui/screens/FixedLiteApp.kt",
    "app/src/main/java/com/multify/traderpro/ui/screens/InstitutionalResearchScreen.kt",
    "app/src/main/java/com/multify/traderpro/ui/screens/PortfolioIntelligenceScreen.kt"
])

# Owner-authorized research continuity TEST. Fixed canonical region is also
# checked byte-for-byte against the previous accepted source in CI.
RESEARCH_CONTINUITY_REVISION = "1525c1a2deec1f583c7d64b1610ac4028ea4643a"
RESEARCH_CONTINUITY_APPROVED = set([
    "app/build.gradle.kts",
    "app/src/main/java/com/multify/traderpro/data/repository/CandleHistoryCache.kt",
    "app/src/main/java/com/multify/traderpro/data/repository/DailyTopFivePortableBackup.kt",
    "app/src/main/java/com/multify/traderpro/data/repository/DailyTopFiveRepository.kt",
    "app/src/main/java/com/multify/traderpro/data/repository/EquityEodResearchRepository.kt",
    "app/src/main/java/com/multify/traderpro/data/repository/ForecastNewsJournal.kt",
    "app/src/main/java/com/multify/traderpro/data/repository/LiveNewsIntelligence.kt",
    "app/src/main/java/com/multify/traderpro/data/repository/SectionWatchJournal.kt",
    "app/src/main/java/com/multify/traderpro/data/repository/SwingEntryAlertJournal.kt",
    "app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt",
    "app/src/main/java/com/multify/traderpro/engine/IndependentRangeShadowPolicy.kt",
    "app/src/main/java/com/multify/traderpro/engine/SectionDailyOutcomePolicy.kt",
    "app/src/main/java/com/multify/traderpro/ui/screens/PortfolioIntelligenceScreen.kt",
    "app/src/main/java/com/multify/traderpro/ui/screens/SectionResultsScreen.kt"
])

# Owner explicitly authorized morning TOTP; earlier snapshots remain mandatory.
MORNING_AUTH_REVISION = "757a32eb60339290467fea09438c7cc2d67f8b68"
MORNING_AUTH_APPROVED = set(["app/build.gradle.kts","app/src/main/java/com/multify/traderpro/engine/MorningAuthenticationPolicy.kt","app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt","app/src/main/java/com/multify/traderpro/service/TradingEngineService.kt"])

# Owner-approved portfolio research and display; previous runtime locks remain.
PORTFOLIO_V2_REVISION = "e0dad59287238bbfb8f617402aa7939b048384e8"
PORTFOLIO_V2_APPROVED = set(["app/build.gradle.kts","app/src/main/java/com/multify/traderpro/engine/PortfolioShadowPolicy.kt","app/src/main/java/com/multify/traderpro/data/repository/EquityEodResearchRepository.kt","app/src/main/java/com/multify/traderpro/data/repository/PortfolioShadowResearch.kt","app/src/main/java/com/multify/traderpro/ui/screens/PortfolioIntelligenceScreen.kt","app/src/main/java/com/multify/traderpro/ui/screens/TraderViewModel.kt"])

# Owner explicitly authorized immediate display; canonical strategy and execution remain frozen.
FIXED_DISPLAY_REVISION = "db70a4546cca0d5e8ead55b275242b37856cb597"
FIXED_DISPLAY_APPROVED = set(["app/build.gradle.kts","app/src/main/java/com/multify/traderpro/engine/FixedImmediateDisplayPolicy.kt","app/src/main/java/com/multify/traderpro/data/repository/FixedRecommendationStore.kt","app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt","app/src/main/java/com/multify/traderpro/ui/screens/TraderViewModel.kt","app/src/main/java/com/multify/traderpro/ui/screens/FixedLiteApp.kt"])

# Owner-approved bounded timing research; unchanged production Fixed model.
FIXED_TIMING_SHADOW_REVISION = "b399a1b0e6c3a42aa438c90ff158eeaa5892db76"
FIXED_TIMING_SHADOW_APPROVED = set(["app/build.gradle.kts","app/src/main/java/com/multify/traderpro/engine/FixedTimingShadowPolicy.kt","app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt","app/src/main/java/com/multify/traderpro/service/TradingEngineService.kt"])

# Owner-approved single Alpha research scheduling and Range presentation.
ALPHA_ONLY_RESEARCH_REVISION = "275439b47ea5161db8b66927d447ea633e0f317e"
ALPHA_ONLY_RESEARCH_APPROVED = set(["app/build.gradle.kts","app/src/main/java/com/multify/traderpro/data/logging/WorkingRangeRecommendationStore.kt","app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt","app/src/main/java/com/multify/traderpro/engine/IndependentRangeShadowPolicy.kt","app/src/main/java/com/multify/traderpro/engine/RangeTimingResearchPolicy.kt","app/src/main/java/com/multify/traderpro/service/TradingEngineService.kt","app/src/main/java/com/multify/traderpro/ui/screens/CandleResearchScreen.kt","app/src/main/java/com/multify/traderpro/ui/screens/FixedLiteApp.kt","app/src/main/java/com/multify/traderpro/ui/screens/TraderViewModel.kt"])

# Owner explicitly authorized single-direction Candle research; previous exact overlays remain mandatory.
CANDLE_ONE_SIDE_REVISION = "231dc87503fd6ce0bf92b9d43449b42c8b696223"
CANDLE_ONE_SIDE_APPROVED = set(["app/build.gradle.kts","app/src/main/java/com/multify/traderpro/data/repository/CandleResearchStore.kt","app/src/main/java/com/multify/traderpro/engine/CandleOneSidePolicy.kt","app/src/main/java/com/multify/traderpro/service/TradingEngineService.kt","app/src/main/java/com/multify/traderpro/ui/screens/CandleResearchScreen.kt"])

# Owner-authorized v10.0.8 idle inventory polling, truthful telemetry and fail-closed BUY GTT preflight TEST.
IDLE_POLLING_REVISION = "8e5915f4b22347f9c16efb050c079add233bc2b7"
IDLE_POLLING_APPROVED = set([
    "app/build.gradle.kts",
    "app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt",
    "app/src/main/java/com/multify/traderpro/engine/BuyGttConflictPolicy.kt"
])

# Owner-requested consolidated TEST; exact source overlay, not production approval.
CONSOLIDATED_REVISION = "ff8251135097cc154b55adb0c92e585e8b311601"
CONSOLIDATED_APPROVED = set(["app/build.gradle.kts","app/src/main/java/com/multify/traderpro/MainActivity.kt","app/src/main/java/com/multify/traderpro/data/network/GrowwRateLimitInterceptor.kt","app/src/main/java/com/multify/traderpro/data/repository/CandleResearchStore.kt","app/src/main/java/com/multify/traderpro/data/repository/TradingRepository.kt","app/src/main/java/com/multify/traderpro/engine/ConsolidatedResearchPolicy.kt","app/src/main/java/com/multify/traderpro/engine/LtpAdaptivePacingPolicy.kt","app/src/main/java/com/multify/traderpro/service/TradingEngineService.kt"])

# Owner-authorized v10.1.0 research TEST. Only Android build identity changed;
# the Fixed canonical source, strategy inputs, execution and safety code remain frozen.
AUTONOMOUS_RESEARCH_REVISION = "63e890a93806f47dcfa815fc15b491cb67f6135a"
AUTONOMOUS_RESEARCH_APPROVED = {"app/build.gradle.kts"}

def main():
    m = json.loads(MANIFEST.read_text(encoding="utf-8"))
    if (m["schema"] != "phayra-strategy-source-lock-v1" or
        m["baseline_commit"] != BASELINE or
        m["scope"] != {"prefixes": PREFIXES, "exact": EXACT}):
        raise SystemExit("STRATEGY_LOCK_FAIL: baseline or scope changed")
    expected = {x["path"]: (x["mode"], x["oid"]) for x in m["entries"]}
    if len(expected) != len(m["entries"]) or expected != tree(BASELINE):
        raise SystemExit("STRATEGY_LOCK_FAIL: manifest does not match pinned Git tree")
    revised = tree(REVISION)
    approved_delta = differences(expected, revised)
    if {p for p, _ in approved_delta} != APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: revision exceeds approved research overlay")
    performance = tree(PERFORMANCE_TEST_REVISION)
    if {p for p, _ in differences(revised, performance)} != PERFORMANCE_TEST_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: performance TEST exceeds explicitly reviewed paths")
    candle = tree(CANDLE_TEST_REVISION)
    if {p for p, _ in differences(performance, candle)} != CANDLE_TEST_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: candle TEST exceeds explicit paths")
    news = tree(CANDLE_NEWS_REVISION)
    if {p for p, _ in differences(candle, news)} != CANDLE_NEWS_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: candle/news TEST exceeds explicit paths")
    swing_alert = tree(SWING_ALERT_TEST_REVISION)
    if {p for p, _ in differences(news, swing_alert)} != SWING_ALERT_TEST_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: swing alert TEST exceeds explicit paths")
    evidence = tree(EVIDENCE_TEST_REVISION)
    if {p for p, _ in differences(swing_alert, evidence)} != EVIDENCE_TEST_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: evidence TEST exceeds explicit paths")
    reliability = tree(RELIABILITY_TEST_REVISION)
    if {p for p, _ in differences(evidence, reliability)} != RELIABILITY_TEST_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: reliability TEST exceeds explicitly reviewed paths")
    candle_independence = tree(CANDLE_INDEPENDENCE_REVISION)
    if {p for p, _ in differences(reliability, candle_independence)} != CANDLE_INDEPENDENCE_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: independent Candle TEST exceeds explicitly reviewed paths")
    candle_history = tree(CANDLE_HISTORY_REVISION)
    if {p for p, _ in differences(candle_independence, candle_history)} != CANDLE_HISTORY_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: Candle history TEST exceeds reviewed paths")
    portfolio_display = tree(PORTFOLIO_DISPLAY_REVISION)
    if {p for p, _ in differences(candle_history, portfolio_display)} != PORTFOLIO_DISPLAY_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: Portfolio display exceeds reviewed paths")
    manual_mis_target = tree(MANUAL_MIS_TARGET_REVISION)
    if {p for p, _ in differences(portfolio_display, manual_mis_target)} != MANUAL_MIS_TARGET_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: Manual MIS target exceeds reviewed paths")
    delivery = tree(MANUAL_TRADE_DELIVERY_REVISION)
    if {p for p, _ in differences(manual_mis_target, delivery)} != MANUAL_TRADE_DELIVERY_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: delivery identity exceeds reviewed paths")
    clarity = tree(CLARITY_REVISION)
    if {p for p, _ in differences(delivery, clarity)} != CLARITY_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: Clarity TEST exceeds reviewed UI-only paths")
    continuity = tree(RESEARCH_CONTINUITY_REVISION)
    if {p for p, _ in differences(clarity, continuity)} != RESEARCH_CONTINUITY_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: continuity TEST exceeds reviewed paths")
    morning_auth = tree(MORNING_AUTH_REVISION)
    if {p for p, _ in differences(continuity, morning_auth)} != MORNING_AUTH_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: morning auth exceeds reviewed paths")
    portfolio_v2 = tree(PORTFOLIO_V2_REVISION)
    if {p for p, _ in differences(morning_auth, portfolio_v2)} != PORTFOLIO_V2_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: portfolio v2 exceeds reviewed paths")
    fixed_display = tree(FIXED_DISPLAY_REVISION)
    if {p for p, _ in differences(portfolio_v2, fixed_display)} != FIXED_DISPLAY_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: immediate display exceeds reviewed paths")
    fixed_timing_shadow = tree(FIXED_TIMING_SHADOW_REVISION)
    if {p for p, _ in differences(fixed_display, fixed_timing_shadow)} != FIXED_TIMING_SHADOW_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: timing shadow exceeds reviewed paths")
    alpha_only_research = tree(ALPHA_ONLY_RESEARCH_REVISION)
    if {p for p, _ in differences(fixed_timing_shadow, alpha_only_research)} != ALPHA_ONLY_RESEARCH_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: Alpha-only research exceeds reviewed paths")
    one_side = tree(CANDLE_ONE_SIDE_REVISION)
    if {p for p, _ in differences(alpha_only_research, one_side)} != CANDLE_ONE_SIDE_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: single-direction Candle research exceeds reviewed paths")
    idle_polling = tree(IDLE_POLLING_REVISION)
    if {p for p, _ in differences(one_side, idle_polling)} != IDLE_POLLING_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: idle portfolio polling TEST exceeds reviewed paths")
    consolidated = tree(CONSOLIDATED_REVISION)
    if {p for p, _ in differences(idle_polling, consolidated)} != CONSOLIDATED_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: consolidated TEST exceeds reviewed paths")
    autonomous_research = tree(AUTONOMOUS_RESEARCH_REVISION)
    if {p for p, _ in differences(consolidated, autonomous_research)} != AUTONOMOUS_RESEARCH_APPROVED:
        raise SystemExit("STRATEGY_LOCK_FAIL: v10.1.0 build identity exceeds explicitly approved paths")
    delta = differences(autonomous_research, tree("HEAD"))
    dirty = {p.decode("utf-8") for p in git("diff", "--name-only", "-z", "HEAD").split(b"\0") if p}
    dirty |= {p.decode("utf-8") for p in git("ls-files", "--others", "--exclude-standard", "-z").split(b"\0") if p}
    delta.extend((p, "WORKTREE") for p in sorted(dirty) if in_scope(p))
    if delta:
        for path, reason in delta:
            print(reason, path, file=sys.stderr)
        raise SystemExit("STRATEGY_LOCK_FAIL: explicit owner approval and a new reviewed source lock required")
    print("STRATEGY_LOCK_PASS:", len(autonomous_research), "files match approved v10.1.0 research build-identity overlay", CONSOLIDATED_REVISION, "v10.0.8 idle polling and BUY GTT safety overlay", IDLE_POLLING_REVISION, "single-direction Candle overlay", CANDLE_ONE_SIDE_REVISION, "Alpha-only research overlay", ALPHA_ONLY_RESEARCH_REVISION, "timing shadow overlay", FIXED_TIMING_SHADOW_REVISION, "immediate display overlay", FIXED_DISPLAY_REVISION, "portfolio v2 overlay", PORTFOLIO_V2_REVISION, "morning auth overlay", MORNING_AUTH_REVISION, "research continuity overlay", RESEARCH_CONTINUITY_REVISION, "clarity overlay", CLARITY_REVISION, "manual trade delivery", MANUAL_TRADE_DELIVERY_REVISION, "manual MIS target overlay", MANUAL_MIS_TARGET_REVISION, "portfolio display overlay", PORTFOLIO_DISPLAY_REVISION, "history overlay", CANDLE_HISTORY_REVISION, "independence overlay", CANDLE_INDEPENDENCE_REVISION, "reliability overlay", RELIABILITY_TEST_REVISION, "evidence overlay", EVIDENCE_TEST_REVISION, "swing overlay", SWING_ALERT_TEST_REVISION, "candle/news overlay", CANDLE_NEWS_REVISION, "candle overlay", CANDLE_TEST_REVISION, "performance overlay", PERFORMANCE_TEST_REVISION, "previous overlay", REVISION, "original baseline", BASELINE)

if __name__ == "__main__":
    main()
