#!/usr/bin/env python3
"""Permanent Phayra learning gate. Standard library only."""
from __future__ import annotations
import csv, json, os, pathlib, subprocess, sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
LEARN = ROOT / "docs" / "learning"
REQUIRED = [
    LEARN / "README.md", LEARN / "MASTER_LEARNINGS.md",
    LEARN / "BENCHMARKS.md", LEARN / "NO_REPEAT_REGISTER.md",
    LEARN / "DECISION_REGISTER.md", LEARN / "RELEASE_GATE.md",
    LEARN / "SOURCE_INVENTORY.md", LEARN / "DATA_PROVENANCE.md",
    LEARN / "CHANGE_IMPACT_TEMPLATE.md", LEARN / "EXPERIMENT_REGISTER.csv",
    LEARN / "benchmarks" / "v9.0.69-2026-12-11.json",
    LEARN / "benchmarks" / "working-range-variant-comparison.csv",
    LEARN / "benchmarks" / "api-429-events.csv",
    LEARN / "benchmarks" / "working-range-events.csv",
]
FROZEN = [
    "FIXED_FINAL_LOCK.gitsha", "FIXED_INPUT_SEMANTICS_V772.gitsha",
    "app/src/main/java/com/multify/traderpro/engine/FixedFinalContract.kt",
    "app/src/main/java/com/multify/traderpro/engine/FixedLocalStrategyEngine.kt",
    "app/src/main/java/com/multify/traderpro/engine/FixedForecastQualityPolicy.kt",
    "app/src/main/java/com/multify/traderpro/engine/FixedForecastPublicationPolicy.kt",
    "app/src/main/java/com/multify/traderpro/engine/FixedMarketDiscoveryPolicy.kt",
    "app/src/main/java/com/multify/traderpro/engine/FixedRepeatQualificationPolicy.kt",
    "app/src/main/java/com/multify/traderpro/engine/FixedCategoryAccountRoutingPolicy.kt",
    "app/src/main/java/com/multify/traderpro/engine/FixedWorkingRangeShadowPolicy.kt",
    "app/src/main/java/com/multify/traderpro/engine/HardStopLossPolicy.kt",
    "app/src/main/java/com/multify/traderpro/engine/SteppedTrailingPolicy.kt",
    "app/src/main/java/com/multify/traderpro/engine/GttProtectionReadinessPolicy.kt",
    "app/src/main/java/com/multify/traderpro/engine/WorkingRangeCandidatePolicy.kt",
    "app/src/main/java/com/multify/traderpro/engine/WorkingRangeEntryMomentumPolicy.kt",
    "app/src/main/java/com/multify/traderpro/engine/WorkingRangeExitPolicy.kt",
    "app/src/main/java/com/multify/traderpro/engine/WorkingRangeAutoBuyPolicy.kt",
    "app/src/main/java/com/multify/traderpro/data/network/BetaReadOnlyInterceptor.kt",
]

def fail(message: str) -> None:
    print("LEARNING_GATE_FAIL: " + message, file=sys.stderr)
    raise SystemExit(1)

for path in REQUIRED:
    if not path.is_file():
        fail("missing required learning artifact: " + str(path.relative_to(ROOT)))

notes = list((LEARN / "source-notes").glob("*.txt"))
if len(notes) < 28:
    fail("expected at least 28 archived source notes; found " + str(len(notes)))

benchmark = json.loads((LEARN / "benchmarks" / "v9.0.69-2026-12-11.json").read_text())
if benchmark.get("schema") != "phayra-learning-benchmark-v1":
    fail("unknown benchmark schema")
if benchmark["fixed"]["recommendation_events"] != 44:
    fail("Fixed benchmark event count changed without updating source benchmark")
if benchmark["api"]["wire_total"] != 22473 or benchmark["api"]["http_429"] != 3:
    fail("API benchmark changed without updating source benchmark")

with (LEARN / "EXPERIMENT_REGISTER.csv").open(newline="") as handle:
    experiment_rows = list(csv.DictReader(handle))
experiment_ids = [row["experiment_id"] for row in experiment_rows]
if len(experiment_ids) != len(set(experiment_ids)):
    fail("duplicate experiment_id in experiment register")

with (LEARN / "benchmarks" / "working-range-variant-comparison.csv").open(newline="") as handle:
    variant_rows = list(csv.DictReader(handle))
if len(variant_rows) != 57:
    fail("expected 57 variant/horizon rows; found " + str(len(variant_rows)))

base = os.environ.get("GITHUB_BASE_REF", "").strip()
if base:
    subprocess.run(["git", "fetch", "origin", base], check=True)
    changed = set(subprocess.check_output(
        ["git", "diff", "--name-only", "origin/" + base + "...HEAD"], text=True
    ).splitlines())
    frozen = changed.intersection(FROZEN)
    if frozen:
        fail("frozen production contract changed: " + ", ".join(sorted(frozen)) +
             ". Requires explicit user approval, separate versioned review and deliberate lock update.")
    for path in changed:
        # The broad engine namespace guard protects main runtime source.
        # Unit tests are not production code; the exact source lock and
        # FROZEN list above continue to fail closed for runtime drift.
        if not path.startswith("app/src/main/"):
            continue
        if "/engine/Forecast" in path:
            fail("Forecast production engine is frozen: " + path)
        if "/engine/Fixed" in path and not any(token in path for token in
                ("Shadow", "Research", "Telemetry", "Outcome")):
            fail("Fixed engine change requires separate explicit approval and lock review: " + path)
    change_notes = [path for path in changed
                    if path.startswith("docs/learning/changes/") and path.endswith(".md")
                    and not path.endswith("README.md") and not path.endswith("TEMPLATE.md")]
    if not change_notes:
        fail("PR must add a dated docs/learning/changes/*.md learning-impact note")
    required_sections = [
        "## Learning sources read", "## Prior attempts checked",
        "## Hypothesis and intended scope", "## Benchmark comparison",
        "## Evidence and sample size", "## Frozen contracts and safety impact",
        "## Tests and validation", "## Decision",
    ]
    for name in change_notes:
        body = (ROOT / name).read_text()
        missing = [heading for heading in required_sections if heading not in body]
        if missing:
            fail(name + " missing required sections: " + ", ".join(missing))
    research_paths = [path for path in changed if "/engine/" in path and
        any(token in path.lower() for token in ("shadow", "research", "daily", "workingrange"))]
    if research_paths:
        if "docs/learning/EXPERIMENT_REGISTER.csv" not in changed:
            fail("research/strategy change must update EXPERIMENT_REGISTER.csv")
        if not any(path.startswith("docs/learning/benchmarks/") for path in changed):
            fail("research/strategy change must update a benchmark artifact")

print("LEARNING_GATE_PASS: " + str(len(notes)) + " archived notes, " +
      str(len(experiment_rows)) + " experiments, " + str(len(variant_rows)) +
      " variant/horizon rows; frozen contracts checked.")
