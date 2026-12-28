import assert from "node:assert/strict";
import test from "node:test";
import {googleOAuth} from "../app/googleOAuth.ts";
const id="a".repeat(43);
const abort=()=>new AbortController().signal;
test("authorization code flow uses server browser and app verifier, no Google token",async()=>{
 const calls=[];let opened;
 const response=await googleOAuth("https://sync.example","login",async(path,body)=>{
  calls.push({path,body});
  if(path.endsWith("/start"))return Response.json({id});
  return calls.length===2?new Response(null,{status:202}):Response.json({accessToken:"app-token",refreshToken:"app-refresh"});
 },url=>opened=url,abort(),undefined,1);
 assert.equal(opened,"https://sync.example/auth/google/browser?flow="+id);
 assert.equal(calls[0].path,"/auth/google/start");
 assert.equal(calls[1].path,"/auth/google/exchange");
 assert.equal(calls[1].body.verifier,calls[2].body.verifier);
 const expected=Buffer.from(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(calls[1].body.verifier))).toString("base64url");
 assert.equal(calls[0].body.challenge,expected);
 assert.equal(calls[1].body.id,id); assert.equal("credential" in calls[1].body,false);
 assert.equal(response.status,200);
});
test("link uses separate authenticated start/exchange with password only on exchange",async()=>{
 let calls=[];
 const r=await googleOAuth("https://sync.example","link",async(path,body)=>{calls.push({path,body});return path.endsWith("/start")?Response.json({id}):new Response(null,{status:204});},()=>{},abort(),"local-password",1);
 assert.equal(r.status,204);assert.equal(calls[0].path,"/auth/google/link/start");assert.equal("password" in calls[0].body,false);assert.equal(calls[1].path,"/auth/google/link/exchange");assert.equal(calls[1].body.password,"local-password");
});
test("untrusted flow id and cancelled start do not open browser",async()=>{
 let count=0;
 await assert.rejects(googleOAuth("https://sync.example","login",async()=>Response.json({id:"https://evil.example"}),()=>count++,abort()),/không hợp lệ/);
 const c=new AbortController();c.abort();
 await assert.rejects(googleOAuth("https://sync.example","login",async()=>Response.json({id}),()=>count++,c.signal));
 assert.equal(count,0);
});
