import { spawn, spawnSync } from "node:child_process";
import { randomUUID } from "node:crypto";
import {
  existsSync, lstatSync, mkdirSync, readFileSync, readdirSync, renameSync, unlinkSync, writeFileSync,
} from "node:fs";
import { createServer } from "node:net";
import { join, resolve } from "node:path";
import { setTimeout as delay } from "node:timers/promises";

const repo = import.meta.dirname;
const data = join(repo, "data");
const home = join(data, "newstoon-demo");
const lock = join(data, ".newstoon-demo.lock");
const ready = join(home, ".ready");
const marker = join(home, ".owner");
const owner = "newstoon-demo-v1";
const backend = join(repo, "backend");
const frontend = join(repo, "frontend");
const jar = join(backend, "target/newstoon-api-0.1.0-SNAPSHOT.jar");
const java = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, "bin/java") : "java";
const variants = join(repo, "docs/api/verify-variants.mjs");
const host = "127.0.0.1";
const api = "http://" + host + ":8000";
const web = "http://" + host + ":3000";
const text = file => readFileSync(file, "utf8");
const json = file => JSON.parse(text(file));
const fail = message => { throw new Error(message); };

// 일반 앱의 DB·포트·AI 설정과 시연 암호를 자식 프로세스에 물려주지 않는다.
const clean = Object.fromEntries(Object.entries(process.env).filter(([key]) =>
  !/^(NEWSTOON_|SPRING_|DEMO_|LOADER_|JAVA_TOOL_OPTIONS$|_JAVA_OPTIONS$|JDK_JAVA_OPTIONS$|NODE_OPTIONS$|OPENAI_|GMS_)/i.test(key)));

function run(command, args, cwd, { capture = false, env = clean } = {}) {
  // Windows 배치 파일에만 고정 인수를 전달한다. 자료 경로는 셸을 거치지 않는다.
  const batch = process.platform === "win32" && ["mvnw.cmd", "pnpm"].includes(command);
  const result = spawnSync(batch ? "cmd.exe" : command, batch ? ["/d", "/c", command, ...args] : args, {
    cwd, env, windowsHide: true, encoding: "utf8",
    stdio: ["inherit", capture ? "pipe" : "inherit", "inherit"],
  });
  if (result.error || result.status !== 0) fail(command + " 실행 실패. 설치 버전, 경로와 위 오류를 확인하세요.");
  return result.stdout?.trim();
}

function runtime(build) {
  if (Number(process.versions.node.split(".")[0]) < 24) fail("Node.js 24 이상이 필요합니다.");
  const javac = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, "bin/javac") : "javac";
  if (!/^(?:java|openjdk) 21[. ]/i.test(run(java, ["--version"], repo, { capture: true })) ||
      !/^javac 21[. ]/.test(run(javac, ["--version"], repo, { capture: true }))) fail("JAVA_HOME을 JDK 21 폴더로 지정하세요.");
  if (build && !/^11\./.test(run("pnpm", ["--version"], frontend, { capture: true }))) {
    fail("pnpm 11을 설치하세요.");
  }
}

async function freePorts() {
  for (const port of [8000, 3000]) {
    const listener = createServer();
    await new Promise((ok, reject) => {
      listener.once("error", () => reject(new Error(port + " 포트를 사용할 수 없습니다. 기존 서버를 확인한 후 다시 실행하세요.")));
      listener.listen(port, host, () => listener.close(ok));
    });
  }
}

function file(path) {
  if (!lstatSync(path, { throwIfNoEntry: false })?.isFile()) fail("파일 누락: " + path + " — 시연 ZIP을 다시 풀고 setup을 실행하세요.");
}

function directory(path) {
  if (!lstatSync(path, { throwIfNoEntry: false })?.isDirectory()) fail("실제 폴더가 필요합니다. 경로와 링크를 확인하세요: " + path);
}

