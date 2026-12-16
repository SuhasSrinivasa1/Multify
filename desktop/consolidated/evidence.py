"""Deterministic point-in-time evidence graph. Research only; never grants order authority."""
from __future__ import annotations
import csv, hashlib, json, math, re, sqlite3, unicodedata
from collections import Counter, defaultdict
from pathlib import Path
ALLOWED_KINDS={"fixed","factor","news","working_range","candle","institutional","fundamental","equity","swing","forecast","univest","outcome","execution","protection","daily_top_five"}
SYMBOL_RE=re.compile(r"^[A-Z0-9][A-Z0-9&.\-]{0,29}$")
def canon(value): return json.dumps(value,sort_keys=True,separators=(",",":"),ensure_ascii=False,allow_nan=False)
def sha(value): return hashlib.sha256(canon(value).encode("utf-8")).hexdigest()
def finite_ms(value): return isinstance(value,(int,float)) and not isinstance(value,bool) and math.isfinite(value) and value>0
def normalize(value):
    value=unicodedata.normalize("NFKD",str(value or "")).encode("ascii","ignore").decode().upper()
    return re.sub(r"[^A-Z0-9]+"," ",value).strip()
def load_symbol_master(path):
    path=Path(path)
    if not path.is_file() or path.is_symlink() or path.stat().st_size>16*1024*1024:
        return {"by_symbol":{},"by_name":{},"status":"NO_SYMBOL_MASTER"}
    by_symbol,by_name={},defaultdict(list)
    with path.open("r",encoding="utf-8-sig",newline="") as stream:
        reader=csv.DictReader(stream)
        if not reader.fieldnames: return {"by_symbol":{},"by_name":{},"status":"INVALID_SYMBOL_MASTER"}
        headers={normalize(k).replace(" ",""):k for k in reader.fieldnames}
        sym_key=next((headers[k] for k in ("SYMBOL","TCKRSYMB") if k in headers),None)
        name_key=next((headers[k] for k in ("NAMEOFCOMPANY","COMPANYNAME","NAME") if k in headers),None)
        isin_key=next((headers[k] for k in ("ISINNUMBER","ISIN") if k in headers),None)
        if not sym_key or not name_key: return {"by_symbol":{},"by_name":{},"status":"INVALID_SYMBOL_MASTER"}
        count=0
        for row in reader:
            symbol=str(row.get(sym_key,"")).strip().upper(); name=str(row.get(name_key,"")).strip()
            isin=str(row.get(isin_key,"")).strip() if isin_key else ""
            if not SYMBOL_RE.fullmatch(symbol) or not name: continue
            item={"symbol":symbol,"company":name,"isin":isin or None}; by_symbol[symbol]=item
            key=normalize(name)
            if len(key)>=5: by_name[key].append(item)
            count+=1
    return {"by_symbol":by_symbol,"by_name":dict(by_name),"status":"READY" if count>=1000 else "INCOMPLETE_SYMBOL_MASTER","rows":count}
def resolve_issuer(headline,master):
    if not master or master.get("status")!="READY":
        return {"status":"UNRESOLVED_NO_VALID_MASTER","symbol":None,"isin":None,"company":None}
    text=normalize(headline)
    explicit=re.findall(r"\bNSE\s*[:\-]\s*([A-Z0-9&.\-]{1,30})\b",str(headline or "").upper())
    for candidate in explicit:
        item=master["by_symbol"].get(candidate)
        if item: return {"status":"RESOLVED_EXPLICIT_SYMBOL","symbol":item["symbol"],"isin":item["isin"],"company":item["company"]}
    padded=" "+text+" "; matches=[]
    for name,items in master["by_name"].items():
        if " "+name+" " in padded: matches.extend(items)
    unique={x["symbol"]:x for x in matches}
    if len(unique)==1:
        item=next(iter(unique.values()))
        return {"status":"RESOLVED_EXACT_COMPANY_NAME","symbol":item["symbol"],"isin":item["isin"],"company":item["company"]}
    if len(unique)>1: return {"status":"AMBIGUOUS_MULTIPLE_ISSUERS","symbol":None,"isin":None,"company":None}
    return {"status":"UNRESOLVED_NO_EXACT_ISSUER","symbol":None,"isin":None,"company":None}
