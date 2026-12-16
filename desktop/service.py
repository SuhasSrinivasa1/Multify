"""Install/uninstall a per-user macOS launchd job; no root or broker credentials."""
import argparse
import os
import plistlib
import subprocess
import sys
from pathlib import Path

LABEL="com.phayra.autonomous.research"
HOME=Path.home()/"Library/Application Support/PhayraAutonomous"
PLIST=Path.home()/"Library/LaunchAgents"/(LABEL+".plist")
DOMAIN="gui/"+str(os.getuid())

def launch(*args,check=True):
    return subprocess.run(["/bin/launchctl",*args],check=check)

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action",choices=["install","status","uninstall"])
    args=parser.parse_args()
    if sys.platform!="darwin":
        parser.error("launchd is only available on macOS")
    os.umask(0o077)
    if args.action=="status":
        raise SystemExit(launch("print",DOMAIN+"/"+LABEL,check=False).returncode)
    if args.action=="uninstall":
        launch("bootout",DOMAIN+"/"+LABEL,check=False)
        PLIST.unlink(missing_ok=True)
        print("Service removed. Evidence retained:",HOME)
        return
    if PLIST.exists():
        parser.error("Service already installed; uninstall it first.")
    desktop=Path(__file__).resolve().parent
    subprocess.run([sys.executable,"-m","unittest","-v","test_phayra.py"],cwd=desktop,check=True)
    HOME.mkdir(mode=0o700,parents=True,exist_ok=True)
    PLIST.parent.mkdir(mode=0o700,parents=True,exist_ok=True)
    config={"Label":LABEL,"ProgramArguments":[sys.executable,str(desktop/"phayra.py"),"--watch-github"],
            "WorkingDirectory":str(desktop),"RunAtLoad":True,"KeepAlive":True,"ThrottleInterval":30,
            "StandardOutPath":str(HOME/"service.stdout.log"),"StandardErrorPath":str(HOME/"service.stderr.log"),
            "EnvironmentVariables":{"PYTHONUNBUFFERED":"1"}}
    with PLIST.open("xb") as stream:
        plistlib.dump(config,stream)
    try:
        launch("bootstrap",DOMAIN,str(PLIST))
    except subprocess.CalledProcessError:
        PLIST.unlink(missing_ok=True)
        raise
    print("Service installed. Open http://127.0.0.1:8765")
if __name__=="__main__":
    main()
