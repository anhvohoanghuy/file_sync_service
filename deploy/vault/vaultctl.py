#!/usr/bin/env python3
"""Isolated Vault sidecar lab. No third-party Python packages, no credentials printed."""
import argparse, base64, getpass, json, os, pathlib, secrets, shutil, ssl, subprocess, sys, time, urllib.error, urllib.request
ROOT = pathlib.Path(__file__).resolve().parent
RUNTIME = ROOT / ".runtime"
SPECS = json.loads((ROOT / "service-secrets.json").read_text())
VAULT_PORT = int(os.environ.get("VAULT_PORT", "18200"))
URL = f"https://127.0.0.1:{VAULT_PORT}/v1"
RECOVERY = RUNTIME / "lab-recovery.dpapi"
CA = RUNTIME / "tls" / "vault.crt"

class VaultError(RuntimeError):
    def __init__(self, status, path):
        self.status, self.path = status, path
        super().__init__(f"Vault HTTP {status} at {path}")

def request(method, path, token=None, body=None):
    ctx=ssl.create_default_context(cafile=str(CA))
    data=None if body is None else json.dumps(body).encode()
    headers={"Content-Type":"application/json"}
    if token: headers["X-Vault-Token"]=token
    req=urllib.request.Request(URL+"/"+path.lstrip("/"),data=data,method=method,headers=headers)
    try:
        with urllib.request.urlopen(req,context=ctx,timeout=15) as r:
            raw=r.read()
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as e:
        raise VaultError(e.code,path) from None
    except urllib.error.URLError:
        raise RuntimeError("Cannot reach Vault over verified TLS. Check that the vault container is running and CA is correct.") from None

def secure_write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data if isinstance(data,bytes) else data.encode())
    if os.name!="nt": os.chmod(path,0o600)