def classify_news(title,summary=""):
    text=normalize(str(title or "")+" "+str(summary or ""))
    positive=("CREDIT RATING UPGRADED","RATING UPGRADE","REGULATORY APPROVAL RECEIVED","USFDA APPROVAL","PATENT GRANTED","ORDER AWARDED","CONTRACT AWARDED","CONTRACT AWARD","ORDER SECURED","ORDERS SECURED","RECEIPT OF ORDER","LETTER OF AWARD","GUIDANCE RAISED","PROFIT INCREASED","PROFIT ROSE","PROFIT GREW","REVENUE INCREASED","REVENUE ROSE","REVENUE GREW","DEBT REDUCED")
    negative=("FRAUD","INSOLVENCY","PAYMENT DEFAULT","DEFAULTED","RATING DOWNGRADE","ORDER CANCELLED","CONTRACT TERMINATED","GUIDANCE CUT","PROFIT DECLINED","LOSS WIDENED","REVENUE DECLINED","REGULATORY WARNING","SHOW CAUSE NOTICE","PENALTY IMPOSED","NET LOSS","LICENSE REVOKED","LICENCE REVOKED","CONTRACT CANCELLATION","CREDIT RATING CUT")
    uncertain=("NOT RECEIVED","NOT APPROVED","NOT AWARDED","NO FRAUD","NO DEFAULT","PROPOSED","SUBJECT TO APPROVAL","CLARIFICATION","RUMOUR","RUMOR","DENIED","NO ORDER","NO CONTRACT","NOT SECURED","NOT GRANTED","MAY RECEIVE","LIKELY TO RECEIVE","IN PRINCIPLE")
    good=[x for x in positive if x in text]; bad=[x for x in negative if x in text]
    sentiment="MIXED" if any(x in text for x in uncertain) or (good and bad) else "NEGATIVE" if bad else "POSITIVE" if good else "UNKNOWN"
    return {"sentiment":sentiment,"evidence":("; ".join(good+bad))[:240]}
def _first(payload,*keys):
    for key in keys:
        value=payload.get(key)
        if finite_ms(value): return int(value)
    return None
def normalize_event(kind,identity,payload,master):
    if kind not in ALLOWED_KINDS or not isinstance(payload,dict): return None
    symbol=str(payload.get("symbol") or "").strip().upper(); resolution=None
    if symbol.startswith("BSE:"): resolution="BSE_CODE_ONLY"; symbol=""
    elif symbol and not SYMBOL_RE.fullmatch(symbol): resolution="INVALID_SYMBOL"; symbol=""
    if kind=="news" and not symbol:
        match=resolve_issuer(payload.get("headline") or payload.get("title"),master)
        symbol,resolution=match.get("symbol") or "",match.get("status"); isin=match.get("isin")
    else:
        isin=payload.get("isin") or payload.get("isinNumber")
        resolution=resolution or payload.get("issuerResolution") or ("SOURCE_SYMBOL" if symbol else "MISSING_SYMBOL")
    published=_first(payload,"publishedAtMs","published_at_ms","publicationAtMs","generatedAtMs","evaluation_completed_at_ms","asOfMs","as_of_ms")
    received=_first(payload,"firstSeenAtMs","receivedAtMs","received_at_ms","ingestedAtMs","observedAtMs")
    if kind in ("fixed","working_range","candle","equity","swing","forecast","univest","daily_top_five") and published is None:
        published=_first(payload,"decisionAtMs","decision_at_ms","createdAtMs")
    available=max(x for x in (published,received) if x is not None) if published is not None or received is not None else None
    decision=_first(payload,"decisionAtMs","decision_at_ms","generatedAtMs","recommendationAtMs")
    if kind=="fixed" and decision is None: decision=published
    strategy=payload.get("strategy") or payload.get("engine") or {"fixed":"Fixed","working_range":"Working Range","candle":"Candle","equity":"Equity","swing":"Swing","forecast":"Forecast","univest":"Univest","institutional":"Institutional","fundamental":"Fundamentals","news":"News","outcome":"Outcome","execution":"Execution","protection":"Protection","daily_top_five":"Daily Top 5"}.get(kind,"UNCLASSIFIED")
    source_id=str(identity); content_hash=sha(payload); evidence_id=sha({"kind":kind,"source_id":source_id,"content_hash":content_hash})
    return {"evidence_id":evidence_id,"kind":kind,"strategy":str(strategy),"source_id":source_id,"source_hash":content_hash,
        "source":payload.get("source") or payload.get("sourceUrl"),"source_verified":payload.get("sourceVerified") is True,
        "symbol":symbol or None,"isin":isin,"issuer_resolution":resolution,"published_at_ms":published,
        "received_at_ms":received,"available_at_ms":available,"decision_at_ms":decision,
        "status":str(payload.get("status") or "UNKNOWN"),"sentiment":str(payload.get("sentiment") or payload.get("direction") or "UNKNOWN"),
        "sample_n":payload.get("sample_n") if type(payload.get("sample_n")) is int else None,"payload":payload}
