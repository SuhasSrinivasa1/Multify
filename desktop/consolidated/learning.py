"""Read-only research integrations; no broker, command generation or self deployment."""
import csv
import hashlib
import io
import json
import os
import subprocess
import sys
import time
import urllib.request
import zipfile
from pathlib import Path

ROOT=Path(__file__).resolve().parent
REMOTE="https://github.com/SuhasSrinivasa1/Multify.git"
def file_hash(p):
    h=hashlib.sha256()
    with p.open("rb") as f:
        for b in iter(lambda:f.read(1024*1024),b""): h.update(b)
    return h.hexdigest()
def write(home,name,value):
    p=home/(name+".json"); t=p.with_suffix(".tmp")
    t.write_text(json.dumps(value,indent=2)); t.replace(p)
def references(home):
    p=home/"reference"/"Phayra_Historical_Reference_Pack.zip"
    if not p.is_file(): return [["Reference pack","Not installed"]]
    try:
        with zipfile.ZipFile(p) as z:
            for n in ("assets/embedded_historic_intelligence_v2.json","assets/multify_history_seed.csv","version_reference_manifest.csv"):
                if z.getinfo(n).file_size>8*1024*1024: raise ValueError("reference member too large")
            j=json.loads(z.read("assets/embedded_historic_intelligence_v2.json"))["fixedSnapshot"]
            seed=list(csv.DictReader(io.StringIO(z.read("assets/multify_history_seed.csv").decode("utf-8-sig"))))
            manifest=list(csv.DictReader(io.StringIO(z.read("version_reference_manifest.csv").decode("utf-8-sig"))))
        return [["APK/source provenance",len(manifest)],["Embedded learning calls",len(j["learningCalls"])],
                ["Embedded research snapshots",len(j["researchSnapshots"])],["Embedded forecasts",len(j["longForecasts"])],
                ["Embedded champions",len(j["champions"])],["Seed CSV records",len(seed)],["Reference pack SHA-256",file_hash(p)]]
    except Exception as e: return [["Reference pack","ERROR: "+type(e).__name__]]
def benchmark_context(home):
    # Load the sanitized historical benchmark and governance corpus from the bundled
    # repository, a local clone, or an explicitly installed reference folder.
    roots=(ROOT.parents[1]/"docs"/"learning",
           Path(home)/"repos"/"Multify"/"docs"/"learning",
           Path(home)/"reference"/"learning")
    names=("MASTER_LEARNINGS.md","BENCHMARKS.md","NO_REPEAT_REGISTER.md",
           "DECISION_REGISTER.md","RELEASE_GATE.md","governance/CONSTITUTION.md",
           "governance/RESEARCH_ROADMAP.md","governance/FACTOR_DICTIONARY.md")
    for root in roots:
        if not root.is_dir(): continue
        sources=[]; remaining=42000
        for name in names:
            path=root/name
            if not path.is_file() or path.is_symlink() or path.stat().st_size>512*1024: continue
            content=path.read_text(encoding="utf-8",errors="replace")
            content=content[:min(9000,remaining)]
            if not content: continue
            sources.append({"path":name,"sha256":hashlib.sha256(path.read_bytes()).hexdigest(),"content":content})
            remaining-=len(content)
            if remaining<=0: break
        if sources:
            return {"status":"LOADED","root_kind":"BUNDLED_OR_LOCAL_REFERENCE","sources":sources}
    return {"status":"NOT_AVAILABLE","sources":[]}

def services(home):
    rows=[]
    for name,label in (("github","GitHub watcher"),("local_model","Local model"),("timing","Timing replay")):
        p=home/(name+".json")
        try:
            j=json.loads(p.read_text())
            rows.append([label,j.get("state","UNKNOWN"),json.dumps(j.get("evidence"),ensure_ascii=False)[:16000]])
        except Exception: rows.append([label,"WAITING","No service result"])
    return rows
