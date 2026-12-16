"""Consolidated Phayra historical research workstation; no order endpoints."""
import csv
import hashlib
import html
import json
import math
import os
import sqlite3
import sys
import threading
import zipfile
import learning
from contextlib import closing
from collections import Counter
from datetime import datetime
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from zoneinfo import ZoneInfo

IST = ZoneInfo("Asia/Kolkata")
TARGET = 1.1161043030113955
SLOTS = ((915,930),(930,945),(945,1130),(1130,1330),(1330,1430),(1430,1445),(1445,1530))
ROOT = Path(__file__).resolve().parent
VERSIONS = (
("7.9.34","9b467cc5df5f77128aafd4de55ca5d3e8fee5aa7","A","Original Fixed; news and incremental history",2,"one partial raw export"),
("8.3.4","e506db984f225a56852cf28a963ba4d463b62308","A","90-second intent; full evidence",5,"two exports located, bytes unavailable"),
("8.3.16","1e167cf64b4931c0c4eb9cdfd5756c1bc252c450","A","Account telemetry; original benchmark",5,"prior report, raw unavailable"),
("8.3.19","30d3ab4f474fc1ed4103da5e1247b0078f484eaf","B","Completed candles; session VWAP; Alpha pacing",5,"raw unavailable"),
("9.0.7","67cb146b057f17cc2366941e4b1597b664d8e195","B","Safe Auto-Buy recovery",2,"raw unavailable"),
("9.0.9","5b31ec3f805b8db683bfd6202edfa229bda45a06","B","Second/minute governor",2,"raw unavailable"),
("9.0.11","9f458b837c5f3bb0ff9d6273ea957e9b2621a4ac","B","Protection, capital and entry timing",2,"prior report, raw unavailable"),
("9.0.16","619618283f63a57234f3c555e9bb763095f085d0","B","Beta sweep recovery",3,"raw unavailable"),
("9.0.17","ab3d2293ad3f4b0744ffcb721c9d3df69c255797","B","Working Range evidence",3,"raw unavailable"),
("9.0.18","08beb06581844df3fa2c7cf18fa5542bb50bce49","B","Operator clarity",3,"raw unavailable"),
("9.0.69","d092de7572c02442ec7adfbf9e1edb89b0a35ade","B","Section-specific outcomes",2,"raw unavailable"),
("10.0.9","fb9a2e1df16212ecb72f1e9f276f71f76554cf0a","B","Consolidated source baseline",2,"not in recovered reference archive"))
def finite(x):
    return isinstance(x,(int,float)) and not isinstance(x,bool) and math.isfinite(x)
def digest(x):
    return hashlib.sha256(json.dumps(x,sort_keys=True,separators=(",",":"),allow_nan=False).encode()).hexdigest()
def stamp(ms):
    return datetime.fromtimestamp(ms/1000,IST) if finite(ms) and ms>0 else None
def slot(ms):
    d=stamp(ms)
    if d:
        k=d.hour*100+d.minute
        for lo,hi in SLOTS:
            if lo<=k<hi:
                return f"{lo//100:02}:{lo%100:02}-{hi//100:02}:{hi%100:02}"
    return "outside/unknown"
def range_candidate(f,minutes):
    """Candidate envelope only, ported from v10.0.9; not live confirmation."""
    p=f.get("ltp"); a=f.get("atr14")
    def test(key,predicate):
        v=f.get(key)
        return finite(v) and predicate(v)
    failures=[]
    checks=[
    ("price",finite(p) and 200<p<5000),
    ("RSI",test("rsi14",lambda x:x>=75)),
    ("RVOL",test("rvol",lambda x:x>=1)),
    ("green volume",test("green_volume_share",lambda x:x>=.8)),
    ("volume acceleration",test("volume_acceleration",lambda x:-.5<=x<=30)),
    ("EMA alignment",all(finite(f.get(k)) for k in ("ema9","ema20","ema50")) and f["ema9"]>f["ema20"]>f["ema50"]),
    ("EMA slopes",test("ema9_slope",lambda x:x>0) and test("ema20_slope",lambda x:x>0)),
    ("MACD slope",test("macd_histogram_slope",lambda x:x>0)),
    ("target ATR",finite(p) and finite(a) and a>0 and p*TARGET/(100*a)<=1.6),
    ("time remaining",finite(minutes) and minutes>=38)]
    return [name for name,passed in checks if not passed]
