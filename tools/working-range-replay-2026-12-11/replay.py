import json, zipfile, collections, datetime, math, statistics as st
from pathlib import Path
import argparse
IST=datetime.timezone(datetime.timedelta(hours=5,minutes=30)); TARGET=1.1161043030113955

def local(t): return datetime.datetime.fromtimestamp(t/1000, IST)
def ts(t): return local(t).strftime('%H:%M:%S')
def close(t): return local(t).replace(hour=15,minute=30,second=0,microsecond=0).timestamp()*1000

def read(z,name): return json.loads(z.read(name))
def lines(z,name): return [json.loads(l) for l in z.read(name).splitlines() if l.strip()]
def valid(x): return isinstance(x,(int,float)) and math.isfinite(x)

def load(paths):
    f={}; sweeps={}; fixed={}; notices={}; wr={}; counts=[]
    for path in paths:
        with zipfile.ZipFile(path) as z:
            assert z.testzip() is None
            a=lines(z,'fixed_factor_snapshots.jsonl'); b=lines(z,'fixed_market_path.jsonl'); c=read(z,'fixed_recommendations.json'); w=read(z,'working_range_recommendations_v9021.json')
            for x in a: f[(local(x['scan_started_at_ms']).date().isoformat(),x['snapshot_key'])]=x
            for x in b: sweeps[(x['date_ist'],x['scan_started_at_ms'],x['sweep_completed_at_ms'])]=x
            for x in c: fixed[(x['recommendationDate'],x['id'])]=x
            for x in w['rows']:
                r=x.get('recommendation') or {}; at=r.get('confirmedAtMs',0)
                if at: wr[(x['date_ist'],x['symbol'],at)]=x
            for x in lines(z,'system_audit.jsonl'):
                if x['event']=='FIXED_NOTIFICATION_POSTED':
                    d=x['details']; notices[(local(d['recommendation_generated_at_ms']).date().isoformat(),d['symbol'],d['recommendation_generated_at_ms'])]=d['notification_posted_at_ms']
            counts.append((Path(path).name,len(a),len(b),len(c),len(w['rows'])))
    path=collections.defaultdict(list)
    for x in sorted(sweeps.values(),key=lambda x:x['sweep_completed_at_ms']):
        if x['valid_price_count']<.85*x['universe_count']: continue
        t=x['sweep_completed_at_ms']
        for s,v in (part.split('~') for part in x['full_market_ltp_packed'].split('|') if '~' in part):
            v=float(v)
            if v>0: path[s].append((t,v,x['scan_started_at_ms']))
    return list(f.values()),path,list(fixed.values()),notices,list(wr.values()),counts,len(sweeps)

def outcome(path,s,t,p,stop=1,h=60,cost=.30,entry_bps=0):
    end=t+h*60000; p=p*(1+entry_bps/10000)
    seq=[(a,(v/p-1)*100) for a,v,sweep_start in path.get(s,[]) if t<sweep_start<=a<=min(end,close(t)) and local(a).date()==local(t).date()]
    if not seq: return dict(mature=False,state='UNOBSERVED',mfe=None,mae=None,net=None)
    mature=close(t)>=end and any(end-180000<=a<=end for a,v in seq)
    targets={k:next((a for a,v in seq if v>=k),None) for k in [.5,.55,TARGET]}
    stp=next((a for a,v in seq if v<=-stop),None); tg=targets[TARGET]
    hit='TARGET' if tg is not None and (stp is None or tg<stp) else 'STOP' if stp is not None and (tg is None or stp<tg) else 'UNRESOLVED'
    net=TARGET-cost if hit=='TARGET' else -stop-cost if hit=='STOP' else seq[-1][1]-cost if mature else None
    sampled_stop_net=(next(v for a,v in seq if a==stp)-cost) if hit=='STOP' else net
    return dict(mature=mature,state=hit,mfe=max(0,max(v for a,v in seq)),mae=min(0,min(v for a,v in seq)),net=net,sampled_stop_net=sampled_stop_net,plus50=targets[.5] is not None,plus55=targets[.55] is not None,target=tg is not None,target_min=(tg-t)/60000 if tg is not None else None,stop_min=(stp-t)/60000 if stp is not None else None,last_return=seq[-1][1],samples=len(seq))

def summarize(events,path,stop=1,h=60,cost=.30,entry_bps=0):
    rs=[outcome(path,s,t,p,stop,h,cost,entry_bps) for s,t,p in events]; m=[r for r in rs if r['mature']]; c=collections.Counter(r['state'] for r in m)
    return dict(n=len(events),mature=len(m),target_first=c['TARGET'],stop_first=c['STOP'],unresolved=c['UNRESOLVED'],censored=len(rs)-len(m),plus50=sum(r['plus50'] for r in m),plus55=sum(r['plus55'] for r in m),ever_target=sum(r['target'] for r in m),median_mfe=round(st.median(r['mfe'] for r in m),3) if m else None,median_mae=round(st.median(r['mae'] for r in m),3) if m else None,mean_net=round(st.mean(r['net'] for r in m),3) if m else None,mean_net_sampled_stop=round(st.mean(r['sampled_stop_net'] for r in m),3) if m else None)