def private_runtime():
    RUNTIME.mkdir(parents=True,exist_ok=True)
    if os.name=="nt":
        user=subprocess.check_output(["whoami"],text=True).strip()
        subprocess.run(["icacls",str(RUNTIME),"/inheritance:r","/grant:r",user+":(OI)(CI)F","*S-1-5-18:(OI)(CI)F"],check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
    else: os.chmod(RUNTIME,0o700)

def openssl(*args,input_data=None):
    exe=shutil.which("openssl")
    if not exe and os.name=="nt":
        candidate=pathlib.Path(r"C:\Program Files\Git\usr\bin\openssl.exe")
        if candidate.exists(): exe=str(candidate)
    if not exe: raise RuntimeError("OpenSSL is required (on Windows Git for Windows includes it).")
    p=subprocess.run([exe,*args],input=input_data,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
    if p.returncode: raise RuntimeError("OpenSSL failed: "+args[0])
    return p.stdout

def prepare():
    private_runtime()
    tls=RUNTIME/"tls";tls.mkdir(exist_ok=True)
    for name in SPECS: (RUNTIME/"bootstrap"/name).mkdir(parents=True,exist_ok=True)
    key=tls/"vault.key"
    if CA.exists() != key.exists(): raise RuntimeError("Partial TLS files; inspect manually before re-running")
    if not CA.exists():
        openssl("req","-x509","-newkey","rsa:3072","-sha256","-nodes","-days","30",
                "-subj","/CN=vault","-addext","subjectAltName=DNS:vault,DNS:localhost,IP:127.0.0.1",
                "-addext","basicConstraints=critical,CA:TRUE","-addext","keyUsage=critical,digitalSignature,keyEncipherment,keyCertSign",
                "-keyout",str(key),"-out",str(CA))
        if os.name!="nt":
            os.chmod(key,0o600);os.chmod(CA,0o644)
            if os.geteuid()==0: os.chown(key,100,1000)
    print("Prepared isolated local TLS and own-agent bootstrap directories.")
    print("Start only Vault first: docker compose -f compose.yaml up -d vault")

def dpapi(data, decrypt=False):
    if os.name!="nt": raise RuntimeError("Automated recovery is Windows lab-only. On Linux use production operator init/unseal manually.")
    import ctypes
    from ctypes import wintypes
    class DATA_BLOB(ctypes.Structure):
        _fields_=[("cbData",wintypes.DWORD),("pbData",ctypes.POINTER(ctypes.c_ubyte))]
    raw=base64.b64decode(data) if decrypt else data.encode("utf-8")
    buf=ctypes.create_string_buffer(raw)
    src=DATA_BLOB(len(raw),ctypes.cast(buf,ctypes.POINTER(ctypes.c_ubyte)))
    out=DATA_BLOB()
    crypt=ctypes.WinDLL("crypt32",use_last_error=True)
    kernel=ctypes.WinDLL("kernel32",use_last_error=True)
    kernel.LocalFree.argtypes=[ctypes.c_void_p];kernel.LocalFree.restype=ctypes.c_void_p
    fn=crypt.CryptUnprotectData if decrypt else crypt.CryptProtectData
    fn.argtypes=[ctypes.POINTER(DATA_BLOB),ctypes.c_void_p,ctypes.c_void_p,ctypes.c_void_p,ctypes.c_void_p,wintypes.DWORD,ctypes.POINTER(DATA_BLOB)]
    fn.restype=wintypes.BOOL
    try:
        if not fn(ctypes.byref(src),None,None,None,None,1,ctypes.byref(out)):
            raise RuntimeError("Windows DPAPI operation failed")
        result=ctypes.string_at(out.pbData,out.cbData)
        return result.decode("utf-8") if decrypt else base64.b64encode(result).decode()
    finally:
        if out.pbData:
            if decrypt: ctypes.memset(out.pbData,0,out.cbData)
            kernel.LocalFree(ctypes.cast(out.pbData,ctypes.c_void_p))
        ctypes.memset(buf,0,len(raw))


def save_recovery(obj):secure_write(RECOVERY,dpapi(json.dumps(obj)))
def recover():return json.loads(dpapi(RECOVERY.read_text(),True))
def password(n=36):return secrets.token_urlsafe(n)

def rsa_keys():
    pem=openssl("genpkey","-algorithm","RSA","-pkeyopt","rsa_keygen_bits:2048")
    private=openssl("pkcs8","-topk8","-nocrypt","-outform","DER",input_data=pem)
    public=openssl("pkey","-pubout","-outform","DER",input_data=pem)
    return base64.b64encode(private).decode(),base64.b64encode(public).decode()

def create_lab_values():
    adb,idb,fdb,ap,ip,fp,hp,rp=[password() for _ in range(8)]
    jwt_priv,jwt_pub=rsa_keys()
    svc=password(); minio_user="relayvault"; minio_secret=password(); admin_password=password()
    common={"JWT_PUBLIC_KEY_BASE64":jwt_pub,"INTERNAL_SERVICE_TOKEN":svc}
    return {
      "auth-db":{"MYSQL_ROOT_PASSWORD":password(),"MYSQL_PASSWORD":adb},
      "identity-db":{"MYSQL_ROOT_PASSWORD":password(),"MYSQL_PASSWORD":idb},
      "files-db":{"MYSQL_ROOT_PASSWORD":password(),"MYSQL_PASSWORD":fdb},
      "security-redis":{"AUTH_REDIS_PASSWORD":ap,"IDENTITY_REDIS_PASSWORD":ip,"FILES_REDIS_PASSWORD":fp,"HEALTH_REDIS_PASSWORD":hp},
      "rate-redis":{"REDIS_PASSWORD":rp},
      "minio":{"MINIO_ROOT_USER":minio_user,"MINIO_ROOT_PASSWORD":minio_secret},
      "auth-service":{**common,"DB_PASSWORD":adb,"JWT_PRIVATE_KEY_BASE64":jwt_priv,"AUTH_REDIS_PASSWORD":ap,"GOOGLE_OAUTH_CLIENT_ID":"","GOOGLE_OAUTH_CLIENT_SECRET":""},
      "identity-service":{**common,"DB_PASSWORD":idb,"IDENTITY_REDIS_PASSWORD":ip},
      "filesync":{**common,"DB_PASSWORD":fdb,"REDIS_PASSWORD":fp,"MINIO_ACCESS_KEY":minio_user,"MINIO_SECRET_KEY":minio_secret,"ADMIN_USERNAME":"relayvaultadmin","ADMIN_PASSWORD":admin_password},
      "gateway":{"GATEWAY_RATE_SECRET":base64.b64encode(secrets.token_bytes(48)).decode(),"GATEWAY_REDIS_PASSWORD":rp}
    }

def configure(root,operator, seed_lab=True):
    mounts=request("GET","sys/mounts",root); mounts=mounts.get("data",mounts)
    if "relay/" not in mounts:
        request("POST","sys/mounts/relay",root,{"type":"kv","options":{"version":"2"}})
    auth=request("GET","sys/auth",root);auth=auth.get("data",auth)
    if "approle/" not in auth: request("POST","sys/auth/approle",root,{"type":"approle"})
    if "userpass/" not in auth: request("POST","sys/auth/userpass",root,{"type":"userpass"})
    audit=request("GET","sys/audit",root);audit=audit.get("data",audit)
    if "file/" not in audit: request("PUT","sys/audit/file",root,{"type":"file","options":{"file_path":"/vault/logs/audit.log"}})
    op=['path "relay/data/*" { capabilities = ["create","read","update"] }','path "relay/metadata" { capabilities = ["list"] }','path "relay/metadata/*" { capabilities = ["list","read"] }']
    for name in SPECS:
        policy=f'path "relay/data/{name}" {{ capabilities = ["read"] }}'
        request("PUT","sys/policies/acl/relay-"+name,root,{"policy":policy})
        request("POST","auth/approle/role/"+name,root,{"token_policies":["relay-"+name],"token_ttl":"20m","token_max_ttl":"1h","secret_id_ttl":"24h","secret_id_num_uses":0,"bind_secret_id":True})
        op += [f'path "auth/approle/role/{name}/role-id" {{ capabilities = ["read"] }}',f'path "auth/approle/role/{name}/secret-id" {{ capabilities = ["update"] }}']
    request("PUT","sys/policies/acl/relay-operator",root,{"policy":"\n".join(op)})
    request("POST","auth/userpass/users/relayoperator",root,{"password":operator,"policies":["relay-operator"],"token_ttl":"15m","token_max_ttl":"1h"})
    if seed_lab:
        values=create_lab_values()
        for name,keys in SPECS.items():
            assert set(values[name])==set(keys)
            request("POST","relay/data/"+name,root,{"data":values[name]})
    print("Configured KV v2, sidecar AppRoles, narrowly scoped policies, and an audit device.")

def operator_token():
    pwd=recover()["operator_password"] if RECOVERY.exists() else getpass.getpass("Vault relayoperator password: ")
    return request("POST","auth/userpass/login/relayoperator",body={"password":pwd})["auth"]["client_token"]

def seed(token):
    for name in SPECS:
        rid=request("GET","auth/approle/role/"+name+"/role-id",token)["data"]["role_id"]
        sid=request("POST","auth/approle/role/"+name+"/secret-id",token,{})["data"]["secret_id"]
        secure_write(RUNTIME/"bootstrap"/name/"role_id",rid)
        secure_write(RUNTIME/"bootstrap"/name/"secret_id",sid)
        if os.name!="nt" and os.geteuid()==0:
            for f in (RUNTIME/"bootstrap"/name).iterdir(): os.chown(f,10001,10001)
            os.chown(RUNTIME/"bootstrap"/name,10001,10001);os.chmod(RUNTIME/"bootstrap"/name,0o700)
    print(f"Provisioned {len(SPECS)} isolated Agent credential directories (SecretID TTL 24h).")

def init_lab():
    if os.name!="nt":raise RuntimeError("Lab init uses Windows DPAPI; Linux production bootstrap is manual (see README).")
    if RECOVERY.exists():raise RuntimeError("Lab recovery already exists. Use resume-lab if bootstrap failed, or unseal-lab.")
    private_runtime()
    if dpapi(dpapi("preflight"),True)!="preflight": raise RuntimeError("DPAPI preflight failed")
    if request("GET","sys/init")["initialized"]:raise RuntimeError("Refusing to initialize an existing Vault.")
    result=request("PUT","sys/init",body={"secret_shares":1,"secret_threshold":1})
    rec={"unseal":result["keys_base64"][0],"bootstrap_root":result["root_token"],"operator_password":password()}
    save_recovery(rec)
    resume_lab()

def resume_lab():
    rec=recover()
    if "bootstrap_root" not in rec:raise RuntimeError("Bootstrap already complete. Do not overwrite live secrets.")
    unseal_lab()
    configure(rec["bootstrap_root"],rec["operator_password"])
    seed(rec["bootstrap_root"])
    request("POST","auth/token/revoke-self",rec["bootstrap_root"],{})
    del rec["bootstrap_root"];save_recovery(rec)
    print("Vault lab initialized, root token revoked. Recovery and operator password encrypted by Windows DPAPI.")

def unseal_lab():
    rec=recover()
    status=request("GET","sys/seal-status")
    if status["sealed"]: request("PUT","sys/unseal",body={"key":rec["unseal"]})
    print("Vault is unsealed.")

def verify_policies():
    names=list(SPECS)
    count=0
    for name in names:
        p=RUNTIME/"bootstrap"/name
        token=request("POST","auth/approle/login",body={"role_id":(p/"role_id").read_text(),"secret_id":(p/"secret_id").read_text()})["auth"]["client_token"]
        try:
            data=request("GET","relay/data/"+name,token)["data"]["data"]
            assert set(data)==set(SPECS[name]), "Unexpected fields in own path"
            for other in names:
                if other==name:continue
                try: request("GET","relay/data/"+other,token)
                except VaultError as e:
                    assert e.status==403
                    count+=1
                else: raise RuntimeError(name+" can read another service's secrets!")
            # Use capabilities-self, not an actual mutation attempt.
            rights=request("POST","sys/capabilities-self",token,{"paths":["relay/data/"+name,"relay/metadata"]})
            own=rights.get("data",rights)["relay/data/"+name]
            assert own==["read"] or set(own)=={"read"}
        finally:request("POST","auth/token/revoke-self",token,{})
    print(f"PASS {len(names)} own-path reads, {count} denied cross-service reads; read-only policies.")

def reseed():
    token=operator_token()
    try:seed(token)
    finally:request("POST","auth/token/revoke-self",token,{})
    print("Recreate/restart agents under operator control so they load new credentials.")

def configure_existing_vault():
    """Provision new empty relay namespace. Does NOT import or change production secrets."""
    if not sys.stdin.isatty():raise RuntimeError("Use an interactive operator terminal.")
    root=getpass.getpass("Vault bootstrap admin token: ")
    mounts=request("GET","sys/mounts",root);mounts=mounts.get("data",mounts)
    if "relay/" in mounts:raise RuntimeError("Refusing to overwrite an existing relay mount.")
    operator=getpass.getpass("Set relayoperator password (at least 20 chars): ")
    if len(operator)<20 or operator!=getpass.getpass("Confirm password: "):raise RuntimeError("Password invalid or mismatch")
    configure(root,operator,seed_lab=False)
    seed(root)
    print("Empty relay KV configured. Fill exact paths/keys in service-secrets.json via trusted operator UI before starting applications.")
    print("Verify operator login and preserve unseal shares outside the host, then revoke bootstrap root token.")
def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("command",choices=["prepare","init-lab","resume-lab","unseal-lab","reseed","verify-policies","configure-existing-vault","operator-token","show-operator-password"])
    a=p.parse_args()
    funcs={"prepare":prepare,"init-lab":init_lab,"resume-lab":resume_lab,"unseal-lab":unseal_lab,"reseed":reseed,"verify-policies":verify_policies,"configure-existing-vault":configure_existing_vault,
           "operator-token":lambda:print(operator_token()),"show-operator-password":lambda:print(recover()["operator_password"])}
    funcs[a.command]()
if __name__=="__main__":
    try:main()
    except Exception as e:
        print("Vault setup failed:",str(e),file=sys.stderr)
        sys.exit(1)
