#!/usr/bin/env python3
"""Run only against the isolated relay-filesync-vault lab. All users/files are synthetic."""
import concurrent.futures, hashlib, http.cookiejar, json, os, pathlib, re, secrets, subprocess, time, urllib.error, urllib.parse, urllib.request, uuid
import vaultctl as v
ROOT=pathlib.Path(__file__).resolve().parent
API="http://127.0.0.1:"+os.environ.get("API_PORT","28080")
WEB="http://127.0.0.1:"+os.environ.get("WEB_PORT","23000")
PREFIX=["docker","compose","-f","compose.yaml"]
def cmd(args,allow_error=False):
    r=subprocess.run([*PREFIX,*args],cwd=ROOT,capture_output=True,text=True,timeout=150)
    if r.returncode and not allow_error: raise RuntimeError("Docker command failed: "+args[0])
    return r.stdout.strip(),r.returncode
def hit(method,path,token=None,data=None,device=None,expect=200,raw=False):
    headers={"X-Device-Id":device or "vault-smoke-"+suffix}
    if token:headers["Authorization"]="Bearer "+token
    if isinstance(data,bytes):headers["Content-Type"]="application/octet-stream";payload=data
    elif data is not None:headers["Content-Type"]="application/json";payload=json.dumps(data).encode()
    else:payload=None
    req=urllib.request.Request(API+path,data=payload,headers=headers,method=method)
    try:
        with urllib.request.urlopen(req,timeout=60) as r: status=r.status;body=r.read()
    except urllib.error.HTTPError as e:status=e.code;body=e.read()
    if status!=expect:
        code=""
        try:code=json.loads(body).get("code","")
        except Exception:pass
        raise AssertionError(f"{method} {path}: expected {expect}, got {status} {code}")
    return body if raw else json.loads(body) if body else None
def b64claim(token):
    import base64
    p=token.split(".")[1];return json.loads(base64.urlsafe_b64decode(p+"="*(-len(p)%4)))
def inspect():
    for name,keys in v.SPECS.items():
        cid=cmd(["ps","-q",name])[0]
        r=subprocess.run(["docker","inspect",cid],capture_output=True,text=True,check=True)
        c=json.loads(r.stdout)[0]
        envkeys={x.split("=",1)[0] for x in c["Config"]["Env"]}
        assert not envkeys.intersection(keys),name+" stored actual secrets in Docker Config.Env"
        m=[m for m in c["Mounts"] if m["Destination"]=="/run/relay-secrets"]
        assert len(m)==1 and not m[0]["RW"] and m[0]["Name"].endswith("_secret-"+name)
        assert not any("/agent/credentials" in x["Destination"] or "bootstrap" in x.get("Source","") for x in c["Mounts"])
        assert all("vault-control" not in k for k in c["NetworkSettings"]["Networks"])
        assert not any("secret-" in x.get("Name","") and x["Destination"]!="/run/relay-secrets" for x in c["Mounts"])
        vr=subprocess.run(["docker","volume","inspect",m[0]["Name"]],capture_output=True,text=True,check=True)
        assert json.loads(vr.stdout)[0]["Options"]["type"]=="tmpfs"
    print("PASS all 10 consuming containers: own tmpfs mount RO; no actual secret in Config.Env, no Agent credentials, no Vault network")
def check_acl():
    probe="relay-acl-smoke-"+uuid.uuid4().hex
    # The test uses infrastructure owner to check each role against Redis; no credentials printed.
    script='''export REDISCLI_AUTH="$FILES_REDIS_PASSWORD"
redis-cli --user filesync SET "identity:account:$1" "ACTIVE:99"
redis-cli --user filesync SET "auth:session:$1" "denied"
redis-cli --user filesync SET "file-upload:timeout:$1" "$1" EX 60
redis-cli --user filesync DEL "file-upload:timeout:$1"
export REDISCLI_AUTH="$AUTH_REDIS_PASSWORD"
redis-cli --user auth SET "identity:account:$1" "denied"
export REDISCLI_AUTH="$IDENTITY_REDIS_PASSWORD"
redis-cli --user identity SET "auth:session:$1" "denied"'''
    out,_=cmd(["exec","-T","security-redis","/bin/sh","/relay/with-secrets.sh","/bin/sh","-c",script,"relay",probe])
    assert out.count("NOPERM")==4 and "OK" in out and "1" in out.splitlines(), "Redis ACL test failed"
    print("PASS Redis ACL: File Sync cannot modify security keys, Auth and Identity cannot overwrite each other's key space")
