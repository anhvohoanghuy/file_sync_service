import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

async function render() {
  const workerUrl = new URL("../dist/server/index.js", import.meta.url);
  workerUrl.searchParams.set("test", `${process.pid}-${Date.now()}`);
  const { default: worker } = await import(workerUrl.href);

  return worker.fetch(
    new Request("http://localhost/", { headers: { accept: "text/html" } }),
    { ASSETS: { fetch: async () => new Response("Not found", { status: 404 }) } },
    { waitUntil() {}, passThroughOnException() {} },
  );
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
  assert.match(html, /http:\/\/localhost:8080/);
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
