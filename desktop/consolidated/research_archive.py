"""Private Android research-archive ingestion for point-in-time Phayra evidence."""
from __future__ import annotations
import hashlib,json,re,sqlite3,tempfile,time
from datetime import datetime,time as dt_time
from pathlib import Path
from zoneinfo import ZoneInfo
IST=ZoneInfo("Asia/Kolkata")
SENSITIVE=re.compile(r"(?:order.?id|gtt.?id|token|secret|api.?key|account|client.?id|password|authorization|phone|email|bank|upi)",re.I)
def safe(value,depth=0):
    if depth>6:return None
    if isinstance(value,dict):return {str(k):safe(v,depth+1) for k,v in value.items() if not SENSITIVE.search(str(k))}
    if isinstance(value,list):return [safe(x,depth+1) for x in value[:2000]]
    if isinstance(value,str):return value[:8000]
    if value is None or isinstance(value,(bool,int,float)):return value
    if isinstance(value,bytes):return None
    return str(value)[:500]
def digest(value):
    return hashlib.sha256(json.dumps(value,sort_keys=True,separators=(",",":"),ensure_ascii=False,default=str).encode()).hexdigest()
def parse_time(value):
    if isinstance(value,(int,float)) and not isinstance(value,bool) and value>0:return int(value if value>10**11 else value*1000)
    if not isinstance(value,str):return None
    raw=value.strip()
    try:
        if re.fullmatch(r"\d{8}",raw): d=datetime.strptime(raw,"%Y%m%d").date()
        elif re.fullmatch(r"\d{4}-\d{2}-\d{2}",raw): d=datetime.strptime(raw,"%Y-%m-%d").date()
        else: d=datetime.fromisoformat(raw.replace("Z","+00:00"))
        if isinstance(d,datetime):
            if d.tzinfo is not None:return int(d.timestamp()*1000)
            return int(d.replace(tzinfo=IST).timestamp()*1000)
        return int(datetime.combine(d,dt_time(15,30),tzinfo=IST).timestamp()*1000)
    except (ValueError,TypeError,OverflowError):return None
def _timestamp(row,keys):
    for key in keys:
        if key in row:
            value=parse_time(row.get(key))
            if value:return value
    return None
def _emit(kind,source_id,payload,emit):
    if not isinstance(payload,dict):return False
    clean=safe(payload)
    if not isinstance(clean,dict) or not (clean.get("symbol") or clean.get("isin")):return False
    if len(json.dumps(clean,ensure_ascii=False,default=str))>128*1024:return False
    emit(kind,source_id,clean);return True
def _db_kind(name,table):
    lower=(name+" "+table).lower()
    if "institution" in lower or "promoter" in lower:return "institutional"
    if "large_watch" in lower or "swing" in lower:return "swing"
    if "candle" in lower:return "candle"
    if "eod" in lower or "member" in lower:return "equity"
    if "low_research" in lower or "pe_research" in lower:return "fundamental"
    return "fundamental"
