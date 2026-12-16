"""Local-only Groww credentials. Explicit one-shot authentication; no trading."""
import argparse, getpass, hashlib, json, os, time, urllib.request, urllib.error
from pathlib import Path
HOME=Path.home()/'Library/Application Support/PhayraConsolidated'
URL='https://api.groww.in/v1/token/api/access'

def load(home):
    p=home/'credentials.local.json'
    if p.is_symlink(): raise ValueError('credential file cannot be symlink')
    if not p.exists(): return {}
    if p.stat().st_mode & 0o077: raise PermissionError('credential file must be chmod 600')
    x=json.loads(p.read_text()); return x if isinstance(x,dict) else {}
def configured(x): return isinstance(x,dict) and all(isinstance(x.get(k),str) and x[k].strip() for k in ('api_key','api_secret'))
def public_status(home):
    try: x=load(home); return [[a.title(),'Configured; authentication not verified' if configured(x.get(a)) else 'Not configured','Authentication test only'] for a in ('alpha','beta')]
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
def check(x):
    if not configured(x): return 'NOT_CONFIGURED'
    timestamp=str(int(time.time())); checksum=hashlib.sha256((x['api_secret']+timestamp).encode()).hexdigest()
    req=urllib.request.Request(URL,data=json.dumps({'key_type':'approval','checksum':checksum,'timestamp':timestamp}).encode(),headers={'Authorization':'Bearer '+x['api_key'],'Content-Type':'application/json','Accept':'application/json'},method='POST')
    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self,*args,**kwargs): return None
    try:
        opener=urllib.request.build_opener(urllib.request.ProxyHandler({}),NoRedirect())
        with opener.open(req,timeout=20) as res: value=json.loads(res.read(1024*1024))
        return 'AUTHENTICATED (token discarded; no order sent)' if isinstance(value,dict) and isinstance(value.get('token'),str) and value['token'] and value.get('isActive') is True else 'NOT_VERIFIED (check daily Groww approval)'
    except urllib.error.HTTPError as exc: return 'HTTP '+str(exc.code)+' (check Groww approval / limits; no automatic retry)'
    except Exception as exc: return 'AUTH_CHECK_FAILED: '+type(exc).__name__
def main():
    p=argparse.ArgumentParser(description=__doc__); p.add_argument('action',choices=['setup','check','status']); p.add_argument('--account',choices=['alpha','beta'],default='alpha'); p.add_argument('--home',type=Path,default=HOME); a=p.parse_args(); os.umask(0o077)
    if a.action=='status':
        for row in public_status(a.home): print(' | '.join(row))
    elif a.action=='setup':
        x=load(a.home); key=getpass.getpass('Groww API key (hidden): ').strip(); secret=getpass.getpass('Groww API secret (hidden): ').strip()
        if not key or not secret: p.error('Both values required')
        x[a.account]={'api_key':key,'api_secret':secret}; save(a.home,x); print('Saved private local file:',a.home/'credentials.local.json')
    else: print(check(load(a.home).get(a.account)))
if __name__=='__main__': main()