def reasons(f,t,*,rsi=75,green=.80,rvol=1,accelmax=30,atrmax=1.6,mins=38,near=0,macd_floor=0,extmax=None,stabilize=False):
    v=f['features']; a=v.get('atr14'); p=v.get('ltp'); e9=v.get('ema9');e20=v.get('ema20');e50=v.get('ema50'); rr=[]
    def ge(k,x): return valid(v.get(k)) and v[k]>=x
    def gt(k,x): return valid(v.get(k)) and v[k]>x
    if not (valid(p) and 200<p<5000): rr+=['PRICE']
    if not ge('rsi14',rsi): rr+=['RSI']
    if not ge('rvol',rvol):rr+=['RVOL']
    if not ge('green_volume_share',green):rr+=['GREEN']
    if not (valid(v.get('volume_acceleration')) and -.5<=v['volume_acceleration']<=accelmax):rr+=['ACCEL']
    if not(all(valid(x) for x in (e9,e20,e50)) and e9>e20 and (e20>e50 or (near>0 and valid(a) and e50-e20<=near*a))):rr+=['EMA']
    if not(gt('ema9_slope',0) and gt('ema20_slope',0)):rr+=['EMA_SLOPE']
    if not gt('macd_histogram_slope',macd_floor):rr+=['MACD']
    if not (valid(a) and a>0 and valid(p) and p*TARGET/(100*a)<=atrmax):rr+=['TARGET_ATR']
    if (close(t)-t)/60000<mins:rr+=['TIME']
    if extmax is not None and not (valid(a) and a>0 and valid(v.get('vwap')) and valid(p) and (p-v['vwap'])/a<=extmax):rr+=['EXTENSION']
    if stabilize and not (valid(a) and a>0 and valid(v.get('last_high')) and valid(v.get('last_low')) and (v['last_high']-v['last_low'])/a<=2 and ge('rsi_slope',0) and valid(v.get('rvol')) and v['rvol']<=5):rr+=['STABILIZATION']
    return rr

def receipt(f):
    return f.get('quote_client_network_timing',{}).get('http_response_received_at_ms') or f['evaluation_completed_at_ms']

def replay(factors, *, confirmations=2,driftmax=1.6,requires_new_bar=False,strict_next_scan=False,**kwargs):
    pending={}; confirmed=set(); result=[]; passes=0; rejected=collections.Counter(); all_scans=sorted(set(f['scan_started_at_ms'] for f in factors)); rank={t:i for i,t in enumerate(all_scans)}
    for f in sorted(factors,key=lambda f:(f['scan_started_at_ms'],receipt(f),f['symbol'])):
        t=receipt(f); s=f['symbol']; key=(local(t).date().isoformat(),s); p=f['features']['ltp']; rr=reasons(f,t,**kwargs)
        passes+=not rr; rejected.update(rr)
        if key in confirmed:continue
        if rr: pending.pop(key,None); continue
        bar=(f.get('recent_candles') or [{}])[-1].get('ts')
        if key not in pending:
            if confirmations==1:
                confirmed.add(key); result.append((s,t,p));continue
            pending[key]=(t,p,f['scan_started_at_ms'],bar); continue
        t0,p0,scan0,bar0=pending[key]; scan=f['scan_started_at_ms']; gap=t-t0
        if scan<=scan0 or gap<=0:continue
        if gap>300000 or (p/p0-1)*100>driftmax or (strict_next_scan and rank[scan]!=rank[scan0]+1):
            pending.pop(key);continue
        if requires_new_bar and (bar0 is None or bar is None or bar<=bar0):continue
        confirmed.add(key);pending.pop(key);result.append((s,t,p))
    return result,passes,rejected

