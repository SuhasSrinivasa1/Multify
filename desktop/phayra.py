"""Phayra Autonomous Mac: local evidence workstation, no live broker orders."""
from __future__ import annotations
import argparse
import csv
import fcntl
import hashlib
import json
import math
import os
import sqlite3
import statistics
import subprocess
import sys
import threading
import time
import urllib.request
import zipfile
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from zoneinfo import ZoneInfo

ROOT = Path(__file__).resolve().parents[1]
BASE = "fb9a2e1df16212ecb72f1e9f276f71f76554cf0a"
REMOTE = "https://github.com/SuhasSrinivasa1/Multify.git"
IST = ZoneInfo("Asia/Kolkata")
ENGINE = "app/src/main/java/com/multify/traderpro/engine/"
LOCKS = {
    "FixedLocalStrategyEngine.kt": "f1daad7515d36a3c408cf58a7024602d3415ba27",
    "FixedForecastQualityPolicy.kt": "afd9dc9fc1cf650d7710250db20443b0f81f5649",
    "FixedForecastPublicationPolicy.kt": "bec19ddadc4a4e532d3c5b4f6ab76b973a9b3634",
    "HardStopLossPolicy.kt": "7b1af0ba9573c55832eb2c0e25882ee41d0419d8",
    "SteppedTrailingPolicy.kt": "731eea006925ba3e0bed34ab8a5f1888bf08ac62",
    "WorkingRangeCandidatePolicy.kt": "91f0277ee6c7977ca943a5c7ffe4609031216b06",
    "WorkingRangeExitPolicy.kt": "0ce381b9cc1b2e1b3fbac786815c24be760a5e02",
    "CandleResearchPolicy.kt": "0fdee61c0869eca6a24270bf1b766c59b538b2e4",
}
MAX_MEMBER = 128 * 1024 * 1024
MAX_TOTAL = 256 * 1024 * 1024
FILES = ("export_manifest.json", "fixed_recommendations.json", "system_audit.jsonl",
         "fixed_5m_shadow_pairs.json", "fixed_sampled_maturity_and_repeat_research.json")
def now():
    return datetime.now(timezone.utc).isoformat()
def canonical(value):
    return json.dumps(value, sort_keys=True, separators=(",", ":"), ensure_ascii=False, allow_nan=False)
def digest(value):
    return hashlib.sha256(canonical(value).encode()).hexdigest()
def file_hash(path):
    h = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024*1024), b""):
            h.update(chunk)
    return h.hexdigest()
def number(x):
    return isinstance(x, (int, float)) and not isinstance(x, bool) and math.isfinite(x)
def short(value):
    return str(value)[:200] if isinstance(value, (str, int, float)) else None
def source_locks():
    result = {}
    for name, expected in LOCKS.items():
        p = ROOT / ENGINE / name
        if not p.is_file():
            result[name] = "MISSING"
            continue
        b = p.read_bytes()
        actual = hashlib.sha1(b"blob "+str(len(b)).encode()+b"\0"+b).hexdigest()
        result[name] = "MATCH" if actual == expected else "CHANGED"
    return result
def hard_stop(entry):
    if not number(entry) or entry <= 0:
        raise ValueError("positive entry required")
    return entry * .98
def trailing_gain(entry, high):
    if not number(entry) or not number(high) or entry <= 0 or high <= 0:
        raise ValueError("positive prices required")
    gain = (high / entry - 1)*100
    if gain + 1e-9 < .55:
        return None
    steps = 0 if gain + 1e-9 < .75 else 1 + max(0, math.floor((gain-.75+1e-9)/.10))
    return .50 + steps*.10
def open_db(home):
    con = sqlite3.connect(home / "evidence.sqlite3", timeout=20)
    con.row_factory = sqlite3.Row
    con.execute("PRAGMA journal_mode=WAL")
    con.execute("PRAGMA foreign_keys=ON")
    return con