def db(home):
    c=sqlite3.connect(home/"evidence.sqlite3",timeout=30)
    c.execute("PRAGMA journal_mode=WAL")
    c.executescript("""CREATE TABLE IF NOT EXISTS imports(hash TEXT PRIMARY KEY,name TEXT,version TEXT);
    CREATE TABLE IF NOT EXISTS records(kind TEXT,key TEXT,revision TEXT,version TEXT,payload TEXT,PRIMARY KEY(kind,key,revision));""")
    return c
def load(z,name,default):
    if name not in z.namelist(): return default
    info=z.getinfo(name)
    if info.file_size>128*1024*1024: raise ValueError("member too large")
    raw=z.read(info).decode("utf-8-sig")
    return [json.loads(s) for s in raw.splitlines() if s.strip()] if name.endswith("jsonl") else json.loads(raw)
def ingest(home,path):
    h=hashlib.sha256(path.read_bytes()).hexdigest()
    with closing(db(home)) as c, c:
        if c.execute("SELECT 1 FROM imports WHERE hash=?",(h,)).fetchone(): return
        with zipfile.ZipFile(path) as z:
            if len(z.namelist())!=len(set(z.namelist())): raise ValueError("duplicate ZIP member")
            if not {"fixed_recommendations.json","system_audit.jsonl"}.intersection(z.namelist()): raise ValueError("unsupported archive")
            manifest=load(z,"export_manifest.json",{})
            settings=load(z,"settings.json",{})
            version=str(manifest.get("version") or settings.get("version") or "UNKNOWN")
            for kind,name in (("fixed","fixed_recommendations.json"),("audit","system_audit.jsonl"),("factor","fixed_factor_snapshots.jsonl")):
                for r in load(z,name,[]):
                    key=digest(r)
                    if kind=="fixed":
                        ident=version+":"+str(r.get("id")) if r.get("id") is not None else key
                        fields=("id","symbol","generatedAtMs","lastObservedAtMs","entryPrice","targetPct","maxFavourablePct","maxAdversePct","status","qualityTier")
                        data={k:r.get(k) for k in fields}
                    elif kind=="audit":
                        ident=key
                        d=r.get("details") or {}
                        data={"category":r.get("category"),"event":r.get("event"),"timestamp_ms":r.get("timestamp_ms"),"details":{k:d.get(k) for k in ("elapsed_ms","account","endpoint","http_status","endpoint_1s_at_start","endpoint_60s_at_start","account_60s_at_start")}}
                    else:
                        ident=key
                        f=r.get("features") or {}
                        data={k:r.get(k) for k in ("symbol","snapshot_key","evaluation_completed_at_ms","candle_interval_minutes","source")}
                        data["features"]={k:f.get(k) for k in ("ltp","atr14","rsi14","rvol","volume_acceleration","green_volume_share","ema9","ema20","ema50","ema9_slope","ema20_slope","macd_histogram_slope","vwap")}
                    c.execute("INSERT OR IGNORE INTO records VALUES(?,?,?,?,?)",(kind,ident,key,version,json.dumps(data,allow_nan=False)))
            c.execute("INSERT INTO imports VALUES(?,?,?)",(h,path.name,version))
