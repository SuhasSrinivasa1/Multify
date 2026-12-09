#!/usr/bin/env python3
"""Offline, read-only daily Fixed entry comparison. Never writes settings, credentials or orders.

Example: python tools/review_entry_timing.py diagnostic1.zip diagnostic2.zip
Deduplicate overlaps; do not use future samples for choosing an entry.
Samples are client sweep observations, not verified fills. Report common horizons and abstentions.
"""
import argparse
import collections
import datetime as dt
import json
import math
import statistics
import zipfile

IST = dt.timezone(dt.timedelta(hours=5, minutes=30))
HORIZON_MS = 60 * 60 * 1000
ENTRY_WINDOW_MS = 15 * 60 * 1000
POST_GENERATION_DELAY_MS = 90_000

def day_of(ms):
    return dt.datetime.fromtimestamp(ms / 1000, IST).date().isoformat()

def positive(v):
    return isinstance(v, (int, float)) and math.isfinite(v) and v > 0

def load(paths):
    rec, sweeps = {}, {}
    for path in paths:
        with zipfile.ZipFile(path) as z:
            names = set(z.namelist())
            if "fixed_recommendations.json" in names:
                for r in json.loads(z.read("fixed_recommendations.json")):
                    t, p, target, sym = (r.get("generatedAtMs"), r.get("entryPrice"), r.get("targetPct"), r.get("symbol"))
                    if not (positive(t) and positive(p) and positive(target) and sym):
                        continue
                    key = (day_of(t), sym, t)
                    value = (p, target)
                    if key in rec and rec[key] != value:
                        raise ValueError("Conflicting immutable entry/target for " + str(key))
                    rec[key] = value
            if "fixed_market_path.jsonl" in names:
                for line in z.open("fixed_market_path.jsonl"):
                    if not line.strip():
                        continue
                    r = json.loads(line)
                    t, start = r.get("sweep_completed_at_ms"), r.get("scan_started_at_ms")
                    packed = r.get("full_market_ltp_packed")
                    if not (positive(t) and positive(start) and isinstance(packed, str)):
                        continue
                    prices = {}
                    for pair in packed.split("|"):
                        try:
                            sym, value = pair.rsplit("~", 1)
                            value = float(value)
                            if positive(value):
                                prices[sym] = value
                        except ValueError:
                            continue
                    if not prices:
                        continue
                    key = (day_of(t), start)
                    old = sweeps.get(key)
                    if old is None or (len(prices), t) > (len(old[1]), old[0]):
                        sweeps[key] = (t, prices)
    return rec, sweeps

def pick(path, ref, start, mode):
    touched = False
    previous = None
    limit = ref * (0.995 if mode == "pullback_050" else 0.9975)
    for i, (t, price) in enumerate(path):
        if t > start + ENTRY_WINDOW_MS:
            break
        if (mode == "first_sample" or
            (mode.startswith("pullback_") and price <= limit) or
            (mode == "rebound_025" and touched and previous is not None and previous < price <= ref)):
            return i
        if price <= limit:
            touched = True
        previous = price
    return None

def compare(rec, sweeps):
    days = collections.defaultdict(list)
    for (day, _), item in sweeps.items():
        days[day].append(item)
    for rows in days.values():
        rows.sort(key=lambda r: r[0])
    result = {}
    for day in sorted({k[0] for k in rec}):
        day_sweeps = days[day]
        close_ms = int(dt.datetime.fromisoformat(day+"T15:30:00").replace(tzinfo=IST).timestamp()*1000)
        end = min(close_ms, day_sweeps[-1][0]) if day_sweeps else 0
        methods = {}
        for mode in ("first_sample", "pullback_025", "pullback_050", "rebound_025"):
            counts = collections.Counter()
            mfe, mae = [], []
            for (d, sym, t), (ref, target) in rec.items():
                if d != day:
                    continue
                start = t + POST_GENERATION_DELAY_MS
                horizon = start + HORIZON_MS
                if horizon > end:
                    counts["censored"] += 1
                    continue
                counts["eligible"] += 1
                path = [(at, prices[sym]) for at, prices in day_sweeps if start <= at <= horizon and sym in prices]
                if not path:
                    counts["no_sample"] += 1
                    continue
                i = pick(path, ref, start, mode)
                if i is None:
                    counts["no_entry"] += 1
                    continue
                counts["entered"] += 1
                tail = [p / path[i][1] - 1 for _, p in path[i+1:]]
                if tail:
                    mfe.append(100 * max([0] + tail))
                    mae.append(100 * min([0] + tail))
                outcome = next(("target_first" if p >= target / 100 else "stop_first" for p in tail if p >= target / 100 or p <= -.02), "unresolved")
                counts[outcome] += 1
            methods[mode] = dict(counts, median_mfe_pct=statistics.median(mfe) if mfe else None, median_mae_pct=statistics.median(mae) if mae else None)
        result[day] = methods
    return result

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archives", nargs="+")
    args = parser.parse_args()
    recommendations, sweeps = load(args.archives)
    print(json.dumps({"sampled_not_realized": True, "strategy_changed": False, "common_horizon_minutes": 60, "entry_window_minutes": 15, "generation_delay_seconds": 90, "unique_recommendations": len(recommendations), "unique_sweeps": len(sweeps), "days": compare(recommendations, sweeps)}, indent=2))