def relation(event,decision_ms):
    pub,available=event.get("published_at_ms"),event.get("available_at_ms")
    if available is not None and available<=decision_ms: return "AVAILABLE_BEFORE_DECISION"
    if pub is not None and pub<=decision_ms and available is not None and available>decision_ms: return "PUBLISHED_BUT_NOT_RECEIVED_AT_DECISION"
    if pub is not None and pub>decision_ms: return "PUBLISHED_AFTER_DECISION"
    return "UNKNOWN_TIME"
def build_graph(rows,master=None):
    master=master or {"by_symbol":{},"by_name":{},"status":"NO_SYMBOL_MASTER"}; nodes=[]
    for row in rows:
        if isinstance(row,dict):
            item=normalize_event(row.get("kind"),row.get("id") or row.get("source_id"),row.get("payload") or {},master)
            if item: nodes.append(item)
    decisions=[x for x in nodes if x.get("decision_at_ms") is not None and x.get("kind") in ("fixed","working_range","candle","equity","swing","forecast","univest","daily_top_five")]
    max_age={"news":7*86400_000,"factor":2*3600_000,"institutional":120*86400_000,"fundamental":400*86400_000,"equity":400*86400_000,"outcome":60*86400_000,"execution":14*86400_000,"protection":14*86400_000,"daily_top_five":30*86400_000}
    edges=[]; seen=set(); by_symbol=defaultdict(list); by_isin=defaultdict(list)
    for node in nodes:
        if node.get("symbol"): by_symbol[str(node["symbol"]).upper()].append(node)
        if node.get("isin"): by_isin[str(node["isin"]).upper()].append(node)
    max_age={"news":7*86400_000,"factor":2*3600_000,"institutional":120*86400_000,
        "fundamental":400*86400_000,"equity":400*86400_000,"outcome":60*86400_000,
        "execution":14*86400_000,"protection":14*86400_000,"daily_top_five":30*86400_000}
    for decision in decisions:
        if not decision.get("symbol") and not decision.get("isin"): continue
        candidates=[]; candidate_ids=set()
        for event in (by_isin.get(str(decision.get("isin") or "").upper(),[]) if decision.get("isin") else [])+(
            by_symbol.get(str(decision.get("symbol") or "").upper(),[]) if decision.get("symbol") else []):
            if event["evidence_id"] not in candidate_ids:
                candidates.append(event); candidate_ids.add(event["evidence_id"])
        for event in candidates:
            if event["evidence_id"]==decision["evidence_id"]: continue
            if decision.get("isin") and event.get("isin") and str(decision["isin"]).upper()!=str(event["isin"]).upper(): continue
            if decision.get("symbol") and event.get("symbol") and str(decision["symbol"]).upper()!=str(event["symbol"]).upper(): continue
            if not (decision.get("isin") and event.get("isin") and str(decision["isin"]).upper()==str(event["isin"]).upper()) and not (
                decision.get("symbol") and event.get("symbol") and str(decision["symbol"]).upper()==str(event["symbol"]).upper()): continue
            anchor=event.get("available_at_ms") or event.get("published_at_ms")
            if anchor is not None and abs(anchor-decision["decision_at_ms"])>max_age.get(event["kind"],7*86400_000): continue
            rel=relation(event,decision["decision_at_ms"]); key=(decision["evidence_id"],event["evidence_id"],rel)
            if key in seen: continue
            seen.add(key)
            edges.append({"edge_id":sha({"decision":key[0],"evidence":key[1],"relation":rel}),
                "recommendation_id":decision["source_id"],"recommendation_strategy":decision["strategy"],
                "evidence_id":event["evidence_id"],"evidence_kind":event["kind"],"symbol":decision.get("symbol") or event.get("symbol"),
                "isin":decision.get("isin") or event.get("isin"),"relation":rel,
                "point_in_time_eligible":rel=="AVAILABLE_BEFORE_DECISION","published_at_ms":event.get("published_at_ms"),
                "received_at_ms":event.get("received_at_ms"),"available_at_ms":event.get("available_at_ms"),
                "decision_at_ms":decision["decision_at_ms"],"sentiment":event.get("sentiment","UNKNOWN"),
                "source":event.get("source"),"source_verified":event.get("source_verified",False),
                "source_hash":event.get("source_hash"),"sample_n":event.get("sample_n")})
            if len(edges)>=50000: break
        if len(edges)>=50000: break
    counts=Counter(x["kind"] for x in nodes); resolved=sum(1 for x in nodes if x["kind"]=="news" and x.get("symbol"))
    unresolved=sum(1 for x in nodes if x["kind"]=="news" and not x.get("symbol")); rel_counts=Counter(x["relation"] for x in edges)
    return {"schema":"phayra-evidence-graph-v1","status":"DESCRIPTIVE_POINT_IN_TIME_LINKS",
        "symbol_master_status":master.get("status","UNKNOWN"),"symbol_master_rows":master.get("rows",0),
        "node_count":len(nodes),"decision_count":len(decisions),"edge_count":len(edges),
        "news_symbol_resolved":resolved,"news_symbol_unresolved":unresolved,"source_counts":dict(sorted(counts.items())),
        "relation_counts":dict(sorted(rel_counts.items())),"nodes":nodes[:20000],"edges":edges[:50000],
        "limitations":["Issuer joins require an exact unique symbol or company-name match.","Receipt time, not publication time alone, determines point-in-time availability.",
        "Edges are descriptive associations, not causal evidence or trade authorization.","Missing timestamps, symbols and source verification remain UNKNOWN."]}
