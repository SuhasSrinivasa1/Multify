"""Official public-source discovery helpers. No broker credentials or order endpoints."""
from __future__ import annotations
import csv,hashlib,json,time,urllib.request
from pathlib import Path
NSE_SYMBOL_MASTER_URL="https://nsearchives.nseindia.com/content/equities/EQUITY_L.csv"
RSS_FEEDS=(("NSE_ANNOUNCEMENTS","https://nsearchives.nseindia.com/content/RSS/Online_announcements.xml"),
("NSE_FINANCIAL_RESULTS","https://nsearchives.nseindia.com/content/RSS/Financial_Results.xml"),
("BSE_ANNOUNCEMENTS","https://www.bseindia.com/data/xml/announcements.aspx"))
class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs): return None
def fetch_text(url,limit=8*1024*1024,timeout=20):
    req=urllib.request.Request(url,headers={"User-Agent":"PhayraEvidenceResearch/1.0","Accept":"text/csv,application/rss+xml,application/xml,text/xml,*/*"})
    opener=urllib.request.build_opener(urllib.request.ProxyHandler({}),NoRedirect())
    with opener.open(req,timeout=timeout) as response: data=response.read(limit+1)
    if len(data)>limit: raise ValueError("source size limit exceeded")
    if data.lstrip().lower().startswith((b"<!doctype",b"<!entity")): raise ValueError("unsafe XML/HTML declaration")
    return data
def refresh_symbol_master(home,force=False):
    home=Path(home); folder=home/"reference"; folder.mkdir(parents=True,exist_ok=True)
    path=folder/"nse_equity_master.csv"; manifest=folder/"nse_equity_master.json"
    if path.is_file() and not path.is_symlink() and not force:
        try:
            meta=json.loads(manifest.read_text())
            if time.time()*1000-int(meta.get("retrieved_at_ms",0))<24*3600_000:
                return {"state":"CACHED","rows":meta.get("rows",0),"sha256":meta.get("sha256")}
        except (OSError,ValueError,TypeError): pass
    try:
        raw=fetch_text(NSE_SYMBOL_MASTER_URL,limit=8*1024*1024); text=raw.decode("utf-8-sig")
        reader=csv.DictReader(text.splitlines()); headers={str(k).strip().upper():k for k in (reader.fieldnames or [])}
        if "SYMBOL" not in headers or "NAME OF COMPANY" not in headers or "ISIN NUMBER" not in headers: raise ValueError("NSE symbol master required columns missing")
        rows=0; symbols=set()
        for row in reader:
            symbol=str(row.get(headers["SYMBOL"],"")).strip().upper(); company=str(row.get(headers["NAME OF COMPANY"],"")).strip()
            if symbol and company: rows+=1; symbols.add(symbol)
        if rows<1000 or len(symbols)<1000: raise ValueError("NSE symbol master incomplete")
        digest=hashlib.sha256(raw).hexdigest(); tmp=path.with_suffix(".tmp"); tmp.write_bytes(raw); tmp.replace(path)
        record={"source":NSE_SYMBOL_MASTER_URL,"retrieved_at_ms":int(time.time()*1000),"rows":rows,"unique_symbols":len(symbols),"sha256":digest,"status":"VERIFIED_FORMAT_AND_COVERAGE"}
        temp=manifest.with_suffix(".tmp"); temp.write_text(json.dumps(record,indent=2)); temp.replace(manifest)
        return {"state":"REFRESHED","rows":rows,"sha256":digest}
    except Exception as exc:
        return {"state":"ERROR","error":type(exc).__name__,"retained_previous":path.is_file(),"source":NSE_SYMBOL_MASTER_URL}
