import test from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { once } from "node:events";
import { createServer } from "node:net";
import { tmpdir } from "node:os";
import { join } from "node:path";
import {
  copyFileSync, existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync,
} from "node:fs";

// 실행 중인 개발 환경과 분리한 임시 저장소에서 CLI의 실패 경로를 확인한다.
function fixture(t) {
  const root = mkdtempSync(join(tmpdir(), "newstoon demo "));
  t.after(() => rmSync(root, { recursive: true, force: true }));
  copyFileSync(new URL("../../demo.mjs", import.meta.url), join(root, "demo.mjs"));
  const data = join(root, "data");
  const home = join(data, "newstoon-demo");
  mkdirSync(data);
  function run(...args) {
    const result = spawnSync(process.execPath, ["demo.mjs", ...args], { cwd: root, encoding: "utf8", timeout: 5000 });
    assert.ifError(result.error);
    return result;
  }
  return { root, data, home, run };
}

test("missing inputs never create a database or leave a lock", t => {
  const { root, data, run } = fixture(t);
  const result = run("setup", root);
  if (result.stderr.includes("포트를 사용할 수 없습니다")) return t.skip("로컬 서버 실행 중");
  assert.equal(result.status, 1);
  assert.match(result.stderr, /evidence.json.*ZIP/);
  assert.deepEqual(readdirSync(data), []);
  assert.equal(run("stop").status, 0);
});

test("reset requires ownership and backs up only the dedicated directory", t => {
  const { data, home, run } = fixture(t);
  const normal = join(data, "newstoon.mv.db");
  writeFileSync(normal, "normal");
  mkdirSync(home);
  writeFileSync(join(home, "sample"), "demo");
  assert.equal(run("reset").status, 1);
  assert.ok(existsSync(home));
  writeFileSync(join(home, ".owner"), "newstoon-demo-v1");
  assert.equal(run("reset", data).status, 1);
  const reset = run("reset");
  if (reset.stderr.includes("포트를 사용할 수 없습니다")) return t.skip("로컬 서버 실행 중");
  assert.equal(reset.status, 0);
  assert.ok(!existsSync(home));
  const backup = readdirSync(data).find(name => name.startsWith("newstoon-demo.backup-"));
  assert.equal(readFileSync(join(data, backup, "sample"), "utf8"), "demo");
  assert.equal(readFileSync(normal, "utf8"), "normal");
});

test("occupied port blocks startup and stop does not terminate the listener", async t => {
  const { run } = fixture(t);
  const listener = createServer();
  listener.listen(8000, "127.0.0.1");
  try {
    await once(listener, "listening");
  } catch (e) {
    if (e.code === "EADDRINUSE") return t.skip("로컬 서버 실행 중");
    throw e;
  }
  t.after(() => listener.close());
  const result = run("start");
  assert.equal(result.status, 1);
  assert.match(result.stderr, /8000 포트.*기존 서버/);
  assert.equal(run("stop").status, 0);
  assert.ok(listener.listening);
});

test("an active setup blocks concurrent operations and cannot be stopped as a server", t => {
  const { data, home, run } = fixture(t);
  mkdirSync(home);
  writeFileSync(join(home, ".owner"), "newstoon-demo-v1");
  const lock = join(data, ".newstoon-demo.lock");
  const state = JSON.stringify({ action: "setup", id: "in-progress" });
  writeFileSync(lock, state);
  for (const action of ["reset", "start", "stop", "check"]) {
    assert.equal(run(action).status, 1);
    assert.equal(readFileSync(lock, "utf8"), state);
  }
  assert.deepEqual(readdirSync(home), [".owner"]);
});