def main():
    a=argparse.ArgumentParser();a.add_argument('archives',nargs='+');a.add_argument('--out',default='working-range-replay.json');a.add_argument('--cost',type=float,default=.30);args=a.parse_args()
    factors,path,fixed,notices,wr,counts,ns=load(args.archives)
    exact=[(x['symbol'],x['confirmation_evidence']['confirmedAtMs'],x['confirmation_evidence']['entryPrice']) for x in wr]
    early=[(x['symbol'],x['first_qualification_evidence']['firstQualifiedAtMs'],x['first_qualification_evidence']['firstQualifiedPrice']) for x in wr]
    fixed_events=[(x['symbol'],notices[(x['recommendationDate'],x['symbol'],x['generatedAtMs'])],x['entryPrice']) for x in fixed if (x['recommendationDate'],x['symbol'],x['generatedAtMs']) in notices]
    models={'baseline':{},'RSI70':{'rsi':70},'RSI65':{'rsi':65},'green75':{'green':.75},'green70':{'green':.70},'targetATR1.8':{'atrmax':1.8},'targetATR2.0':{'atrmax':2},'EMA_near_0.15ATR':{'near':.15},'volume_accel_max8':{'accelmax':8},'volume_accel_max10':{'accelmax':10},'volume_accel_max12':{'accelmax':12},'VWAP_max4':{'extmax':4},'VWAP_max4.5':{'extmax':4.5},'60min_to_close':{'mins':60},'first_qualification':{'confirmations':1},'strict_adjacent_scan':{'strict_next_scan':True},'new_completed_bar':{'requires_new_bar':True},'drift_0.75':{'driftmax':.75},'stabilization':{'rsi':65,'stabilize':True}}
    results={}
    for name,k in models.items():
        ev,passes,rej=replay(factors,**k);results[name]={'passes':passes,'events':ev,'summary':{str(h):summarize(ev,path,h=h,cost=args.cost) for h in (15,30,60)},'rejections':dict(rej)}
    e=[]; same_bar=0
    for row in wr:
        s=row['symbol'];a=row['first_qualification_evidence'];b=row['confirmation_evidence'];t=a['firstQualifiedAtMs'];t2=b['confirmedAtMs'];f=min((f for f in factors if f['symbol']==s),key=lambda f:abs(receipt(f)-t));g=min((f for f in factors if f['symbol']==s),key=lambda f:abs(receipt(f)-t2));same=f['recent_candles'][-1]['ts']==g['recent_candles'][-1]['ts'];same_bar+=same
        e.append({'symbol':s,'first':ts(t),'confirmed':ts(t2),'entry':b['entryPrice'],'minutes':round((t2-t)/60000,2),'same_bar':same,'first_scan':f['scan_started_at_ms'],'confirmation_scan':g['scan_started_at_ms'],'retained_confirmation_scan':b['scanStartedAtMs'],'accel':b['volumeAcceleration'],'rvol':b['rvol'],'rsi':b['rsi'],'vwap_atr':b['vwapExtensionAtr'],'target_atr':b['targetRequirementAtr'],'app_state':row['recommendation']['state'],'first60':outcome(path,s,t,a['firstQualifiedPrice'],h=60,cost=args.cost),'confirm60':outcome(path,s,t2,b['entryPrice'],h=60,cost=args.cost),'full_session':outcome(path,s,t2,b['entryPrice'],h=600,cost=args.cost),'confirm15':outcome(path,s,t2,b['entryPrice'],h=15,cost=args.cost),'confirm30':outcome(path,s,t2,b['entryPrice'],h=30,cost=args.cost)})
    transfer=[]
    lookup={(f['scan_started_at_ms'],f['symbol']):f for f in factors}
    for x in fixed:
        t=notices.get((x['recommendationDate'],x['symbol'],x['generatedAtMs']))
        f=lookup.get((x['generatedAtMs'],x['symbol']))
        if t is None or f is None: continue
        o=outcome(path,x['symbol'],t,x['entryPrice'],h=60,cost=args.cost)
        transfer.append({'symbol':x['symbol'],'recommendation_id':x['id'],'publication_ist':ts(t),'same_stop_60':o,'working_range_gate_reasons':reasons(f,receipt(f)),'symbol_confirmed_by_wr':any(y['symbol']==x['symbol'] and y['date_ist']==x['recommendationDate'] for y in wr)})
    report={'fixed_transfer_study':transfer,'archives':counts,'unique_factor_snapshots':len(factors),'unique_sweeps':ns,'fixed_events':len(fixed_events),'wr_events':len(exact),'same_bar_confirmations':same_bar,'recorded_wr':e,'recorded_wr_summary':{str(h):summarize(exact,path,h=h,cost=args.cost) for h in (15,30,60)},'first_of_recorded_wr_summary':{str(h):summarize(early,path,h=h,cost=args.cost) for h in (15,30,60)},'fixed_same_stop_summary':{str(h):summarize(fixed_events,path,h=h,cost=args.cost) for h in (15,30,60)},'fixed_original_stop_summary':{str(h):summarize(fixed_events,path,stop=2,h=h,cost=args.cost) for h in (15,30,60)},'cost_sensitivity':{str(c):summarize(exact,path,h=60,cost=c) for c in (.15,.30,.45)},'wr_entry_slippage_10bps':summarize(exact,path,h=60,cost=args.cost,entry_bps=10),'variants':results}
    Path(args.out).write_text(json.dumps(report,indent=2,allow_nan=False));print('Counts',counts,'unique',len(factors),ns,'WR',len(exact),'same bar',same_bar);print('recorded',report['recorded_wr_summary']);print('first',report['first_of_recorded_wr_summary']);print('Fixed same stop',report['fixed_same_stop_summary']);print('model',[(k,v['passes'],len(v['events']),v['summary']['60']) for k,v in results.items()]);print('events',[(x['symbol'],x['first'],x['confirmed'],x['confirm60']['state'],x['confirm60']['target_min'],x['confirm60']['stop_min'],x['confirm60']['mfe'],x['confirm60']['mae']) for x in e]);print('base symbols',[(s,ts(t),p) for s,t,p in results['baseline']['events']]);print('sensitivity',report['cost_sensitivity'],report['wr_entry_slippage_10bps'])
if __name__=='__main__': main()