def _import_database(z,name,version,imported_at,emit):
    info=z.getinfo(name)
    if info.file_size<=0 or info.file_size>128*1024*1024:return {"state":"SKIPPED_SIZE","rows":0}
    data=z.read(name)
    if not data.startswith(b"SQLite format 3\x00"):return {"state":"SKIPPED_NOT_SQLITE","rows":0}
    count=0; tables_seen=0
    with tempfile.TemporaryDirectory(prefix="phayra-research-db-") as folder:
        path=Path(folder)/Path(name).name; path.write_bytes(data)
        conn=sqlite3.connect("file:"+str(path)+"?mode=ro",uri=True)
        try:
            check=conn.execute("PRAGMA quick_check").fetchone()
            if not check or check[0]!="ok":return {"state":"SQLITE_CHECK_FAILED","rows":0}
            tables=[x[0] for x in conn.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")]
            for table in tables:
                quoted='"'+table.replace('"','""')+'"'
                cols=[x[1] for x in conn.execute("PRAGMA table_info("+quoted+")")]
                lookup={x.lower():x for x in cols}
                sym=next((lookup[x] for x in ("symbol","ticker","nse_symbol","stock_symbol") if x in lookup),None)
                isin=next((lookup[x] for x in ("isin","isin_number") if x in lookup),None)
                if not sym and not isin:continue
                cursor=conn.execute("SELECT * FROM "+quoted+" LIMIT 200000")
                latest={}; history_count={}; first_time={}; last_time={}
                for values in cursor:
                    row={cols[i]:values[i] for i in range(min(len(cols),len(values)))}
                    symbol=str(row.get(sym) or "").strip().upper() if sym else ""
                    isin_value=str(row.get(isin) or "").strip().upper() if isin else ""
                    key=("ISIN:"+isin_value) if isin_value else ("SYMBOL:"+symbol if symbol else "")
                    if not key:continue
                    ts=_timestamp(row,("published_at_ms","publishedAtMs","as_of_ms","asOfMs","updated_ms","updatedAtMs","timestamp_ms","date","day","trade_date","session_date","report_date"))
                    history_count[key]=history_count.get(key,0)+1
                    if ts:
                        first_time[key]=min(first_time.get(key,ts),ts); last_time[key]=max(last_time.get(key,ts),ts)
                    old=latest.get(key)
                    if old is None or (ts or 0)>old[0]:latest[key]=(ts or 0,row,symbol,isin_value)
                kind=_db_kind(Path(name).name,table); tables_seen+=1
                for key,(ts,row,symbol,isin_value) in latest.items():
                    row=safe(row)
                    if symbol:row["symbol"]=symbol
                    if isin_value:row["isin"]=isin_value
                    row.update({"source":"android-research-db:"+Path(name).name+":"+table,
                        "sourceVerified":False,"receivedAtMs":imported_at,"importedAtMs":imported_at,
                        "sourceTimePrecision":"ARCHIVE_IMPORT_TIME_PLUS_ROW_DATE","history_rows":history_count.get(key,1),
                        "history_first_at_ms":first_time.get(key),"history_last_at_ms":last_time.get(key),"version":version})
                    if ts:row["publishedAtMs"]=ts
                    row["availableAtMs"]=max(x for x in (ts,imported_at) if x)
                    identity=version+":"+Path(name).name+":"+table+":"+key+":"+digest(row)
                    if _emit(kind,identity,row,emit):count+=1
        finally:conn.close()
    return {"state":"IMPORTED","rows":count,"tables":tables_seen}
def _import_institutional_prefs(z,name,version,imported_at,emit):
    raw=z.read(name)
    if len(raw)>16*1024*1024:return {"state":"SKIPPED_SIZE","rows":0}
    try:outer=json.loads(raw.decode("utf-8-sig"))
    except (UnicodeDecodeError,ValueError):return {"state":"INVALID_JSON","rows":0}
    if not isinstance(outer,dict):return {"state":"INVALID_SCHEMA","rows":0}
    count=0
    for key,value in outer.items():
        try:parsed=json.loads(value) if isinstance(value,str) else value
        except (ValueError,TypeError):continue
        records=[]
        if isinstance(parsed,list):records=[x for x in parsed if isinstance(x,dict)]
        elif isinstance(parsed,dict):
            for field in ("deals","rows","reports","filings","items","outcomes","history"):
                if isinstance(parsed.get(field),list):
                    for item in parsed[field]:
                        if not isinstance(item,dict):continue
                        if isinstance(item.get("deals"),list):records.extend(x for x in item["deals"] if isinstance(x,dict))
                        elif item.get("symbol") or item.get("isin"):records.append(item)
            if not records and (parsed.get("symbol") or parsed.get("isin")):records=[parsed]
        for index,row in enumerate(records):
            payload=safe(row)
            if not isinstance(payload,dict) or not (payload.get("symbol") or payload.get("isin")):continue
            pub=_timestamp(payload,("publishedAtMs","published_at_ms","publicationAtMs","date","tradeDate","trade_date","filingDate","filing_date","reportDate"))
            payload.update({"source":"android-institutional-prefs:"+key,"sourceVerified":False,
                "receivedAtMs":imported_at,"importedAtMs":imported_at,"version":version,
                "institutional_record_family":key,"sourceTimePrecision":"ARCHIVE_IMPORT_TIME_PLUS_ROW_DATE"})
            if pub:payload["publishedAtMs"]=pub
            payload["availableAtMs"]=max(x for x in (pub,imported_at) if x)
            identity=version+":institutional-prefs:"+key+":"+str(index)+":"+digest(payload)
            if _emit("institutional",identity,payload,emit):count+=1
    return {"state":"IMPORTED","rows":count}
def ingest(zip_file,version,emit):
    """Import research DBs and named institutional disclosures, never holdings/orders."""
    imported_at=int(time.time()*1000); results=[]
    for name in zip_file.namelist():
        if name.startswith("research_db/") and name.lower().endswith((".db",".sqlite",".sqlite3")):
            results.append({"file":Path(name).name,**_import_database(zip_file,name,version,imported_at,emit)})
        elif name=="research_db/institutional_disclosure_prefs.json":
            results.append({"file":Path(name).name,**_import_institutional_prefs(zip_file,name,version,imported_at,emit)})
    return {"state":"IMPORTED" if any(x.get("rows",0)>0 for x in results) else "NO_RESEARCH_ROWS",
            "files":results,"privacy":"No holdings, orders, GTT IDs, account identifiers or credentials imported."}
