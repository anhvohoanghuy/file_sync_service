import assert from "node:assert/strict";
import test from "node:test";
import {uploadMultipart,plan,segments,snapshot} from "../app/multipart.ts";
const sleep=ms=>new Promise(r=>setTimeout(r,ms));
test("4 real concurrent requests with sorted completion and confirmed-byte progress",async()=>{
 let inFlight=0,peak=0;const done=[];const stats=[];
 const parts=await uploadMultipart(35,8,5,async i=>{inFlight++;peak=Math.max(peak,inFlight);await sleep((5-i)*4);done.push(i+1);inFlight--;},p=>stats.push(p),()=>false);
 assert.equal(peak,4);assert.notDeepEqual(done,parts);assert.deepEqual(parts,[1,2,3,4,5]);
 assert.equal(stats.at(-1).confirmedBytes,35);assert.equal(stats.at(-1).percent,94);
 assert.equal(stats.at(-1).completed,5);
});
test("failed part stops scheduling and waits for started writes before rejecting",async()=>{
 let active=0,started=0;let snapshots=[];
 await assert.rejects(uploadMultipart(100,10,10,async i=>{started++;active++;try{if(i===1)throw Error("failure");await sleep(30)}finally{active--}},p=>snapshots.push(p),()=>false),/failure/);
 assert.equal(active,0);assert.equal(started,4);assert.equal(snapshots.at(-1).active,0);
});
test("cancellation stops new work and waits in-flight requests",async()=>{
 let active=0,started=0,cancel=false;
 await assert.rejects(uploadMultipart(100,10,10,async i=>{active++;started++;if(i===0){await sleep(3);cancel=true;}await sleep(20);active--},()=>{},()=>cancel),/UPLOAD_CANCELLED/);
 assert.equal(active,0);assert.equal(started,4);
});
test("small files one lane, zero files no part, large segments bounded, weighted last chunk",()=>{
 assert.equal(plan(1).lanes,1);assert.equal(plan(0).count,0);assert.equal(plan(40*1024*1024).lanes,4);
 assert.equal(segments(["done","active","failed","queued"],4).length,4);
 assert.equal(segments([],10000).length,40);
 assert.equal(snapshot(["queued","done"],10,8).confirmedBytes,2);
});