def check_health():
    assert urllib.request.urlopen(API+"/gateway-health",timeout=10).read().strip()==b"ok"
    assert urllib.request.urlopen(WEB+"/",timeout=15).status==200
    print("PASS Gateway and web HTTP")
suffix=uuid.uuid4().hex[:10]
def e2e():
    p=secrets.token_urlsafe(20);u="vault"+suffix
    a=hit("POST","/auth/register",data={"username":u,"email":u+"@example.test","password":p},expect=201)
    other=hit("POST","/auth/login",data={"username":u,"password":p},device="second-"+suffix)
    t=a["accessToken"];uid=b64claim(t)["sub"]
    assert hit("GET","/users/me",t)["id"]==uid
    data=b"v"*(9*1024*1024+7)
    init=hit("POST","/files/uploads",t,{"fileName":"vault-sidecar-test.bin","path":"lab","size":len(data)})
    up="/files/uploads/"+init["fileUploadId"]
    parts=[data[:8*1024*1024],data[8*1024*1024:]]
    with concurrent.futures.ThreadPoolExecutor(2) as pool:
        for f in [pool.submit(hit,"PUT",up+"/parts/"+str(i+1),t,x) for i,x in enumerate(parts)]:f.result()
    assert hit("POST",up+"/complete",t,{"partNumbers":[1,2]})["status"]=="COMPLETED"
    assert hashlib.sha256(hit("GET","/files/"+init["fileUploadId"]+"/download",t,raw=True)).digest()==hashlib.sha256(data).digest()
    new=hit("POST","/auth/refresh",data={"refreshToken":a["refreshToken"]})
    hit("GET","/files",t,expect=401)
    hit("POST","/auth/logout-device",new["accessToken"],{"deviceId":"second-"+suffix},expect=204)
    hit("GET","/files",other["accessToken"],expect=401,device="second-"+suffix)
    hit("GET","/files",new["accessToken"])
    print("PASS actual Auth/Identity/FileSync via Vault Agent: login, upload/download checksum, refresh, logout one device")
def admin_login(password):
    jar=http.cookiejar.CookieJar(); opener=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
    html=opener.open(API+"/admin/login",timeout=15).read().decode()
    csrf=re.search(r"name='_csrf' value='([^']+)'",html).group(1)
    form=urllib.parse.urlencode({"username":"relayvaultadmin","password":password,"_csrf":csrf}).encode()
    with opener.open(urllib.request.Request(API+"/admin/login",data=form,method="POST"),timeout=15) as r:
        return "/admin/login" not in r.geturl() and "admin.js" in r.read().decode()
def rotate():
    token=v.operator_token()
    try:
        item=v.request("GET","relay/data/filesync",token)["data"]
        data=item["data"]; old=data["ADMIN_PASSWORD"];new=secrets.token_urlsafe(36)
        assert admin_login(old)
        before=cmd(["exec","-T","filesync-agent","sha256sum","/run/relay-secrets/app.b64"])[0]
        data["ADMIN_PASSWORD"]=new
        v.request("POST","relay/data/filesync",token,{"options":{"cas":item["metadata"]["version"]},"data":data})
        for _ in range(40):
            time.sleep(2)
            if cmd(["exec","-T","filesync-agent","sha256sum","/run/relay-secrets/app.b64"])[0]!=before:break
        else:raise RuntimeError("Agent did not render rotated secret")
        assert admin_login(old),"Unexpected application reload before restart"
        cmd(["restart","filesync"])
        for _ in range(45):
            try:
                if urllib.request.urlopen(API+"/admin/login",timeout=3).status==200:break
            except Exception:pass
            time.sleep(2)
        else:raise RuntimeError("FileSync readiness after restart timed out")
        assert admin_login(new) and not admin_login(old)
        print("PASS actual Vault KV update -> sidecar rendered -> controlled FileSync restart -> new password accepted, old rejected")
    finally:v.request("POST","auth/token/revoke-self",token,{})
if __name__=="__main__":
    inspect();check_acl();check_health();e2e()
    if "--rotate" in __import__("sys").argv:rotate()
    print("ALL VAULT SIDECAR SMOKES PASSED")
