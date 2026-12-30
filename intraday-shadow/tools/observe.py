"""Optional private research host. Only the official SDK market-depth subscription is used.
Run 'python observe.py capture SYMBOL...' then Ctrl-C to finish. Data remains on this host.
Use 'python observe.py study study.mib' to align depth with Android evidence, if timestamps overlap.
"""
import math,time,sqlite3,os,sys,struct,getpass,logging,csv,io,threading,contextlib,json
from pathlib import Path
from datetime import datetime
from zoneinfo import ZoneInfo
from urllib.request import urlopen
IST=ZoneInfo('Asia/Kolkata')
def ms():return time.time_ns()//1000000
def day(ts):return datetime.fromtimestamp(ts/1000,IST).date()
def depth(d):
    def side(name):
        vals=[(float(v['price']),int(v['qty'])) for v in d[name].values() if float(v['qty'])>0]
        if not vals or any(x<=0 or not math.isfinite(x) for x,y in vals):raise ValueError()
        return (max if name=='buyBook' else min)(vals)
    b,bq=side('buyBook');a,aq=side('sellBook')
    if a<b:raise ValueError()
    v=float(d['tsInMillis'])
    if not math.isfinite(v) or v<1e9:raise ValueError()
    return int(v*1000 if v<1e11 else v),b,bq,a,aq
def database(path):
    db=sqlite3.connect(path,check_same_thread=False,timeout=10)
    db.execute('pragma journal_mode=WAL')
    db.execute('create table if not exists ticks(sym text, at integer, received integer, bid real, bq integer, ask real, aq integer, unique(sym,at,bid,bq,ask,aq))')
    db.execute('create table if not exists gaps(at integer,kind text)')
    db.execute('create index if not exists timing on ticks(sym,received)')
    return db
class Recorder:
    def __init__(self,db):
        self.db=db;self.lock=threading.Lock();self.last={};self.gap=False
    def event(self,s,d,now):
        with self.lock,self.db:
            try:at,b,bq,a,aq=depth(d)
            except Exception:
                self.db.execute('insert into gaps values (?,?)',(now,'invalid depth'));return False
            if at<self.last.get(s,0) or not 0<=now-at<=3000:
                self.db.execute('insert into gaps values (?,?)',(now,'stale or reordered'));return False
            self.last[s]=at
            if self.gap:
                self.db.execute('insert into gaps values (?,?)',(now,'first fresh sample'));self.gap=False
            return self.db.execute('insert or ignore into ticks values (?,?,?,?,?,?,?)',(s,at,now,b,bq,a,aq)).rowcount==1
    def disconnect(self):
        with self.lock,self.db:
            self.gap=True;self.db.execute('insert into gaps values (?,?)',(ms(),'feed gap'))
def capture(syms):
    if not syms:raise ValueError()
    from growwapi import GrowwAPI,GrowwFeed
    with urlopen('https://growwapi-assets.groww.in/instruments/instrument.csv',timeout=40) as raw:
        mapping={x['exchange_token']:x['trading_symbol'] for x in csv.DictReader(io.TextIOWrapper(raw,encoding='utf-8-sig'))
                 if x['exchange']=='NSE' and x['segment']=='CASH' and x['series']=='EQ' and x['trading_symbol'] in syms}
    if set(mapping.values())!=set(syms):raise ValueError()
    rec=Recorder(database('depth.sqlite3'))
    if not sys.stdin.isatty():raise ValueError()
    auth=getpass.getpass('Approved daily access token (hidden) ')
    if not auth:raise ValueError()
    logging.disable(logging.CRITICAL)
    print('Local recording requested for',len(mapping),'cash symbols. Verify sample counts before analysis.')
    with open(os.devnull,'w') as sink,contextlib.redirect_stdout(sink),contextlib.redirect_stderr(sink):
        feed=GrowwFeed(GrowwAPI(auth));auth=None
        def callback(*_):
            now=ms()
            try:
                payload=feed.get_market_depth()['NSE']['CASH']
                for k,v in payload.items():
                    if v and str(k) in mapping:rec.event(mapping[str(k)],v,now)
            except Exception:rec.disconnect()
        items=[{'exchange':'NSE','segment':'CASH','exchange_token':k} for k in mapping]
        feed.subscribe_market_depth(items,on_data_received=callback)
        try:feed.consume()
        finally:rec.disconnect()
def backup(path,password):
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM
    from hashlib import pbkdf2_hmac
    with open(path,'rb') as f:
        if f.read(4)!=b'MI2\x02':raise ValueError()
        salt,prefix=f.read(16),f.read(8)
        cipher=AESGCM(pbkdf2_hmac('sha256',password.encode(),salt,310000,32))
        rows=[];index=0
        while True:
            n,=struct.unpack('>I',f.read(4))
            if not 16<=n<=1500000:raise ValueError()
            raw=cipher.decrypt(prefix+struct.pack('>I',index),f.read(n),None)
            if not raw:
                if index==0 or f.read(1):raise ValueError()
                return rows
            if index:
                item=json.loads(raw)
                if item['kind'] in ('SIGNAL','HISTORY','OBS'):rows.append(item)
            index+=1
def align(db,events):
    for event in events:
        if event.get('kind')!='SIGNAL' or event.get('state')!='Observed':continue
        side=event['type'];s=event['symbol'];start=event['at']
        for delay in (0,1,2,5,10,15,30,60,120,180,300,600,900,1800):
            when=start+delay*1000
            row=db.execute('select at,received,bid,bq,ask,aq from ticks where sym=? and received>=? and received<? and at>=? order by received,at limit 1',(s,when,when+1000,when)).fetchone()
            if row and day(row[0])!=day(start):row=None
            yield [s,side,start,delay,*(row or [None]*6)]
def study(path):
    if not sys.stdin.isatty():raise ValueError()
    rows=backup(path,getpass.getpass('Backup passphrase (hidden) '))
    with open('history-private.jsonl','x') as out:
        for x in rows:
            if x['kind']=='HISTORY':out.write(json.dumps(x)+'\n')
    if Path('depth.sqlite3').exists():
        with open('event-depth.csv','x',newline='') as f:
            w=csv.writer(f);w.writerow(['symbol','event','phone_ms','delay_s','feed_ms','host_ms','bid','bid_qty','ask','ask_qty'])
            w.writerows(align(database('depth.sqlite3'),rows))
    print('Authenticated backup read. Missing intervals remain blank.')
if __name__=='__main__':
    os.umask(0o077)
    try:
        if sys.argv[1:2]==['capture']:capture([s.upper() for s in sys.argv[2:]])
        elif sys.argv[1:2]==['study'] and len(sys.argv)==3:study(sys.argv[2])
        else:print(__doc__)
    except KeyboardInterrupt:print('Stopped')
    except Exception:sys.exit('Request failed. Check data grants, inputs, session, storage and clock. No broker response printed.')
