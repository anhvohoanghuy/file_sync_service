import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {spawnSync} from 'node:child_process';
import {randomUUID, createHash} from 'node:crypto';
const env=Object.fromEntries(readFileSync('.env.micro','utf8').split(/\r?\n/).filter(s=>s.includes('=')).map(s=>{const i=s.indexOf('=');return [s.slice(0,i),s.slice(i+1)]}));
const api="http://127.0.0.1:"+(env.API_PORT||18080), prefix=["compose","--env-file",".env.micro","-f","compose.microservices.yaml"];
const device1="test-"+randomUUID(),device2="test-"+randomUUID(),device3="test-"+randomUUID();
const suffix=randomUUID().slice(0,8), pass="PrivateTest!"+suffix;
const aName="smoke"+suffix,bName="other"+suffix;
async function req(method,path,{token,device=device1,json,body,headers={}}={}){
 return fetch(api+path,{method,headers:{...headers,"X-Device-Id":device,...(token?{"Authorization":"Bearer "+token}:{}),...(json!==undefined?{"Content-Type":"application/json"}:{})},body:json!==undefined?JSON.stringify(json):body,redirect:"manual",signal:AbortSignal.timeout(65000)});
}
async function expect(status,p,label){const r=await p;const txt=await r.text();assert.equal(r.status,status,label+" HTTP "+r.status+" "+(r.ok?"":txt.slice(0,400)));return txt?JSON.parse(txt):undefined;}
function claims(token){return JSON.parse(Buffer.from(token.split(".")[1],"base64url"));}
function docker(args){const x=spawnSync('docker',[...prefix,...args],{encoding:"utf8",timeout:120000});if(x.status!==0)throw Error("Docker test operation failed: "+args[0]);return x.stdout.trim();}
function internal(method,path,json){
 const cmd=["exec","-T","filesync","curl","-sS","-w","\n%{http_code}","-X",method,"-H","X-Internal-Token: "+env.INTERNAL_SERVICE_TOKEN];
 if(json!==undefined)cmd.push("-H","Content-Type: application/json","-d",JSON.stringify(json));
 cmd.push("http://identity-service:8082"+path);const s=docker(cmd),idx=s.lastIndexOf("\n"),code=+s.slice(idx+1),data=s.slice(0,idx);return {code,data:data?JSON.parse(data):undefined};
}
async function register(name,device){return expect(201,req("POST","/auth/register",{device,json:{username:name,email:name+"@example.test",password:pass}}),"register");}
async function login(name,device){return expect(200,req("POST","/auth/login",{device,json:{username:name,password:pass}}),"login");}
let a=await register(aName,device1), b=await register(bName,device3), a2=await login(aName,device2);
const first=claims(a.accessToken), other=claims(b.accessToken);
assert.equal(first.sub,claims(a2.accessToken).sub);assert.notEqual(first.sid,claims(a2.accessToken).sid);
assert.equal(first.tokenType,"ACCESS");assert.equal(typeof first.ver,"number");assert.ok(Array.isArray(first.roles));
assert.equal((await expect(200,req("GET","/users/me",{token:a.accessToken}),"identity me")).id,first.sub);
const bytes=Buffer.alloc(9*1024*1024+7,42);
const init=await expect(200,req("POST","/files/uploads",{token:a.accessToken,json:{path:"test",fileName:"smoke.bin",size:bytes.length}}),"init");
const path="/files/uploads/"+init.fileUploadId;
const parts=[bytes.subarray(0,8*1024*1024),bytes.subarray(8*1024*1024)];
await Promise.all(parts.map((body,i)=>expect(200,req("PUT",path+"/parts/"+(i+1),{token:a.accessToken,body,headers:{"Content-Type":"application/octet-stream"}}),"parallel put")));
assert.equal((await expect(200,req("POST",path+"/complete",{token:a.accessToken,json:{partNumbers:[1,2]}}),"compose")).status,"COMPLETED");
const downloaded=await req("GET","/files/"+init.fileUploadId+"/download",{token:a.accessToken});assert.equal(downloaded.status,200);
assert.equal(createHash("sha256").update(Buffer.from(await downloaded.arrayBuffer())).digest("hex"),createHash("sha256").update(bytes).digest("hex"));
assert.equal((await req("GET","/files/"+init.fileUploadId+"/download",{token:b.accessToken,device:device3})).status,404);
console.log("PASS gateway -> Auth/Identity/FileSync + independent user isolation + actual MinIO multipart");
let old=a;
a=await expect(200,req("POST","/auth/refresh",{json:{refreshToken:a.refreshToken}}),"refresh");
assert.notEqual(claims(a.accessToken).jti,first.jti);assert.equal(claims(a.accessToken).sid,first.sid);
assert.equal((await req("GET","/files",{token:old.accessToken})).status,401);
const sessions=await expect(200,req("GET","/auth/sessions",{token:a.accessToken}),"device list");
assert.equal(sessions.length,2);assert.ok(sessions.some(s=>s.deviceId===device2));
await expect(204,req("POST","/auth/logout-device",{token:a.accessToken,json:{deviceId:device2}}),"logout device");
assert.equal((await req("GET","/files",{token:a2.accessToken,device:device2})).status,401);
assert.equal((await req("POST","/auth/refresh",{device:device2,json:{refreshToken:a2.refreshToken}})).status,401);
assert.equal((await req("GET","/files",{token:a.accessToken})).status,200);
console.log("PASS refresh invalidates old JTI + logout device leaves other sessions active");
const change=internal("PUT","/internal/identity/users/"+first.sub+"/profile",{name:aName+"updated",email:aName+"@example.test",roles:["USER"]});
assert.equal(change.code,200,"profile update");
assert.equal((await req("GET","/files",{token:a.accessToken})).status,401);
old=a;a=await expect(200,req("POST","/auth/refresh",{json:{refreshToken:a.refreshToken}}),"refresh after role/profile change");
assert.equal(claims(a.accessToken).ver,first.ver+1);assert.equal((await req("GET","/files",{token:a.accessToken})).status,200);
console.log("PASS identity DB version update -> Redis fence -> old access rejected, refresh receives next version");
await expect(204,req("POST","/auth/logout-all",{token:a.accessToken}),"logout all");
assert.equal((await req("GET","/files",{token:a.accessToken})).status,401);
assert.equal((await req("POST","/auth/refresh",{json:{refreshToken:a.refreshToken}})).status,401);
a=await login(aName,device1);
try{
 docker(["stop","auth-service"]);
 assert.equal((await req("GET","/files",{token:a.accessToken})).status,200);
 console.log("PASS FileSync verifies JWT and Redis even when Auth service stopped");
}finally{
 docker(["start","auth-service"]);
 for(let i=0;i<45;i++){
   let h="";try{h=docker(["exec","-T","filesync","curl","-s","-o","/dev/null","-w","%{http_code}","-H","X-Internal-Token: "+env.INTERNAL_SERVICE_TOKEN,"http://auth-service:8081/internal/health"]);}catch{}
   if(h==="200")break;
   if(i===44)throw Error("Auth service readiness timeout");
   await new Promise(r=>setTimeout(r,1000));
 }
}
assert.ok([403,404].includes((await req("GET","/internal/identity/users/"+first.sub+"/state",{headers:{"X-Internal-Token":env.INTERNAL_SERVICE_TOKEN}})).status));
const lock=internal("PUT","/internal/identity/users/"+first.sub+"/lock",{locked:true});assert.equal(lock.code,200);assert.equal(lock.data.status,"LOCKED");assert.equal(lock.data.purgeAfter,null);
assert.equal((await req("GET","/files",{token:a.accessToken})).status,403);
assert.equal((await req("GET","/files",{token:b.accessToken,device:device3})).status,200);
const active=internal("PUT","/internal/identity/users/"+first.sub+"/lock",{locked:false});assert.equal(active.code,200);assert.equal(active.data.status,"ACTIVE");
for(let i=0;i<30;i++){try{a=await login(aName,device1);break;}catch(e){if(i===29)throw e;await new Promise(r=>setTimeout(r,1500));}}
const retained=await req("GET","/files/"+init.fileUploadId+"/download",{token:a.accessToken});assert.equal(retained.status,200);await retained.arrayBuffer();
const deletion=await expect(202,req("DELETE","/users/me",{token:a.accessToken,json:{confirm:first.sub,username:aName,password:pass}}),"request deletion");
assert.equal(deletion.status,"DELETE_PENDING");assert.equal(new Date(deletion.purgeAfter)-new Date(deletion.requestedAt),30*86400000);
assert.equal((await req("GET","/files",{token:a.accessToken})).status,403);
assert.equal(internal("POST","/internal/identity/users/"+first.sub+"/cancel-delete").data.status,"LOCKED");
console.log("PASS lock/delete revoke + 30-day retention, ordinary lock preserves stored file");
console.log("ALL MICROSERVICE SMOKES PASSED");
