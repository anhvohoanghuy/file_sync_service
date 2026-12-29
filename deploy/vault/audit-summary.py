#!/usr/bin/env python3
"""Summarize only safe metadata from the Vault audit log."""
import argparse,json,pathlib,subprocess
p=argparse.ArgumentParser()
p.add_argument("--lines",type=int,default=200)
p.add_argument("--errors-only",action="store_true")
p.add_argument("--follow",action="store_true")
a=p.parse_args()
if not 1<=a.lines<=10000:p.error("--lines must be between 1 and 10000")
root=pathlib.Path(__file__).resolve().parent
args=["docker","compose","-f","compose.yaml","exec","-T","vault","tail","-n",str(a.lines)]
if a.follow:args+=["-F"]
args+=["/vault/logs/audit.log"]

def summarize(line):
    try:
        v=json.loads(line)
        if v.get("type")!="response":return
        req=v.get("request") or {};auth=v.get("auth") or {}
        path=req.get("path","")
        if not path.startswith(("relay/","auth/approle/login","auth/token/renew-self","auth/userpass/login")):return
        error=bool(v.get("error") or (v.get("response") or {}).get("error"))
        if a.errors_only and not error:return
        policies=[p for p in auth.get("policies",[]) if isinstance(p,str) and p.startswith("relay-")]
        # Do not print payloads, tokens, accessors, metadata values or raw errors.
        print(json.dumps({"time":v.get("time"),"operation":req.get("operation"),"path":path,
                          "actor":auth.get("display_name"),"policies":policies,
                          "level":"WARNING" if error else "INFO","status":"error" if error else "ok"},ensure_ascii=False),flush=True)
    except (ValueError,TypeError):return

if a.follow:
    child=subprocess.Popen(args,cwd=root,stdout=subprocess.PIPE,text=True)
    try:
        for line in child.stdout:summarize(line)
    except KeyboardInterrupt:pass
    finally:child.terminate();child.wait()
else:
    r=subprocess.run(args,cwd=root,capture_output=True,text=True,check=True)
    for line in r.stdout.splitlines():summarize(line)
