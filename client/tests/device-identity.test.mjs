import assert from "node:assert/strict";
import test from "node:test";
import {getDeviceId, DEVICE_KEY} from "../app/deviceIdentity.ts";
test("device ID is stable across auth requests and preserves existing upload identity",()=>{
 const map=new Map(), store={getItem:k=>map.get(k)??null,setItem:(k,v)=>map.set(k,v)};
 let n=0;const create=()=>`device-${++n}`;
 assert.equal(getDeviceId(store,create),"device-1");
 assert.equal(getDeviceId(store,create),"device-1");
 assert.equal(n,1);
 map.set(DEVICE_KEY,"already-installed-uuid");
 assert.equal(getDeviceId(store,create),"already-installed-uuid");
 map.set(DEVICE_KEY,"web-client");
 assert.equal(getDeviceId(store,create),"device-2");
});
