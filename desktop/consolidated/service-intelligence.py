"""Per-user macOS login service. Configure only after the foreground test passes."""
import argparse, os, plistlib, subprocess, sys
from pathlib import Path
LABEL='com.phayra.intelligence.research'
HOME=Path.home()/'Library/Application Support/PhayraConsolidated'
PLIST=Path.home()/'Library/LaunchAgents'/(LABEL+'.plist')
DOMAIN='gui/'+str(os.getuid())
def launch(*args,check=True): return subprocess.run(['/bin/launchctl',*args],check=check)
def main():
    p=argparse.ArgumentParser(); p.add_argument('action',choices=['install','status','uninstall']); p.add_argument('--news',action='store_true'); p.add_argument('--auth-daily',action='store_true'); p.add_argument('--benchmark',action='store_true'); p.add_argument('--ollama-auto',action='store_true'); p.add_argument('--autonomous-engineering',action='store_true'); p.add_argument('--fine-tune',action='store_true'); p.add_argument('--base-branch',default='v1010-phayra-autonomous-20261216'); p.add_argument('--knowledge-repo',default=''); p.add_argument('--ollama-model',default=''); a=p.parse_args()
    if sys.platform!='darwin': p.error('macOS only')
    os.umask(0o077)
    if a.action=='status': raise SystemExit(launch('print',DOMAIN+'/'+LABEL,check=False).returncode)
    if a.action=='uninstall':
        launch('bootout',DOMAIN+'/'+LABEL,check=False); PLIST.unlink(missing_ok=True); return
    if PLIST.exists(): p.error('Uninstall existing service first')
    root=Path(__file__).resolve().parent
    subprocess.run([sys.executable,'-m','unittest','-v','test_consolidated.py','test_intelligence.py','test_workstation.py','test_evidence.py','test_benchmark.py','test_engineering.py','test_fine_tune.py','test_learning_corpus.py','test_android_archive_ingest.py','test_research_archive.py'],cwd=root,check=True)
    HOME.mkdir(parents=True,exist_ok=True); PLIST.parent.mkdir(parents=True,exist_ok=True)
    args=[sys.executable,str(root/'intelligence.py'),'--watch-github','--news','--benchmark','--ollama-auto','--autonomous-engineering','--fine-tune']
    if a.news: args.append('--news')
    if a.auth_daily: args.append('--auth-daily')
    if a.autonomous_engineering: args.append('--autonomous-engineering')
    if a.fine_tune: args.append('--fine-tune')
    if a.base_branch: args+=['--base-branch',a.base_branch]
    if a.knowledge_repo: args+=['--knowledge-repo',a.knowledge_repo]
    if a.ollama_model: args+=['--ollama-model',a.ollama_model]
    config={'Label':LABEL,'ProgramArguments':args,'WorkingDirectory':str(root),'RunAtLoad':True,'KeepAlive':True,'ThrottleInterval':60,'StandardOutPath':str(HOME/'intelligence.stdout.log'),'StandardErrorPath':str(HOME/'intelligence.stderr.log'),'EnvironmentVariables':{'PATH':'/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin','PYTHONUNBUFFERED':'1'}}
    with PLIST.open('xb') as f: plistlib.dump(config,f)
    try: launch('bootstrap',DOMAIN,str(PLIST))
    except subprocess.CalledProcessError: PLIST.unlink(missing_ok=True); raise
    print('Service installed; website at http://127.0.0.1:8765')
if __name__=='__main__': main()