def ingest_external_events(home):
    home=Path(home); folder=home/"evidence-inbox"
    if not folder.exists(): return {"state":"WAITING","imported":0,"invalid":0}
    db=home/"intelligence.sqlite3"; db.parent.mkdir(parents=True,exist_ok=True); imported=invalid=0
    with sqlite3.connect(db) as conn:
        conn.execute("CREATE TABLE IF NOT EXISTS events(kind TEXT,id TEXT,revision TEXT,payload TEXT,PRIMARY KEY(kind,id,revision))")
        conn.execute("CREATE TABLE IF NOT EXISTS evidence_imports(hash TEXT PRIMARY KEY)")
        for path in sorted(folder.glob("*.jsonl")):
            if path.is_symlink() or path.stat().st_size>128*1024*1024: invalid+=1; continue
            digest=hashlib.sha256(path.read_bytes()).hexdigest()
            if conn.execute("SELECT 1 FROM evidence_imports WHERE hash=?",(digest,)).fetchone(): continue
            for line in path.read_text(encoding="utf-8").splitlines():
                try:
                    row=json.loads(line); kind=row["kind"]; source_id=row["source_id"]; payload=row["payload"]
                    if kind not in ALLOWED_KINDS or not isinstance(source_id,str) or not source_id.strip() or not isinstance(payload,dict): raise ValueError()
                    revision=sha(payload); identity="EXTERNAL:"+source_id.strip()
                    conn.execute("INSERT OR IGNORE INTO events VALUES(?,?,?,?)",(kind,identity,revision,canon(payload))); imported+=1
                except (ValueError,KeyError,TypeError,json.JSONDecodeError): invalid+=1
            conn.execute("INSERT OR IGNORE INTO evidence_imports VALUES(?)",(digest,))
    return {"state":"IMPORTED" if imported else "NO_NEW_EVENTS","imported":imported,"invalid":invalid}
def build_from_db(home):
    home=Path(home); db=home/"intelligence.sqlite3"; rows=[]
    if db.is_file():
        with sqlite3.connect(db) as conn:
            exists=conn.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='events'").fetchone()
            if exists: rows=[{"kind":k,"id":i,"payload":json.loads(p)} for k,i,r,p in conn.execute("SELECT kind,id,revision,payload FROM events ORDER BY kind,id,revision")]
    master_path=next((p for p in (home/"reference"/"nse_equity_master.csv",home/"reference"/"EQUITY_L.csv",home/"reference"/"symbol_master.csv") if p.is_file()),None)
    master=load_symbol_master(master_path) if master_path else {"by_symbol":{},"by_name":{},"status":"NO_SYMBOL_MASTER"}
    graph=build_graph(rows,master); target=home/"evidence_graph.json"; temp=target.with_suffix(".tmp")
    temp.write_text(json.dumps(graph,ensure_ascii=False,indent=2),encoding="utf-8"); temp.replace(target)
    return graph