def report(home):
    with closing(db(home)) as c, c:
        imports=c.execute("SELECT name,version FROM imports ORDER BY name").fetchall()
        rows=c.execute("SELECT kind,key,version,payload FROM records").fetchall()
    recs={}; audit=[]; factors=[]
    for kind,key,version,payload in rows:
        r=json.loads(payload); r["version"]=version
        if kind=="fixed":
            old=recs.get(key)
            a=r.get("lastObservedAtMs"); b=old.get("lastObservedAtMs") if old else None
            if old is None or (finite(a) and (not finite(b) or a>b)): recs[key]=r
        elif kind=="audit": audit.append(r)
        else: factors.append(r)
    buckets={}; detail=[]; ranges={}; rejections=Counter()
    for r in recs.values():
        d=stamp(r.get("generatedAtMs"))
        if not d: continue
        k=(r["version"],str(d.date()),slot(r["generatedAtMs"]))
        s=buckets.setdefault(k,[0,0,0,0,0,0])
        s[0]+=1
        m=r.get("maxFavourablePct"); t=r.get("targetPct"); a=r.get("maxAdversePct")
        if finite(m):
            s[1]+=1; s[2]+=m>=.50; s[3]+=m>=.55; s[4]+=finite(t) and m>=t
        s[5]+=finite(a) and a>=2
        detail.append([r["version"],str(d),r.get("symbol"),r.get("qualityTier"),m,a,r.get("status")])
    for r in factors:
        d=stamp(r.get("evaluation_completed_at_ms"))
        if not d: continue
        minutes=(15*60+30)-(d.hour*60+d.minute+d.second/60)
        failures=range_candidate(r["features"],minutes)
        k=(r["version"],str(d.date()),str(r.get("candle_interval_minutes")),slot(r["evaluation_completed_at_ms"]))
        s=ranges.setdefault(k,[0,0]); s[0]+=1; s[1]+=not failures
        rejections.update(failures)
    for v,day in {(k[0],k[1]) for k in buckets}:
        for lo,hi in SLOTS:
            label=f"{lo//100:02}:{lo%100:02}-{hi//100:02}:{hi%100:02}"
            buckets.setdefault((v,day,label),[0,0,0,0,0,0])
    scans=Counter(); http=Counter(); incidents=[]
    for a in audit:
        d=stamp(a.get("timestamp_ms")); day=str(d.date()) if d else "unknown"
        if a["event"]=="FIXED_SCAN_PROFILE": scans[(a["version"],day,slot(a.get("timestamp_ms")))]+=1
        if a["event"]=="REQUEST_FINISHED" and a["category"]=="API_HTTP_TRACE":
            x=a["details"]; http[(a["version"],str(x.get("account")),str(x.get("endpoint")).split("?")[0],str(x.get("http_status")))]+=1
        if a["event"]=="HTTP_429" or a["details"].get("http_status")==429:
            incidents.append([a["version"],str(d),a["event"],a["details"].get("account"),a["details"].get("endpoint"),a["details"].get("endpoint_60s_at_start")])
    return {"references":learning.references(home),"services":learning.services(home),"imports":imports,"versions":VERSIONS,"fixed_slots":[list(k)+v for k,v in sorted(buckets.items())],
            "fixed_records":sorted(detail,key=lambda r:r[1]),"range_slots":[list(k)+v for k,v in sorted(ranges.items())],
            "range_rejections":rejections.most_common(),"scan_profiles":[list(k)+[v] for k,v in sorted(scans.items())],
            "http":[list(k)+[v] for k,v in sorted(http.items())],"429_events":incidents,"live":False}
def table(headers,rows):
    def cell(x): return html.escape("—" if x is None else str(x))
    return "<table><thead><tr>"+"".join("<th>"+cell(x)+"</th>" for x in headers)+"</tr></thead><tbody>"+"".join("<tr>"+"".join("<td>"+cell(x)+"</td>" for x in row)+"</tr>" for row in rows)+"</tbody></table>" if rows else "<p>No evidence available.</p>"
def page(r,errors):
    sections=[
    ("Permanent reference assets","Separate historical datasets; never merged without identity reconciliation.",["Dataset","Records / status"],r["references"]),
    ("Background research","Read-only GitHub watch, optional local LLM, optional post-Fixed replay. No automatic code or strategy changes.",["Service","State","Evidence"],r["services"]),
    ("Fixed time slots","Recorded recommendation excursions at unequal horizons; zero IDs means no observations, not a failed slot. Not target-before-stop or realized profit.",["Version","IST day","Slot","IDs","MFE observed","+0.50","+0.55","Target","MAE ≥2%"],r["fixed_slots"]),
    ("Working Range","Retrospective envelope only; interval shown. No two-observation confirmation or execution.",["Version","IST day","Candle minutes","Slot","Snapshots","Envelope matches"],r["range_slots"]),
    ("Range rejection reasons","Multiple reasons may occur in one snapshot.",["Reason","Count"],r["range_rejections"]),
    ("Historical benchmarks","Pinned source versions, not verified binary rebuilds or measured winners. A/B engines not running here.",["Version","Commit","Family","Practice","Old stop %","Log status"],r["versions"]),
    ("Fixed stock evidence","Most recent observed revision per version and native ID. MAE is adverse magnitude.",["Version","Generated IST","Symbol","Tier","MFE %","MAE %","Status"],r["fixed_records"]),
    ("Scan profiles","Counts by profile audit timestamp; not necessarily independent completed scans.",["Version","Day","Slot","Profiles"],r["scan_profiles"]),
    ("API telemetry","Exact distinct REQUEST_FINISHED rows, not reconstructed wire requests.",["Version","Account","Endpoint","HTTP","Rows"],r["http"]),
    ("429 events","May include overlapping audit/trace representations; not unique incident count.",["Version","IST","Event","Account","Endpoint","Endpoint 60s"],r["429_events"]),
    ("Imported archives","Raw archives remain local; overlapping exact rows deduplicated.",["Archive","Version"],r["imports"]),
    ("Import errors","No invented data.",["Archive","Error"],errors)]
    body="".join("<section><h2>"+html.escape(n)+"</h2><p>"+html.escape(note)+"</p>"+table(headers,rows)+"</section>" for n,note,headers,rows in sections)
    return ("<!doctype html><html lang='en'><meta charset='utf-8'><meta http-equiv='refresh' content='60'><meta name='viewport' content='width=device-width,initial-scale=1'><title>Phayra consolidated</title><style>body{background:#111b29;color:#edf3fa;font:15px -apple-system,Arial,sans-serif;margin:0;padding:28px}h1{color:#9fe5d4}section{background:#1a283a;border:1px solid #34455a;border-radius:9px;padding:18px;margin:16px 0;overflow:auto}p{color:#b9c8da}th,td{text-align:left;padding:9px;border-bottom:1px solid #35465b}table{width:100%;border-collapse:collapse}th{color:#a3d6c9}header{position:sticky;top:0;background:#111b29;padding:8px}strong{color:#ffd095}</style><header><h1>Phayra | Consolidated research</h1><strong>RESEARCH ONLY — LIVE TRADING UNAVAILABLE</strong></header><p>Fixed, Working Range and benchmark evidence in one view. Forecast frozen; Candle, Equity, news, FII/DII and live engines not implemented in this workstation. No broker credentials needed.</p>"+body+"</html>").encode()