def init(home):
    home.mkdir(mode=0o700, parents=True, exist_ok=True)
    (home / "inbox").mkdir(mode=0o700, exist_ok=True)
    (home / "reports").mkdir(mode=0o700, exist_ok=True)
    (home / "backups").mkdir(mode=0o700, exist_ok=True)
    (home / "replay").mkdir(mode=0o700, exist_ok=True)
    with open_db(home) as c:
        c.executescript("""
        CREATE TABLE IF NOT EXISTS imports(hash TEXT PRIMARY KEY,name TEXT,version TEXT,at TEXT,counts TEXT);
        CREATE TABLE IF NOT EXISTS evidence(kind TEXT,identity TEXT,revision TEXT,version TEXT,
            payload TEXT,source_hash TEXT REFERENCES imports(hash),PRIMARY KEY(kind,identity,revision));
        CREATE TABLE IF NOT EXISTS jobs(name TEXT PRIMARY KEY,at TEXT,state TEXT,message TEXT);
        CREATE TABLE IF NOT EXISTS journal(id INTEGER PRIMARY KEY,at TEXT,kind TEXT,payload TEXT);
        """)
def job(home, name, state, message):
    with open_db(home) as c:
        c.execute("INSERT OR REPLACE INTO jobs VALUES(?,?,?,?)",(name,now(),state,str(message)[:500]))
def read_member(z, name, default):
    if name not in z.namelist():
        return default
    data=z.read(name).decode("utf-8-sig")
    if name.endswith(".jsonl"):
        return [json.loads(x) for x in data.splitlines() if x.strip()]
    return json.loads(data)
def select_audit(row):
    # Explicit allowlist: no headers, tokens, order payloads or arbitrary text.
    d=row.get("details")
    d=d if isinstance(d,dict) else {}
    fields=("account","endpoint","http_status","elapsed_ms","endpoint_1s_at_start",
            "endpoint_60s_at_start","category_60s_at_start","account_60s_at_start",
            "retry_after","wait_ms","scan_id","request_id","request_start_ms",
            "request_end_ms","discovery_ms","detail_ms","coverage_pct")
    out={k:d[k] for k in fields if k in d and isinstance(d[k],(str,int,float,bool,type(None)))}
    # Do not persist arbitrary URLs or query parameters.
    if "endpoint" in out:
        out["endpoint"]=str(out["endpoint"]).split("?")[0].split("#")[0][:120]
    return {"event":short(row.get("event")),"category":short(row.get("category")),
            "time":short(row.get("timestamp",row.get("at",row.get("at_ms",row.get("time"))))),
            "details":out}
def select_rec(row):
    fields=("id","symbol","ticker","entryPrice","entry_price","recommendedPrice","recommendedAt",
            "publishedAt","published_at","targetPrice","target_price","status","mfePct","maePct",
            "maxGainPct","maxLossPct","targetHit","createdAt")
    return {k:row[k] for k in fields if k in row and isinstance(row[k],(str,int,float,bool,type(None)))}
def ingest(home, path):
    h=file_hash(path)
    with open_db(home) as c:
        if c.execute("SELECT 1 FROM imports WHERE hash=?",(h,)).fetchone():
            return False
        with zipfile.ZipFile(path) as z:
            infos=[i for i in z.infolist() if i.filename in FILES]
            if len({i.filename for i in infos}) != len(infos):
                raise ValueError("duplicate archive member")
            if sum(i.file_size for i in infos)>MAX_TOTAL or any(i.file_size>MAX_MEMBER for i in infos):
                raise ValueError("archive members exceed safety limits")
            if not infos or not any(i.filename in ("fixed_recommendations.json","system_audit.jsonl") for i in infos):
                raise ValueError("not a supported native diagnostic archive")
            m=read_member(z,"export_manifest.json",{})
            version=short(m.get("version")) if isinstance(m,dict) else None
            version=version or "UNKNOWN"
            recs=read_member(z,"fixed_recommendations.json",[])
            audit=read_member(z,"system_audit.jsonl",[])
            if not isinstance(recs,list) or not isinstance(audit,list):
                raise ValueError("unsupported archive schema")
            counts={"recommendation_records":len(recs),"audit_records":len(audit)}
            c.execute("INSERT INTO imports VALUES(?,?,?,?,?)",(h,path.name,version,now(),canonical(counts)))
            def insert(kind,identity,revision,payload):
                c.execute("INSERT OR IGNORE INTO evidence VALUES(?,?,?,?,?,?)",
                          (kind,identity,revision,version,canonical(payload),h))
            for r in recs:
                if not isinstance(r,dict):
                    raise ValueError("invalid recommendation row")
                # Preserve revisions; do not treat changes in outcome as independent signals.
                rid=r.get("id")
                identity=version+":"+str(rid) if rid not in (None,"") else "unidentified:"+digest(r)
                insert("recommendation",identity,digest(r),select_rec(r))
            for r in audit:
                if not isinstance(r,dict):
                    raise ValueError("invalid audit row")
                # Exact native-row deduplication, not a claim of request-ID reconciliation.
                key=digest(r)
                insert("audit",key,key,select_audit(r))
            for name in FILES[3:]:
                value=read_member(z,name,None)
                if value is not None:
                    key=digest(value)
                    # Preserve count and provenance; not an inferred outcome.
                    insert("research_manifest",name+":"+key,key,
                           {"member":name,"records":len(value) if isinstance(value,(list,dict)) else None})
    return True
