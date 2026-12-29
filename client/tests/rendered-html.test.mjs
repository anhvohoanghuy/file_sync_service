import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import { spawn } from "node:child_process";
import { createServer } from "node:net";
import { fileURLToPath } from "node:url";

async function render() {
  const srv=createServer();
  await new Promise(resolve=>srv.listen(0,"127.0.0.1",resolve));
  const port=srv.address().port;
  await new Promise(resolve=>srv.close(resolve));
  const cwd=fileURLToPath(new URL("..",import.meta.url));
  const child=spawn(process.execPath,[fileURLToPath(new URL("../node_modules/vinext/dist/cli.js",import.meta.url)),"start","--hostname","127.0.0.1","--port",String(port)],{cwd,stdio:"ignore",windowsHide:true});
  try {
    for(let i=0;i<60;i++){
      try {
        const r=await fetch("http://127.0.0.1:"+port+"/",{headers:{accept:"text/html"}});
        const body=await r.text();
        return new Response(body,{status:r.status,headers:r.headers});
      }catch(e){if(child.exitCode!==null)throw new Error("Production server exited");await new Promise(r=>setTimeout(r,250));}
    }
    throw new Error("Production server did not start");
  }finally {child.kill();}
}

test("server-renders the Relay authentication experience", async () => {
  const response = await render();
  assert.equal(response.status, 200);
  assert.match(response.headers.get("content-type") ?? "", /^text\/html\b/i);

  const html = await response.text();
  assert.match(html, /<html lang="vi">/i);
  assert.match(html, /<title>Relay — File Sync<\/title>/i);
  assert.match(html, /File của bạn/);
  assert.match(html, /Đăng nhập để đồng bộ/);
  assert.match(html, /http:\/\/localhost:18080/);
  assert.match(html, /og:image/);
  assert.doesNotMatch(html, /codex-preview|Your site is taking shape|react-loading-skeleton/i);
});

test("client implements current authentication and multipart endpoints", async () => {
  const source = await readFile(new URL("../app/FileSyncClient.tsx", import.meta.url), "utf8");
  const packageJson = await readFile(new URL("../package.json", import.meta.url), "utf8");

  assert.match(source, /\/auth\/\$\{authMode\}/);
  assert.match(source, /\/auth\/refresh/);
  assert.match(source, /\/files\/uploads/);
  assert.match(source, /\/parts\/"\+partNumber/);
  assert.match(source, /\/complete/);
  assert.match(source, /\/abort/);
  const multipart=await readFile(new URL("../app/multipart.ts",import.meta.url),"utf8");
  assert.match(multipart,/DEFAULT_CHUNK_SIZE=8\*1024\*1024/);
  assert.match(source,/uploadMultipart\(/);
  assert.doesNotMatch(packageJson, /react-loading-skeleton/);
});