def watch(home):
    env=dict(os.environ,GIT_TERMINAL_PROMPT="0",GIT_CONFIG_NOSYSTEM="1",GIT_CONFIG_GLOBAL=os.devnull)
    r=subprocess.run(["git","-c","credential.helper=","ls-remote",REMOTE,
                      "refs/heads/main","refs/heads/phayra-autonomous-mac","refs/heads/v10009-consolidated-20261216"],
                     cwd="/",env=env,capture_output=True,text=True,timeout=25,check=True)
    refs={}
    for line in r.stdout.splitlines():
        a=line.split()
        if len(a)==2 and len(a[0])==40 and all(c in "0123456789abcdef" for c in a[0]): refs[a[1]]=a[0]
    if not refs: raise RuntimeError("no refs")
    write(home,"github",{"state":"OBSERVED","evidence":refs})
def model_notes(home,model):
    r=json.loads((home/"latest.json").read_text())
    aggregate={k:r[k] for k in ("fixed_slots","range_slots","range_rejections","scan_profiles")}
    data=json.dumps({"model":model,"stream":False,"prompt":"Research only. Identify testable hypotheses and limitations. No trade recommendations or code execution. Aggregate evidence: "+json.dumps(aggregate)}).encode()
    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self,*args,**kwargs): return None
    opener=urllib.request.build_opener(urllib.request.ProxyHandler({}),NoRedirect())
    request=urllib.request.Request("http://127.0.0.1:11434/api/generate",data=data,headers={"Content-Type":"application/json"})
    with opener.open(request,timeout=90) as res: out=json.loads(res.read(1024*1024))
    write(home,"local_model",{"state":"UNVALIDATED","evidence":str(out.get("response",""))[:12000]})
def timing(home):
    candles=home/"replay"/"candles.csv"; signals=home/"replay"/"signals.csv"
    if not candles.is_file() or not signals.is_file():
        write(home,"timing",{"state":"WAITING","evidence":"Provide real timestamped candles.csv and signals.csv; no synthetic fill-ins."}); return
    if any(p.is_symlink() or p.stat().st_size>128*1024*1024 for p in (candles,signals)): raise ValueError("invalid input")
    source=ROOT/"replay.py"
    b=source.read_bytes()
    if hashlib.sha1(b"blob "+str(len(b)).encode()+b"\0"+b).hexdigest()!="d14e2a82df82f0ccb2dacedd6e020b9e4e3cc3eb": raise RuntimeError("replay source mismatch")
    inputs=[file_hash(candles),file_hash(signals)]
    target=home/"timing.json"
    if target.exists() and json.loads(target.read_text()).get("inputs")==inputs: return
    r=subprocess.run([sys.executable,str(source),"--candles",str(candles),"--signals",str(signals),"--stop-pct","2"],capture_output=True,text=True,timeout=180,check=True)
    if inputs!=[file_hash(candles),file_hash(signals)]: raise RuntimeError("inputs changed")
    j=json.loads(r.stdout)
    if j.get("research_only") is not True: raise ValueError("invalid output")
    write(home,"timing_events",j)
    write(home,"timing",{"state":"SIMULATED","inputs":inputs,"evidence":{"summary":j["summary"],"assumptions":j["assumptions"],"limitations":"Post-Fixed entry timing only, entry-relative horizons, no GTT or fills; NO_ENTRY may include incomplete evidence. Never use as full strategy comparison."}})
def worker(home,stop,watch_enabled,model):
    last={}
    jobs=[("timing",60,lambda:timing(home))]
    if watch_enabled: jobs.append(("github",1800,lambda:watch(home)))
    else: write(home,"github",{"state":"DISABLED","evidence":"Start with --watch-github to observe refs."})
    if model: jobs.append(("local_model",3600,lambda:model_notes(home,model)))
    else: write(home,"local_model",{"state":"DISABLED","evidence":"Start with --ollama-model MODEL_NAME to use a local Ollama model."})
    while not stop.is_set():
        for name,interval,fn in jobs:
            if name in last and time.monotonic()-last[name]<interval: continue
            last[name]=time.monotonic()
            try: fn()
            except Exception as e: write(home,name,{"state":"ERROR","evidence":type(e).__name__})
        stop.wait(15)