function owned() {
  directory(data);
  if (!existsSync(home)) fail("먼저 node demo.mjs setup <자료 폴더>를 실행하세요.");
  directory(home);
  file(marker);
  if (text(marker) !== owner) fail("시연 전용 표식이 없어 작업을 중단했습니다.");
  for (const entry of readdirSync(home, { recursive: true, withFileTypes: true })) {
    if (entry.isSymbolicLink()) fail("시연 폴더에서 링크를 분리하세요: " + entry.name);
  }
}

function sources(bundle) {
  const seed = join(bundle, "seed");
  file(join(seed, "evidence.json"));
  directory(join(bundle, "variants"));
  const originals = new Map();
  for (const [provider, count] of [["policy", 19], ["global-voices", 1]]) {
    const root = join(seed, provider);
    directory(root);
    const items = readdirSync(root, { withFileTypes: true }).filter(d => d.isDirectory());
    if (items.length !== count) fail(root + "에 " + count + "편이 필요합니다. #65 시연 ZIP을 다시 풀어 주세요.");
    for (const item of items) {
      const dir = join(root, item.name);
      for (const name of ["article.json", "storyboard.json", "01.jpg", "02.jpg", "03.jpg", "04.jpg"]) file(join(dir, name));
      originals.set(json(join(dir, "article.json")).article.sourceUrl, dir);
    }
  }
  if (originals.size !== 20) fail("시연 기사 URL이 중복됩니다.");
  try {
    const paths = run(process.execPath, [variants, "--paths"], bundle, { capture: true }).split(/\r?\n/);
    if (paths.length === 9) return { originals, paths: [seed, ...paths.map(p => join(bundle, p))] };
  } catch {
    // 검사기가 누락 경로나 해시 오류를 표준 오류에 출력한다.
  }
  fail("화풍 9세트를 확인할 수 없습니다. #65 ZIP을 빈 폴더에 다시 풀어 주세요.");
}

const teamArchive = path => /\.zip$/i.test(path);

function setup(bundle, offline) {
  const team = teamArchive(bundle);
  if (team) file(bundle);
  const kind = join(home, ".bundle-kind");
  const requested = team ? "team" : "originals";
  // 기존 시연 DB는 항상 20편이었다. 준비 실패 후에도 두 종류를 섞지 않는다.
  const previous = existsSync(kind) ? text(kind) :
    (existsSync(ready) && teamArchive(text(ready)) ? "team" : "originals");
  if (existsSync(join(home, "db/news.mv.db")) && previous !== requested) {
    fail("다른 시연 자료가 등록되어 있습니다. reset으로 백업한 뒤 준비하세요.");
  }
  const paths = team ? [join(repo, "fixtures/team/manifest.json"), bundle] : sources(bundle).paths;
  runtime(true);
  const win = process.platform === "win32";
  run(win ? "mvnw.cmd" : "sh", [...(win ? [] : ["./mvnw"]), ...(offline ? ["-o"] : []),
    "-B", "-ntp", "-DskipTests", "package"], backend);
  run("pnpm", ["install", "--frozen-lockfile", ...(offline ? ["--offline"] : [])], frontend);
  run("pnpm", ["build"], frontend, { env: { ...clean, NODE_ENV: "production" } });

  if (!existsSync(home)) {
    mkdirSync(home);
    writeFileSync(marker, owner, { flag: "wx" });
  }
  owned();
  if (existsSync(ready)) unlinkSync(ready);
  writeFileSync(kind, requested);
  const env = { ...clean };
  for (const key of ["DEMO_READER_PASSWORD", "DEMO_ADMIN_PASSWORD"]) {
    if (process.env[key]) env[key] = process.env[key];
  }
  // 테스트 클래스 경로는 준비 단계에서만 사용한다.
  run(java, ["-Dstdout.encoding=UTF-8", "-Dloader.path=" + join(backend, "target/test-classes"),
    "-Dloader.main=io.newstoon.seed.DemoSetup", "-cp", jar,
    "org.springframework.boot.loader.launch.PropertiesLauncher", ...paths], home, { env });
  writeFileSync(ready, bundle, { flag: "wx" });
  console.log("준비 완료. node demo.mjs start");
}

