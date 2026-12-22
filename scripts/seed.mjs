import { spawnSync } from "node:child_process";
import { createHash } from "node:crypto";
import { existsSync, readFileSync } from "node:fs";
import { join, resolve } from "node:path";
import { parseArgs } from "node:util";
import assert from "node:assert/strict";

const repo = resolve(import.meta.dirname, "..");
const backend = join(repo, "backend");
const manifest = join(repo, "fixtures/team/manifest.json");
const read = path => JSON.parse(readFileSync(path, "utf8"));

function install(archive, offline) {
  const zip = archive ? resolve(archive) : join(repo, "../NewsToon-Images-11.zip");
  if (!existsSync(zip)) throw Error("이미지 ZIP이 없습니다. node scripts/seed.mjs setup <ZIP 경로>");
  // 등록은 개발 DB·업로드 경로만 공유한다. 개인 키나 시연 계정 설정은 필요 없다.
  const env = Object.fromEntries(Object.entries(process.env).filter(([key]) =>
    !/^(SPRING_|LOADER_|NEWSTOON_|DEMO_|GMS_|OPENAI_)/i.test(key)
      || ["NEWSTOON_DB_PATH", "NEWSTOON_UPLOAD_ROOT"].includes(key)));
  function run(command, args) {
    const result = spawnSync(command, args, { cwd: backend, env, windowsHide: true, stdio: "inherit" });
    if (result.error) throw result.error;
    if (result.status !== 0) throw Error(command + " 실행 실패. DB를 사용하는 서버와 H2 도구를 종료한 뒤 로그를 확인하세요.");
  }
  const win = process.platform === "win32";
  run(win ? "cmd.exe" : "sh", [...(win ? ["/d", "/c", "mvnw.cmd"] : ["./mvnw"]),
    ...(offline ? ["-o"] : []), "-B", "-ntp", "-DskipTests", "package"]);
  run(env.JAVA_HOME ? join(env.JAVA_HOME, "bin/java") : "java", [
    "-Xmx768m", "-Dstdout.encoding=UTF-8", "-Dloader.path=target/test-classes",
    "-Dloader.main=io.newstoon.feed.TeamSeed", "-cp", "target/newstoon-api-0.1.0-SNAPSHOT.jar",
    "org.springframework.boot.loader.launch.PropertiesLauncher", manifest, zip,
  ]);
}

async function verify(port, chat) {
  assert(/^[1-9]\d{0,4}$/.test(port) && Number(port) <= 65535, "로컬 포트 번호를 확인하세요.");
  async function request(path, question) {
    assert(/^\/(api|images)\//.test(path));
    const res = await fetch("http://127.0.0.1:" + port + path, {
      redirect: "error", signal: AbortSignal.timeout(15000),
      ...(question && { method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ question }) }),
    });
    assert.equal(res.status, 200, path + " HTTP " + res.status);
    return res;
  }
  const api = async (path, question) => (await request(path, question)).json();
  const rows = read(manifest);
  const catalog = read(join(backend, "src/main/resources/chat-suggestions.json"));
  async function readFeed(category) {
    const items = [];
    for (let page = 0; ; page++) {
      const part = await api("/api/toons?size=50&page=" + page + "&category=" + category);
      items.push(...part.items);
      if (!part.hasNext) {
        assert.equal(items.length, part.totalElements, category + " 피드 건수 불일치");
        return items;
      }
      assert(part.items.length && items.length < part.totalElements, "피드 페이지 정보가 일치하지 않습니다.");
    }
  }
  const feed = await readFeed("ALL");
  const domestic = new Set((await readFeed("DOMESTIC")).map(t => t.id));
  const global = new Set((await readFeed("GLOBAL")).map(t => t.id));
  let cuts = 0, questions = 0;
  for (const item of rows) {
    const matches = feed.filter(t => t.source.url === item.article.sourceUrl);
    assert.equal(matches.length, 1, item.key + " 누락 또는 중복. 등록과 서버의 DB 및 업로드 경로를 확인하세요.");
    const [toon] = matches;
    assert.equal(domestic.has(toon.id), item.category !== "GLOBAL", item.key + " 국내 분류 오류");
    assert.equal(global.has(toon.id), item.category === "GLOBAL", item.key + " 해외 분류 오류");
    assert.equal(toon.source.sourceProvider, item.article.sourceProvider);
    assert.equal(toon.source.publisher, item.article.publisher);
    assert.equal(toon.source.license.code, item.article.licenseCode);
    assert.equal(toon.source.license.url, item.article.licenseUrl);
    assert.equal(toon.category, item.category);
    assert.equal(toon.title, item.board.headline);
    const path = "/api/toons/" + toon.id;
    for (const { style, art } of [{ art: item.original }, ...item.variants]) {
      const result = await api(style ? path + "/variants?styleKey=" + style : path);
      if (style) assert.equal(result.styleKey, style);
      assert.equal(result.cuts.length, 4);
      for (const [i, cut] of result.cuts.entries()) {
        assert.equal(cut.cutOrder, i + 1);
        assert.equal(cut.captionText, item.board.cuts[i].overlay.captionText);
        const image = await request(cut.imageUrl);
        const hash = createHash("sha256").update(new Uint8Array(await image.arrayBuffer())).digest("hex");
        assert.equal(hash, art.sha256[i], item.key + " " + cut.imageUrl);
        cuts++;
      }
    }
    const expected = catalog.find(e => e.sourceProvider === item.article.sourceProvider
      && e.sourceArticleKey === item.article.sourceArticleKey && e.sourceRevision === item.article.sourceRevision);
    assert(expected?.questions.length, item.key + " 추천 질문 목록 누락");
    const suggestions = await request(path + "/chat/suggestions");
    if (chat && suggestions.headers.get("X-NewsToon-Chat-Mode") !== "LOCAL") {
      throw Error("로컬 채팅 모드를 확인할 수 없어 질문을 보내지 않았습니다. 외부 채팅을 끈 백엔드 포트를 지정하세요.");
    }
    const list = await suggestions.json();
    assert.deepEqual(list.questions, expected.questions.map(q => q.question), item.key + " 추천 질문 불일치");
    for (const q of expected.questions) {
      if (chat) {
        const answer = await api(path + "/chat", q.question);
        assert.equal(answer.answerType, "LOCAL");
        assert.equal(answer.status, "ANSWERED", item.key + " " + q.question);
        assert.equal(answer.toonId, toon.id);
        assert(answer.citations.some(c => c.passageId === q.passageId), q.question);
      }
      questions++;
    }
  }
  console.log("피드 " + feed.length + "편(국내 " + domestic.size + "편, 해외 " + global.size
    + "편) 중 팀 기사 " + rows.length + "편, " + cuts + "컷, 추천 질문 "
    + questions + "건" + (chat ? "과 로컬 인용" : "") + " 검증 완료");
}

try {
  const { positionals, values } = parseArgs({ allowPositionals: true, options: {
    offline: { type: "boolean" }, port: { type: "string" }, "local-chat": { type: "boolean" },
  } });
  const [command, archive] = positionals;
  if (["setup", "sync"].includes(command) && positionals.length <= 2 && !values.port && !values["local-chat"]) {
    install(archive, values.offline);
  } else if (command === "verify" && positionals.length === 1 && !values.offline) {
    await verify(values.port ?? "8000", values["local-chat"]);
  } else {
    throw Error("node scripts/seed.mjs setup|sync [ZIP] [--offline] 또는 verify [--port 8000] [--local-chat]");
  }
} catch (error) {
  console.error(error.message, error.cause?.message ?? "");
  process.exitCode = 1;
}