def main():
    import argparse
    p=argparse.ArgumentParser()
    p.add_argument("--home",type=Path,default=Path.home()/"Library/Application Support/PhayraConsolidated")
    p.add_argument("--port",type=int,default=8765)
    p.add_argument("--once",action="store_true")
    p.add_argument("--watch-github",action="store_true")
    p.add_argument("--ollama-model",default="")
    a=p.parse_args(); os.umask(0o077)
    home=a.home.expanduser(); home.mkdir(parents=True,exist_ok=True); inbox=home/"inbox"; inbox.mkdir(exist_ok=True)
    import fcntl
    lock=(home/"service.lock").open("a+")
    fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
    state={}; stop=threading.Event()
    (home/"reference").mkdir(exist_ok=True)
    (home/"replay").mkdir(exist_ok=True)
    def refresh():
        errors=[]
        for path in sorted(inbox.glob("*.zip")):
            try:
                if not path.is_symlink(): ingest(home,path)
            except Exception as e: errors.append([path.name,type(e).__name__])
        r=report(home); state.update(report=r,page=page(r,errors))
        temp=home/"latest.tmp"; temp.write_text(json.dumps(r,indent=2)); temp.replace(home/"latest.json")
        backups=home/"backups"; backups.mkdir(exist_ok=True)
        dest=backups/(str(datetime.now(IST).date())+".sqlite3")
        if not dest.exists():
            with closing(db(home)) as src,closing(sqlite3.connect(dest.with_suffix(".tmp"))) as dst:
                src.backup(dst)
                if dst.execute("PRAGMA integrity_check").fetchone()[0]!="ok": raise RuntimeError("backup integrity")
            dest.with_suffix(".tmp").replace(dest)
    refresh()
    if a.once: print(home/"latest.json"); return
    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            if self.headers.get("Host") not in (f"127.0.0.1:{a.port}",f"localhost:{a.port}"): self.send_error(403); return
            if self.path not in ("/","/api/status"): self.send_error(404); return
            body=state["page"] if self.path=="/" else json.dumps(state["report"]).encode()
            self.send_response(200); self.send_header("Content-Type","text/html; charset=utf-8" if self.path=="/" else "application/json")
            self.send_header("Cache-Control","no-store"); self.send_header("X-Content-Type-Options","nosniff")
            self.send_header("Content-Security-Policy","default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'")
            self.end_headers(); self.wfile.write(body)
    def loop():
        while not stop.wait(60):
            try: refresh()
            except Exception as e: print("Refresh failed:",type(e).__name__,flush=True)
    threading.Thread(target=loop,daemon=True).start()
    threading.Thread(target=learning.worker,args=(home,stop,a.watch_github,a.ollama_model),daemon=True).start()
    print(f"Research only: http://127.0.0.1:{a.port}",flush=True)
    server=ThreadingHTTPServer(("127.0.0.1",a.port),Handler)
    try: server.serve_forever()
    except KeyboardInterrupt: pass
    finally: stop.set(); server.server_close()
if __name__=="__main__": main()
