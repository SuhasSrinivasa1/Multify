"""Local-only Groww credentials. Explicit one-shot authentication; no trading."""
import argparse, getpass, hashlib, json, os, time, urllib.request, urllib.error, ssl, socket, errno
from datetime import datetime
from zoneinfo import ZoneInfo
from pathlib import Path
HOME=Path.home()/'Library/Application Support/PhayraConsolidated'
URL='https://api.groww.in/v1/token/api/access'

def load(home):
    p=home/'credentials.local.json'
    if p.is_symlink(): raise ValueError('credential file cannot be symlink')
    if not p.exists(): return {}
    if p.stat().st_mode & 0o077: raise PermissionError('credential file must be chmod 600')
    x=json.loads(p.read_text()); return {'alpha':x['alpha']} if isinstance(x,dict) and 'alpha' in x else {}
def configured(x): return isinstance(x,dict) and all(isinstance(x.get(k),str) and x[k].strip() for k in ('api_key','api_secret'))
def public_status(home):
    try: x=load(home); return [[a.title(),'Configured; authentication not verified' if configured(x.get(a)) else 'Not configured','Authentication test only'] for a in ('alpha',)]
    except (OSError,ValueError,TypeError): return [['Local file','Unreadable or unsafe permissions','No credentials displayed']]
def save(home,x):
    home.mkdir(parents=True,exist_ok=True); p=home/'credentials.local.json'
    if p.is_symlink(): raise ValueError('credential file cannot be symlink')
    import tempfile
    fd,tmp=tempfile.mkstemp(prefix='.credentials-',dir=home)
    try:
        with os.fdopen(fd,'w') as f: json.dump(x,f,indent=2); f.write('\n')
        os.replace(tmp,p)
    finally: Path(tmp).unlink(missing_ok=True)
def tls_context():
    # Trust verified CA roots only. Optional certifi helps python.org macOS installs.
    ctx=ssl.create_default_context()
    try:
        import certifi
        ctx.load_verify_locations(cafile=certifi.where())
    except ImportError: pass
    return ctx

def network_error(reason):
    if isinstance(reason, ssl.SSLCertVerificationError): return 'TLS_CERTIFICATE_VERIFICATION_FAILED: install trusted Python CA certificates (certifi); never disable TLS'
    if isinstance(reason, ssl.SSLError): return 'TLS_HANDSHAKE_FAILED: check network and system clock'
    if isinstance(reason, socket.gaierror): return 'DNS_LOOKUP_FAILED: api.groww.in could not be resolved'
    if isinstance(reason, TimeoutError): return 'NETWORK_TIMEOUT: no verified broker response'
    if isinstance(reason, OSError) and reason.errno in (errno.ECONNREFUSED,errno.ENETUNREACH,errno.EHOSTUNREACH,errno.ECONNRESET): return 'NETWORK_CONNECTION_FAILED: check internet, firewall or VPN'
    return 'NETWORK_ERROR: '+type(reason).__name__+' (no confirmed broker response)'

def check(x):
    if not configured(x): return 'NOT_CONFIGURED'
    timestamp=str(int(time.time())); checksum=hashlib.sha256((x['api_secret']+timestamp).encode()).hexdigest()
    req=urllib.request.Request(URL,data=json.dumps({'key_type':'approval','checksum':checksum,'timestamp':timestamp}).encode(),headers={'Authorization':'Bearer '+x['api_key'],'Content-Type':'application/json','Accept':'application/json'},method='POST')
    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self,*args,**kwargs): return None
    try:
        opener=urllib.request.build_opener(urllib.request.ProxyHandler({}),NoRedirect(),urllib.request.HTTPSHandler(context=tls_context()))
        with opener.open(req,timeout=20) as res: value=json.loads(res.read(1024*1024))
        return 'AUTHENTICATED (token discarded; no order sent)' if isinstance(value,dict) and isinstance(value.get('token'),str) and value['token'] and value.get('isActive') is True else 'NOT_VERIFIED (check daily Groww approval)'
    except urllib.error.HTTPError as exc: return 'HTTP '+str(exc.code)+' (check Groww approval / limits; no automatic retry)'
    except urllib.error.URLError as exc: return network_error(exc.reason)
    except (TimeoutError, OSError) as exc: return network_error(exc)
    except Exception as exc: return 'AUTH_CHECK_FAILED: '+type(exc).__name__
def record(home,result,day=None):
    import tempfile
    home.mkdir(parents=True,exist_ok=True)
    fd,tmp=tempfile.mkstemp(prefix='.auth-status-',dir=home)
    try:
        with os.fdopen(fd,'w') as f: json.dump({'at':datetime.now(ZoneInfo('Asia/Kolkata')).isoformat(),'result':result,'daily_attempt':day},f)
        os.replace(tmp,home/'groww-auth-status.json')
    finally: Path(tmp).unlink(missing_ok=True)

def last_status(home):
    try: return json.loads((home/'groww-auth-status.json').read_text())
    except (OSError,ValueError): return {}

def daily_check(home):
    # One scheduled request per IST weekday after 08:30, across restarts; no retry loop.
    import fcntl
    d=datetime.now(ZoneInfo('Asia/Kolkata')); day=str(d.date())
    if d.weekday()>=5 or (d.hour,d.minute)<(8,30): return {'state':'WAITING_FOR_WEEKDAY_0830_IST'}
    with (home/'groww-auth.lock').open('a+') as lock:
        fcntl.flock(lock,fcntl.LOCK_EX)
        previous=last_status(home)
        if previous.get('daily_attempt')==day: return {'state':previous.get('result','ATTEMPT_RESERVED')}
        x=load(home).get('alpha')
        if not configured(x): return {'state':'NOT_CONFIGURED'}
        record(home,'ATTEMPT_RESERVED',day)
        result=check(x); record(home,result,day)
        return {'state':result}

def manual_check(home):
    import fcntl
    with (home/'groww-auth.lock').open('a+') as lock:
        fcntl.flock(lock,fcntl.LOCK_EX)
        prior=last_status(home)
        result=check(load(home).get('alpha'))
        d=datetime.now(ZoneInfo('Asia/Kolkata'))
        day=str(d.date()) if d.weekday()<5 and (d.hour,d.minute)>=(8,30) and result!='NOT_CONFIGURED' else prior.get('daily_attempt')
        record(home,result,day)
        return result

def main():
    p=argparse.ArgumentParser(description=__doc__); p.add_argument('action',choices=['setup','check','status']); p.add_argument('--account',choices=['alpha'],default='alpha'); p.add_argument('--home',type=Path,default=HOME); a=p.parse_args(); os.umask(0o077)
    if a.action=='status':
        for row in public_status(a.home): print(' | '.join(row))
    elif a.action=='setup':
        x=load(a.home); key=getpass.getpass('Groww API key (hidden): ').strip(); secret=getpass.getpass('Groww API secret (hidden): ').strip()
        if not key or not secret: p.error('Both values required')
        x={'alpha':{'api_key':key,'api_secret':secret}}; save(a.home,x); record(a.home,'CONFIGURED_NOT_VERIFIED'); print('Saved private local file:',a.home/'credentials.local.json')
    else:
        a.home.mkdir(parents=True,exist_ok=True)
        print(manual_check(a.home))
if __name__=='__main__': main()