def report(home):
    with open_db(home) as c:
        imports=[dict(r) for r in c.execute("SELECT name,version,at FROM imports ORDER BY at DESC")]
        rec_count=c.execute("SELECT COUNT(DISTINCT identity) FROM evidence WHERE kind='recommendation'").fetchone()[0]
        audit=[json.loads(r[0]) for r in c.execute("SELECT payload FROM evidence WHERE kind='audit'")]
        jobs=[dict(r) for r in c.execute("SELECT * FROM jobs ORDER BY name")]
    scans=[a["details"].get("elapsed_ms") for a in audit
           if a["event"]=="FIXED_SCAN_PROFILE" and a["category"]=="RUNTIME"]
    durations=[v/1000 for v in scans if number(v) and v>=0]
    traces=[a for a in audit if a["event"]=="REQUEST_FINISHED" and a["category"]=="API_HTTP_TRACE"]
    incidents=[a for a in traces if a["details"].get("http_status")==429]
    counts={}
    for a in traces:
        d=a["details"]; key=str(d.get("account","UNKNOWN"))+" "+str(d.get("endpoint","UNKNOWN"))
        t=counts.setdefault(key,{"requests":0,"2xx":0,"429":0,"other":0})
        t["requests"]+=1
        status=d.get("http_status")
        t["2xx" if number(status) and 200<=status<300 else "429" if status==429 else "other"]+=1
    hypotheses=[]
    if incidents:
        hypotheses.append("Investigate observed 429s using request dispatch counts; broker hidden limits remain unknown.")
    if durations and statistics.median(durations)>90:
        hypotheses.append("Benchmark discovery, detail and pacing separately; median scan profile exceeds 90 seconds.")
    if not imports:
        hypotheses.append("Import native diagnostics; no sample means no performance conclusion.")
    replay_path=home/"reports"/"timing_summary.json"
    replay=json.loads(replay_path.read_text()) if replay_path.exists() else None
    return {"timing_replay":replay,"at":now(),"mode":"RESEARCH_ONLY","live_execution":False,"base":BASE,
            "source_locks":source_locks(),"imports":imports,"recommendation_identities":rec_count,
            "audit_exact_unique_rows":len(audit),"scan_profiles_with_duration":len(durations),
            "scan_median_seconds":round(statistics.median(durations),2) if durations else None,
            "request_finished_exact_rows":len(traces),"http_429_exact_rows":len(incidents),
            "endpoints":counts,"incidents":incidents[:100],"jobs":jobs,"hypotheses":hypotheses,
            "realized_pnl":None,"verified_win_rate":None,
            "limitations":["Exact-row deduplication is not broker-order reconciliation.",
              "Recommendation identity is version + native ID; cross-version identity is unverified.",
              "Scan profiles are not independently verified as completed scans.",
              "No live feed, strategy execution, external news or broker GTT access in this release."]}
def atomic_json(path,value):
    tmp=path.with_suffix(".tmp")
    tmp.write_text(json.dumps(value,indent=2,ensure_ascii=False),encoding="utf-8")
    tmp.replace(path)
def backup(home):
    p=home/"backups"/(datetime.now(IST).strftime("%Y-%m-%d")+".sqlite3")
    tmp=p.with_suffix(".tmp")
    with open_db(home) as source, sqlite3.connect(tmp) as destination:
        source.backup(destination)
        if destination.execute("PRAGMA integrity_check").fetchone()[0]!="ok":
            raise RuntimeError("backup integrity check failed")
    tmp.replace(p)