function prepared() {
  owned();
  if (!existsSync(ready)) fail("시연 준비가 끝나지 않았습니다. setup을 실행하세요.");
  for (const path of [jar, join(frontend, "dist/index.html"), join(home, "db/news.mv.db")]) {
    if (!existsSync(path)) fail(path + "이 없습니다. setup으로 다시 준비하세요.");
  }
  const images = join(home, "uploads/images/toons");
  directory(images);
  const expected = teamArchive(text(ready)) ? 128 : 116;
  if (readdirSync(images, { recursive: true }).filter(p => p.endsWith(".jpg")).length !== expected) {
    fail("원본과 화풍 JPEG " + expected + "장을 확인하세요. 누락 시 reset 후 setup으로 복원하세요.");
  }
  return text(ready);
}

async function start(id) {
  runtime(false);
  prepared();
  const children = [];
  let stopping = false;
  const stop = () => { stopping = true; };
  process.on("SIGINT", stop);
  process.on("SIGTERM", stop);
  const request = join(home, ".stop-" + id);
  function launch(command, args, extra = {}) {
    const child = spawn(command, args, { cwd: home, env: { ...clean, ...extra }, stdio: "inherit", windowsHide: true });
    child.on("error", e => { console.error(e.message); process.exitCode = 1; stop(); });
    children.push(child);
  }
  try {
    launch(java, ["-jar", jar, "--spring.profiles.active=local", "--spring.config.location=classpath:/application.yml",
      "--server.address=" + host, "--server.port=8000", "--spring.batch.job.enabled=false",
      "--spring.batch.jdbc.initialize-schema=never", "--spring.datasource.url=jdbc:h2:file:./db/news;IFEXISTS=TRUE;WRITE_DELAY=0",
      "--NEWSTOON_UPLOAD_ROOT=./uploads", "--NEWSTOON_GMS_ENABLED=false", "--NEWSTOON_VARIANT_LOCAL_PORT=0"]);
    launch(process.execPath, [join(frontend, "server.js"), "--offline-demo"], { NODE_ENV: "production", PORT: "3000", HOST: host });
    const deadline = Date.now() + 90000;
    let serving = false;
    while (!stopping && !existsSync(request)) {
      if (children.some(c => c.exitCode !== null || c.signalCode)) fail("서버가 종료됐습니다. 포트와 DB 잠금을 확인하세요.");
      if (!serving) {
        if (Date.now() > deadline) fail("서버 응답 시간 초과. 위 로그와 DB 경로를 확인하세요.");
        const res = await fetch(web + "/api/styles", { redirect: "error", signal: AbortSignal.timeout(1500) }).catch(() => null);
        if (res?.ok && (await res.json()).localConfigured === false) {
          serving = true;
          console.log("MOCK 준비 완료", web + "/reels", web + "/admin/batch", "종료: Ctrl+C 또는 node demo.mjs stop");
        }
      }
      await delay(400);
    }
  } finally {
    // 포트나 저장된 PID로 다른 프로그램을 종료하지 않는다.
    await Promise.all(children.map(child => new Promise(done => {
      if (!child.pid || child.exitCode !== null || child.signalCode) return done();
      child.once("exit", done);
      child.kill();
    })));
    if (existsSync(request)) unlinkSync(request);
  }
}

async function stop() {
  if (!existsSync(lock)) return console.log("실행 중인 시연이 없습니다.");
  owned();
  const { action, id } = json(lock);
  if (action !== "start" || !/^[a-f0-9-]{36}$/.test(id)) fail("진행 중인 작업이 끝난 후 다시 시도하세요.");
  const request = join(home, ".stop-" + id);
  if (!existsSync(request)) writeFileSync(request, "", { flag: "wx" });
  for (let i = 0; i < 60; i++) {
    if (!existsSync(lock) || json(lock).id !== id) return console.log("시연 서버 종료 완료");
    await delay(250);
  }
  fail("시연 터미널에서 Ctrl+C를 누르고 잠금 상태를 확인하세요.");
}

