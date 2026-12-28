import assert from "node:assert/strict";
import test from "node:test";
import { createSession, initializeSession, readStoredSession, removeSession, rotateSession, saveSession, TOKEN_KEY } from "../app/authSession.ts";
const pair = (n) => ({ accessToken: "access-" + n, refreshToken: "refresh-" + n, tokenType: "Bearer" });
function store() {
  const values = new Map();
  return { getItem:k=>values.get(k)??null, setItem:(k,v)=>values.set(k,v), removeItem:k=>values.delete(k) };
}
function locks() {
  let tail = Promise.resolve(); return { request(_name, f) { const p=tail.then(f); tail=p.catch(()=>{}); return p; } };
}
test("two stale tabs sharing a session rotate only once", async () => {
  const s=store(), l=locks(), original=createSession(pair(1),"https://sync.example");
  saveSession(s,original);
  let rotations=0;
  const rotate=async latest=>{assert.equal(latest.refreshToken,"refresh-1"); rotations++; await new Promise(r=>setTimeout(r,20)); return pair(2);};
  const [a,b,c]=await Promise.all([1,2,3].map(()=>rotateSession(s,l,original,rotate)));
  assert.equal(rotations,1);
  assert.equal(a.refreshToken,"refresh-2");
  assert.deepEqual(a,b);assert.deepEqual(a,c);assert.deepEqual(readStoredSession(s),a);
  assert.equal(a.sessionId,original.sessionId);
});
test("stale tab cannot refresh or log out another account", async () => {
  const s=store(),l=locks(),a=createSession(pair(1),"https://sync.example"), b=createSession(pair(2),"https://sync.example");
  saveSession(s,b);
  await assert.rejects(rotateSession(s,l,a,()=>assert.fail("must not rotate")));
  await removeSession(s,l,a,()=>assert.fail("must not revoke"));
  assert.deepEqual(readStoredSession(s),b);
});
test("logout revokes newest rotated token, clears local session", async () => {
  const s=store(),l=locks(),a=createSession(pair(1),"https://sync.example"); saveSession(s,a);
  const next=await rotateSession(s,l,a,()=>Promise.resolve(pair(2)));
  await removeSession(s,l,a,async latest=>assert.equal(latest.refreshToken,next.refreshToken));
  assert.equal(readStoredSession(s),null);
});
test("legacy migration uses one shared identity; no unlocked rotation", async () => {
  const s=store(),l=locks(); s.setItem(TOKEN_KEY,JSON.stringify(pair(1)));
  const [a,b]=await Promise.all([initializeSession(s,l,"https://sync.example"),initializeSession(s,l,"https://sync.example")]);
  assert.deepEqual(a,b);
  await assert.rejects(rotateSession(s,undefined,a,()=>assert.fail("must not rotate")));
});