def git_watch(home):
    # Read only: fixed remote, no pull, checkout, code execution or credential prompt.
    env=dict(os.environ,GIT_TERMINAL_PROMPT="0",GIT_CONFIG_NOSYSTEM="1",GIT_CONFIG_GLOBAL=os.devnull)
    p=subprocess.run(["git","-c","credential.helper=","-c","core.sshCommand=false",
                      "ls-remote",REMOTE,"refs/heads/main","refs/heads/v10009-consolidated-20261216"],
                     capture_output=True,text=True,timeout=25,env=env,cwd="/",check=True)
    refs={}
    for line in p.stdout.splitlines():
        parts=line.split()
        if len(parts)==2 and len(parts[0])==40 and all(x in "0123456789abcdef" for x in parts[0]):
            refs[parts[1]]=parts[0]
    if not refs:
        raise RuntimeError("No monitored refs returned")
    target=home/"reports"/"github_refs.json"
    previous=json.loads(target.read_text()) if target.exists() else {}
    if refs!=previous:
        with open_db(home) as c:
            c.execute("INSERT INTO journal(at,kind,payload) VALUES(?,?,?)",
                      (now(),"GITHUB_REFS_CHANGED",canonical({"previous":previous,"current":refs})))
    atomic_json(target,refs)
    job(home,"GitHub watcher","OK","Observed refs; no changes applied")
def ollama_summary(home,model):
    # Only aggregate evidence, no raw logs, secrets, tools or commands.
    r=report(home)
    evidence={k:r[k] for k in ("recommendation_identities","scan_profiles_with_duration",
                "scan_median_seconds","request_finished_exact_rows","http_429_exact_rows","hypotheses","limitations")}
    data=canonical({"model":model,"stream":False,"prompt":"Suggest research-only hypotheses from these aggregate observations. No live recommendations. Clearly label unknowns. "+canonical(evidence)}).encode()
    req=urllib.request.Request("http://127.0.0.1:11434/api/generate",data=data,
                               headers={"Content-Type":"application/json"})
    # No redirects, no ambient proxy; local model output is inert text.
    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self,*args,**kwargs):
            return None
    opener=urllib.request.build_opener(urllib.request.ProxyHandler({}),NoRedirect())
    with opener.open(req,timeout=90) as response:
        result=json.loads(response.read(1024*1024))
    text=str(result.get("response",""))[:12000]
    atomic_json(home/"reports"/"llm_hypotheses.json",{"at":now(),"unvalidated":True,"model":model,"text":text})
    job(home,"Local model","OK","Research notes saved; no actions executed")
def run_replay(home):
    """Run the inherited post-Fixed timing replay; no inferred candles or signals."""
    candles=home/"replay"/"candles.csv"
    signals=home/"replay"/"signals.csv"
    if not candles.is_file() or not signals.is_file():
        job(home,"Timing replay","WAITING","Provide candles.csv and signals.csv in replay folder")
        return
    if any(p.is_symlink() or p.stat().st_size>MAX_MEMBER for p in (candles,signals)):
        raise ValueError("invalid replay input")
    inherited=ROOT/"backend/app/adaptive_timeframe_replay.py"
    b=inherited.read_bytes()
    sha=hashlib.sha1(b"blob "+str(len(b)).encode()+b"\0"+b).hexdigest()
    if sha!="d14e2a82df82f0ccb2dacedd6e020b9e4e3cc3eb":
        raise RuntimeError("Inherited replay source changed; review required")
    inputs={"candles_sha256":file_hash(candles),"signals_sha256":file_hash(signals),
            "replay_blob":sha,"stop_pct":2.0}
    target=home/"reports"/"timing_summary.json"
    if target.exists() and json.loads(target.read_text()).get("inputs")==inputs:
        return
    # The inherited CLI is pinned to the reviewed source blob and has no broker connection.
    result=subprocess.run([sys.executable,str(inherited),"--candles",str(candles),
                           "--signals",str(signals),"--stop-pct","2"],
                          capture_output=True,text=True,timeout=180,check=True)
    if inputs["candles_sha256"]!=file_hash(candles) or inputs["signals_sha256"]!=file_hash(signals):
        raise RuntimeError("Replay inputs changed while reading")
    out=json.loads(result.stdout)
    if out.get("research_only") is not True or out.get("realized_pnl") is not False:
        raise RuntimeError("Invalid research output")
    # Keep per-event evidence separately; UI gets summary only.
    atomic_json(home/"reports"/"timing_events.json",out)
    atomic_json(target,{"at":now(),"inputs":inputs,"assumptions":out["assumptions"],
                        "summary":out["summary"],"research_only":True,
                        "limitations":["Post-Fixed timing only; not full strategy parity.",
                                       "No GTT/trailing or broker fills modeled.",
                                       "No automatic promotion; use independent sessions."]})
    job(home,"Timing replay","OK","Matched opportunity comparison written")