async function check() {
  if (!existsSync(lock) || json(lock).action !== "start") fail("먼저 node demo.mjs start를 실행하세요.");
  const bundle = prepared();
  const page = await fetch(web + "/reels", { redirect: "error", signal: AbortSignal.timeout(5000) });
  if (!page.ok || !page.headers.get("content-security-policy")?.includes("default-src 'self'") ||
      /<link\b[^>]*href="https?:/i.test(await page.text())) fail("시연 프론트의 외부 리소스 설정을 확인하세요.");
  // 동기 검사기가 실행되는 동안 프론트의 유휴 연결이 만료되므로 먼저 프록시까지 확인한다.
  const styles = await fetch(web + "/api/styles", { redirect: "error", signal: AbortSignal.timeout(10000) });
  if (!styles.ok || (await styles.json()).localConfigured !== false) fail("프론트 프록시와 화풍 설정을 확인하세요.");
  if (teamArchive(bundle)) {
    run(process.execPath, [join(repo, "scripts/seed.mjs"), "verify", "--local-chat"], repo);
    return;
  }
  const { originals } = sources(bundle);
  async function get(path) {
    const res = await fetch(api + path, { redirect: "error", signal: AbortSignal.timeout(12000) });
    if (!res.ok) fail(path + " 응답 실패. start 로그를 확인하세요.");
    return res;
  }
  const { items } = await (await get("/api/toons?size=50")).json();
  for (const { id } of items) {
    const detail = await (await get("/api/toons/" + id)).json();
    const dir = originals.get(detail.source.url);
    if (!dir || detail.cuts.length !== 4) fail("기사와 원본 연결 오류: " + id);
    const board = json(join(dir, "storyboard.json"));
    for (const [i, cut] of detail.cuts.entries()) {
      const response = await get(cut.imageUrl);
      const expected = readFileSync(join(dir, "0" + (i + 1) + ".jpg"));
      if (cut.captionText !== board.storyboard.cuts[i].overlay.captionText ||
          !Buffer.from(await response.arrayBuffer()).equals(expected)) fail("원본 대사 또는 이미지 불일치: " + dir);
    }
    originals.delete(detail.source.url);
  }
  if (originals.size) fail("누락된 기사: " + [...originals.values()].join(", "));
  console.log("원본 20편과 대사·JPEG 80장 확인");
  run(process.execPath, [join(repo, "docs/api/rag/verify-demo.mjs")], bundle);
  run(process.execPath, [variants], bundle);
  console.log("시연 점검 완료");
}

async function main([action, input, option, ...extra]) {
  const setupArgs = action === "setup" && input && !input.startsWith("-") && (!option || option === "--offline");
  if (extra.length || (!setupArgs && (input || !["start", "check", "stop", "reset"].includes(action)))) {
    fail("node demo.mjs setup <20편 폴더 또는 11편 ZIP> [--offline] 또는 node demo.mjs start|check|stop|reset");
  }
  if (action === "stop") return stop();
  if (action === "check") return check();
  if (!existsSync(data)) mkdirSync(data);
  directory(data);
  const id = randomUUID();
  try {
    writeFileSync(lock, JSON.stringify({ action, id }), { flag: "wx" });
  } catch (error) {
    if (error.code === "EEXIST") fail("시연 작업 중입니다. node demo.mjs stop 또는 README의 잠금 복구 절차를 확인하세요.");
    throw error;
  }
  try {
    if (existsSync(home)) owned();
    await freePorts();
    if (action === "setup") setup(resolve(input), option === "--offline");
    if (action === "start") await start(id);
    if (action === "reset") {
      owned();
      const backup = home + ".backup-" + id;
      renameSync(home, backup);
      console.log("시연 자료를 백업했습니다. setup으로 새로 준비하세요.", backup);
    }
  } finally {
    unlinkSync(lock);
  }
}

main(process.argv.slice(2)).catch(error => {
  console.error("시연 실패:", error.message);
  process.exitCode = 1;
});
