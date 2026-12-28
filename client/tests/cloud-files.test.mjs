import assert from "node:assert/strict";
import test from "node:test";
import { fileName, filterFiles, formatBytes, hasError, isAvailable, listFolder, parentPath, responseError } from "../app/cloudFiles.ts";
import { readFile } from "node:fs/promises";

const make = (id, relativePath, status, deviceId = "device-1") => ({
  id, deviceId, relativePath, status, size: 128, checksum: "abc", version: 1,
  createdAt: "2026-12-24T01:00:00Z", updatedAt: null,
});
const files = [
  make("1", "Docs/a.txt", "COMPLETED"),
  make("2", "Docs/Work/b.txt", "AVAILABLE", "device-2"),
  make("3", "Docs-old/c.txt", "CHECKSUM_MISMATCH"),
  make("4", "root.txt", "DELETED"),
  make("5", "Docs/Work/d.txt", "ABORTED", "device-2"),
];

test("folder grouping is segment-aware, including direct and nested files", () => {
  const root = listFolder(files, "");
  assert.deepEqual(root.folders, [["Docs", 3], ["Docs-old", 1]]);
  assert.deepEqual(root.files.map((file) => file.id), ["4"]);
  const docs = listFolder(files, "Docs");
  assert.deepEqual(docs.folders, [["Work", 2]]);
  assert.deepEqual(docs.files.map((file) => file.id), ["1"]);
  assert.deepEqual(listFolder(files, "Docs/Work").files.map((file) => file.id), ["2", "5"]);
  assert.equal(parentPath(make("6", "win\\folder\\a.txt", "COMPLETED")), "win/folder");
  assert.equal(fileName(files[1]), "b.txt");
});

test("filters correctly combine device, status and search, and preserve deleted records", () => {
  assert.deepEqual(filterFiles(files, "*", "active", "").map((file) => file.id), ["1", "2", "3", "5"]);
  assert.deepEqual(filterFiles(files, "*", "errors", "").map((file) => file.id), ["3", "5"]);
  assert.deepEqual(filterFiles(files, "device-2", "*", "WORK/B").map((file) => file.id), ["2"]);
  assert.deepEqual(filterFiles(files, "*", "DELETED", "").map((file) => file.id), ["4"]);
  assert.equal(isAvailable(files[0]), true);
  assert.equal(isAvailable(files[2]), false);
  assert.equal(hasError(files[4]), true);
  assert.equal(formatBytes(0), "0 B");
});

test("backend error response shows actual detail and handles non-JSON proxies", async () => {
  assert.equal(await responseError(new Response(JSON.stringify({message:"Upload lỗi"}), {status:409})), "Upload lỗi");
  assert.match(await responseError(new Response("not found", {status:404})), /chưa được triển khai/);
  assert.match(await responseError(new Response(null, {status:401})), /đăng nhập lại/);
});

test("cloud actions use real authenticated backend requests and never fabricate online devices", async () => {
  const panel = await readFile(new URL("../app/CloudFilesPanel.tsx", import.meta.url), "utf8");
  const client = await readFile(new URL("../app/FileSyncClient.tsx", import.meta.url), "utf8");
  assert.match(panel, /apiRef\.current\("\/files"/);
  assert.match(panel, /\/files\/\$\{encodeURIComponent\(file\.id\)\}\/download/);
  assert.match(panel, /method: "DELETE"/);
  assert.match(panel, /if \(!response\.ok\)/);
  assert.match(panel, /role="alertdialog"/);
  assert.match(panel, /không tự theo dõi thư mục/);
  assert.match(client, /headers\.set\("Authorization"/);
  assert.match(client, /Math\.ceil\(file\.size \/ CHUNK_SIZE\)/);
  assert.match(client, /body: JSON\.stringify\(\{ partNumbers, expectedChecksum: null \}\)/);
});