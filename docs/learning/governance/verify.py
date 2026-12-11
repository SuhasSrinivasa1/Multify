#!/usr/bin/env python3
"""Validate governance records and run synthetic scenarios against locked replay."""
import csv
import datetime
import json
import pathlib
import re
import runpy
import statistics

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parents[2]
LEARN = HERE.parent

def check(condition, message):
    if not condition:
        raise SystemExit("GOVERNANCE_FAIL: " + message)

def read_json(name):
    return json.loads((HERE / name).read_text(encoding="utf-8"))

def csv_rows(path):
    with path.open(newline="", encoding="utf-8") as f:
        rows = list(csv.DictReader(f))
    check(bool(rows) and all(None not in r and None not in r.values() for r in rows),
          "invalid CSV " + str(path))
    return rows

def main():
    names = ("README.md CONSTITUTION.md OPEN_ISSUES.csv GOLDEN_APKS.json TRADING_SAFETY.md "
             "REGRESSION_DATA.md FACTOR_DICTIONARY.md ARCHITECTURE.md API_BLUEPRINT.md "
             "STOCK_BEHAVIOUR.md DATA_SOURCES.md VERSION_LEDGER.csv DATABASE_CONTINUITY.md "
             "UI_CONTRACT.md RESEARCH_ROADMAP.md RECOVERY.md CHAMPIONS.json SCORECARD.md "
             "scorecard.json DAILY_LEARNING.md fixtures/replay-cases.json").split()
    for name in names:
        check((HERE/name).is_file(), "missing " + name)
    issues = csv_rows(HERE/"OPEN_ISSUES.csv")
    check(len({r["id"] for r in issues}) == len(issues), "duplicate issue ID")
    check(all(r["priority"] in {"P0","P1","P2","P3"} and r["status"] in
              {"OPEN","OWNER_REVIEW","ADMIN_REQUIRED","IN_PROGRESS","VERIFIED","CLOSED"}
              and r["acceptance"].strip() for r in issues), "issue state or acceptance missing")
    for row in csv_rows(HERE/"VERSION_LEDGER.csv"):
        link = row["reference"]
        check(link.startswith("https://github.com/") or (HERE/link).is_file(), "missing ledger source " + link)
        check(row["value"] or row["evidence_level"] == "not_established", "missing metric")
    score = read_json("scorecard.json")
    dims = score["dimensions"]
    check(len(dims)==8 and len({d["id"] for d in dims})==8 and sum(d["max"] for d in dims)==100, "scorecard weights")
    check(all(d["score"] is None or 0<=d["score"]<=d["max"] for d in dims), "score range")
    if any(d["score"] is None for d in dims):
        check(score["total"] is None, "unknown score must not be totaled")
    else:
        check(score["total"]==sum(d["score"] for d in dims), "score sum")
    if any(r["priority"]=="P0" and r["status"] not in {"VERIFIED","CLOSED"} for r in issues):
        check(score["release_status"]!="PRODUCTION_APPROVED", "P0 blocks production")
    apk = read_json("GOLDEN_APKS.json")
    for a in apk["artifacts"]:
        check(re.fullmatch(r"[0-9a-f]{64}",a["sha256"]) and a["bytes"]>0, "APK identity")
        check(a["signer_sha256"] is None or re.fullmatch(r"[0-9a-f]{64}",a["signer_sha256"]), "signer identity")
    if apk["production_golden"] is not None:
        check(any(a["version"]==apk["production_golden"] and a["status"]=="PRODUCTION_APPROVED" for a in apk["artifacts"]), "golden lacks approval")
    champions = read_json("CHAMPIONS.json")
    check({r["area"] for r in champions["champions"]}=={"strategy","performance","api_efficiency","safety","stability","learning"}, "champion categories")
    for row in champions["champions"]:
        if row["validated_champion"] is None:
            check(row["status"]=="UNASSIGNED", "unvalidated champion")
    src = ROOT/"app/src/main/java/com/multify/traderpro/engine/FixedMultifyFactorFamilies.kt"
    actual = [line.strip() for line in src.read_text().splitlines() if 'add(raw("' in line]
    dictionary = (HERE/"FACTOR_DICTIONARY.md").read_text()
    documented = [line.strip() for line in dictionary.splitlines() if line.startswith("    add(raw(")]
    check(len(actual)==40 and actual==documented, "40-factor dictionary must match exact expressions")
    variants = csv_rows(LEARN/"benchmarks/working-range-variant-comparison.csv")
    check(len(variants)==57 and len({(r["variant"],r["horizon"]) for r in variants})==57, "variant/horizon identities")
    for row in variants:
        n,m,t,s,u,c = [int(row[k]) for k in ("n","mature","target_first","stop_first","unresolved","censored")]
        check(min(n,m,t,s,u,c)>=0 and n==m+c and m==t+s+u, "variant denominators: "+row["variant"])
    baseline = next(r for r in variants if r["variant"]=="baseline" and r["horizon"]=="60")
    events = csv_rows(LEARN/"benchmarks/working-range-events.csv")
    mature = [r for r in events if r["mature60"].lower()=="true"]
    check(len(mature)==int(baseline["mature"]), "mature event count")
    check(abs(statistics.mean(float(r["net60"]) for r in mature)-float(baseline["mean_net"]))<0.001, "net baseline mismatch")
    check(abs(statistics.mean(float(r["net_sampled_stop60"]) for r in mature)-float(baseline["mean_net_sampled_stop"]))<0.001, "stress baseline mismatch")
    fixture = read_json("fixtures/replay-cases.json")
    check(fixture["synthetic"] is True, "fixture must not be labelled real market evidence")
    replay = runpy.run_path(str(ROOT/"tools/working-range-replay-2026-12-11/replay.py"))
    for case in fixture["cases"]:
        t = int(datetime.datetime.fromisoformat(case.get("anchor", fixture["anchor"])).timestamp()*1000)
        samples = [(t+int(end*60000),price,t+int(start*60000)) for end,price,start in case["samples"]]
        result = replay["outcome"]({"SYNTHETIC":samples},"SYNTHETIC",t,fixture["entry"],h=fixture["horizon_minutes"],cost=.30)
        for key,value in case["expected"].items():
            check(result.get(key)==value, "fixture "+case["id"]+" "+key+": "+str(result.get(key)))
    print("GOVERNANCE_PASS:",len(names),"artifacts;",len(issues),"issues;",len(actual),"factor expressions;",len(variants),"variant/horizon rows;",len(fixture["cases"]),"synthetic replay cases")

if __name__ == "__main__":
    main()