def cycle(home,stop,model,watch):
    last_git=last_model=0
    last_day=None
    while not stop.is_set():
        new=0
        for path in sorted((home/"inbox").glob("*.zip")):
            if stop.is_set():
                break
            try:
                if path.is_symlink():
                    continue
                new+=int(ingest(home,path))
            except Exception as e:
                job(home,"Import "+path.name,"ERROR",type(e).__name__+": "+str(e)[:200])
        job(home,"Diagnostic import","OK",str(new)+" new archive(s); see individual errors")
        if watch and time.monotonic()-last_git>=1800 or watch and last_git==0:
            last_git=time.monotonic()
            try:
                git_watch(home)
            except Exception as e:
                job(home,"GitHub watcher","ERROR",type(e).__name__)
        day=datetime.now(IST).date()
        if day!=last_day:
            try:
                backup(home)
                last_day=day
                job(home,"Database backup","OK","Daily SQLite snapshot verified")
            except Exception as e:
                job(home,"Database backup","ERROR",type(e).__name__)
        if model and (last_model==0 or time.monotonic()-last_model>=3600):
            last_model=time.monotonic()
            try:
                ollama_summary(home,model)
            except Exception as e:
                job(home,"Local model","ERROR",type(e).__name__)
        try:
            run_replay(home)
        except Exception as e:
            job(home,"Timing replay","ERROR",type(e).__name__)
        try:
            atomic_json(home/"reports"/"latest.json",report(home))
            job(home,"Research cycle","OK","Evidence report refreshed")
        except Exception as e:
            job(home,"Research cycle","ERROR",type(e).__name__)
        stop.wait(60)
def handler(home,port):
    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            if self.headers.get("Host") not in ("127.0.0.1:"+str(port),"localhost:"+str(port)):
                self.send_error(403); return
            if self.path=="/":
                body=(Path(__file__).with_name("index.html")).read_bytes()
                content_type="text/html; charset=utf-8"
            elif self.path=="/api/status":
                body=canonical(report(home)).encode()
                content_type="application/json; charset=utf-8"
            elif self.path=="/api/local-notes":
                p=home/"reports"/"llm_hypotheses.json"
                body=p.read_bytes() if p.exists() else b'{"text":"No local model report."}'
                content_type="application/json; charset=utf-8"
            else:
                self.send_error(404); return
            self.send_response(200)
            self.send_header("Content-Type",content_type)
            self.send_header("Content-Length",str(len(body)))
            self.send_header("Cache-Control","no-store")
            self.send_header("X-Content-Type-Options","nosniff")
            self.send_header("X-Frame-Options","DENY")
            self.send_header("Content-Security-Policy","default-src 'none'; script-src 'self' 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'")
            self.end_headers()
            self.wfile.write(body)
        def log_message(self,*args):
            pass
    return Handler
def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--home",type=Path,default=Path.home()/"Library/Application Support/PhayraAutonomous")
    parser.add_argument("--port",type=int,default=8765)
    parser.add_argument("--watch-github",action="store_true")
    parser.add_argument("--ollama-model",default="")
    parser.add_argument("--once",action="store_true",help="Import inbox and write report without serving")
    args=parser.parse_args()
    os.umask(0o077)
    home=args.home.expanduser().resolve()
    init(home)
    # One local service per evidence directory, even if a different port is requested.
    lock=(home/"service.lock").open("a+")
    try:
        fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
    except BlockingIOError:
        parser.error("This evidence directory already has a running service.")
    if args.once:
        for path in sorted((home/"inbox").glob("*.zip")):
            if not path.is_symlink():
                ingest(home,path)
        run_replay(home)
        backup(home)
        atomic_json(home/"reports"/"latest.json",report(home))
        print(canonical(report(home)))
        return
    server=ThreadingHTTPServer(("127.0.0.1",args.port),handler(home,args.port))
    stop=threading.Event()
    worker=threading.Thread(target=cycle,args=(home,stop,args.ollama_model,args.watch_github),daemon=True)
    worker.start()
    print("Phayra RESEARCH ONLY: http://127.0.0.1:"+str(args.port),flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        stop.set()
        server.server_close()
        worker.join(timeout=5)
if __name__=="__main__":
    main()
