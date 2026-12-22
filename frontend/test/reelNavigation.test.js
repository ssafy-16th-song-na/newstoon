import assert from "node:assert/strict";
import test from "node:test";
import { createSSRApp } from "vue";
import { renderToString } from "vue/server-renderer";
import { createServer } from "vite";
import vue from "@vitejs/plugin-vue";
import { adjacentArticle, createPlaybackClock, createWheelStep, isReaderInput, playbackDelay, readerKey, useReelNavigation } from "../src/reelNavigation.js";
import { loadReel, toReelCuts } from "../src/readerReels.js";
import policy from "../../docs/api/examples/policy-briefing.json" with { type: "json" };
import globalToon from "../../docs/api/examples/global-voices.json" with { type: "json" };

test("본문만 기승전결로 정렬하고 이미지·대사·원문 저자를 같은 기사에 묶는다", async () => {
  const detail = { ...globalToon, cuts: [...globalToon.cuts].reverse() };
  const article = await loadReel(detail.id, async () => Response.json(detail));
  assert.deepEqual(article.cuts.map(c => c.cutOrder), [1, 2, 3, 4]);
  assert.deepEqual(article.cuts.map(c => c.primaryDialogue), globalToon.cuts.map(c => c.captionText));
  assert.equal(article.sourceAuthor, globalToon.source.author);
  assert.equal(article.sourceUrl, globalToon.source.url);
  assert.equal(article.licenseUrl, globalToon.source.license.url);
  assert.equal(article.cuts[0].speakerName, "");
  assert.equal(toReelCuts(detail)[3].imageUrl, globalToon.cuts[3].imageUrl);
  assert.equal(detail.cuts[0].cutOrder, 4);
});

test("누락·중복 컷, 다른 기사의 그림, 잘못된 순서나 빈 대사를 표시하지 않는다", () => {
  for (const change of [
    d => d.cuts.pop(),
    d => d.cuts.push(d.cuts[0]),
    d => { d.cuts[3].cutOrder = 2; },
    d => { d.cuts[0].beat = "TURN"; },
    d => { d.cuts[2].imageUrl = globalToon.cuts[2].imageUrl; },
    d => { d.cuts[1].captionText = "  "; },
    d => { d.thumbnailUrl = globalToon.thumbnailUrl; },
  ]) {
    const detail = structuredClone(policy);
    change(detail);
    assert.throws(() => toReelCuts(detail));
  }
});

test("저장함·알림·개인 설정은 로그인 상태별로 가능한 동작만 안내한다", async t => {
  const vite = await createServer({
    configFile: false, plugins: [vue()], appType: "custom", optimizeDeps: { noDiscovery: true },
    server: { middlewareMode: true, ws: false, hmr: false, watch: null },
  });
  t.after(() => vite.close());
  async function render(name, props) {
    const { default: view } = await vite.ssrLoadModule("/src/components/" + name + ".vue");
    return renderToString(createSSRApp(view, props));
  }
  const saved = status => render("BookmarksView", { status, bookmarkedToons: [], pending: {} });
  assert.match(await saved("idle"), /로그인 · 회원가입/);
  assert.match(await saved("ready"), /릴스 둘러보기/);
  assert.match(await saved("error"), /다시 시도/);
  assert.doesNotMatch(await saved("loading"), /<button/);
  const notifications = await render("NotificationsView", { status: "guest", notifications: [] });
  assert.match(notifications, /로그인 · 회원가입/);
  assert.doesNotMatch(notifications, /모두 읽음/);
  const profile = await render("ProfileSettingsView", {
    profileAge: { state: {} }, settings: { autoPlaySeconds: 3.5 }, bookmarkStatus: "idle", isDark: false,
  });
  assert.match(profile, /기본 선호 화풍/);
  assert.doesNotMatch(profile, /로그인|로그아웃|prof-email/);
});

function press(player, key, previous = assert.fail, next = assert.fail) {
  let handled = false;
  player.navigate({ key, preventDefault() { handled = true; } }, previous, next);
  return handled;
}

test("네 컷 모두 같은 위치에서 한 컷 보기로 돌아오며 자동 전환은 직접 재개한다", () => {
  const player = useReelNavigation();
  for (let i = 0; i < 4; i++) {
    player.changeViewMode("grid");
    assert.equal(player.isPlaying.value, false);
    player.selectCut(i);
    assert.equal(player.viewMode.value, "reels");
    assert.equal(player.activeCutIndex.value, i);
    assert.equal(player.isPlaying.value, false);
    press(player, " ");
    assert.equal(player.isPlaying.value, true);
  }
});

test("좌우 이동은 판을 유지하고 양 끝을 순환하며 Enter, Escape, Space로 복귀한다", () => {
  for (const key of ["Enter", "Escape", " "]) {
    const player = useReelNavigation("grid");
    assert.equal(player.isPlaying.value, false);
    press(player, "ArrowLeft");
    assert.equal(player.activeCutIndex.value, 3);
    press(player, "ArrowRight");
    assert.equal(player.activeCutIndex.value, 0);
    press(player, "ArrowRight");
    assert.equal(player.viewMode.value, "grid");
    assert.ok(press(player, key));
    assert.equal(player.activeCutIndex.value, 1);
    assert.equal(player.viewMode.value, "reels");
    assert.equal(player.isPlaying.value, false);
  }
});

test("위아래 이동은 다음 또는 이전 기사로 전달하고 판을 유지한다", () => {
  const player = useReelNavigation("grid");
  const calls = [];
  press(player, "ArrowDown", assert.fail, () => calls.push("next"));
  press(player, "ArrowUp", () => calls.push("previous"));
  assert.deepEqual(calls, ["next", "previous"]);
  assert.equal(player.viewMode.value, "grid");
});

test("글 입력, 모달, 조합 중이거나 다른 단축키로 쓰는 입력을 가로채지 않는다", () => {
  for (const extra of [
    { defaultPrevented: true }, { isComposing: true }, { ctrlKey: true }, { metaKey: true },
    { altKey: true }, { shiftKey: true }, { target: { isContentEditable: true } },
    { target: { closest: s => s.includes("dialog") } }, { target: { closest: s => s.includes("textarea") } },
  ]) {
    assert.equal(readerKey({ key: "ArrowRight", ...extra }, true), undefined);
  }
  const target = { closest: query => query.includes("button") };
  assert.equal(readerKey({ key: "Enter", target }, true), undefined);
  assert.equal(readerKey({ key: " ", target }, true), undefined);
  assert.equal(readerKey({ key: "Escape", target }, true), "openCut");
});

test("검색 결과가 돌아올 때 입력란과 대화상자의 초점을 보존한다", () => {
  for (const tag of ["input", "textarea", "select", "[role=textbox]", "[role=dialog]"]) {
    assert.equal(isReaderInput({ closest: s => s.split(", ").includes(tag) }), true);
  }
  assert.equal(isReaderInput({ isContentEditable: true }), true);
  assert.equal(isReaderInput({ closest: () => null }), false);
});

test("실제 Vue 만화판은 본편 버튼 네 개 중 선택된 한 컷만 탭 순서에 둔다", async t => {
  const vite = await createServer({
    configFile: false, plugins: [vue()], appType: "custom", optimizeDeps: { noDiscovery: true },
    server: { middlewareMode: true, ws: false, hmr: false, watch: null },
  });
  t.after(() => vite.close());
  const { default: stage } = await vite.ssrLoadModule("/src/components/ComicPanelStage.vue");
  const props = {
    cuts: toReelCuts(policy), stylePreset: { displayName: "원본" }, activeCutIndex: 2,
  };
  const render = viewMode => renderToString(createSSRApp(stage, { ...props, viewMode }));
  const grid = await render("grid");
  assert.equal(grid.match(/<button/g)?.length, 4);
  assert.equal(grid.match(/tabindex="0"/g)?.length, 1);
  assert.match(grid, /aria-current="step" aria-label="3컷/);
  assert.deepEqual([...grid.matchAll(/<img src="([^"]+)"/g)].map(m => m[1]), policy.cuts.map(c => c.imageUrl));
  assert.equal(grid.match(/object-contain/g)?.length, 4);
  const reel = await render("reels");
  assert.ok(reel.includes(policy.cuts[2].captionText));
  assert.ok(!reel.includes(policy.cuts[0].captionText));
  assert.equal(reel.match(/<img /g)?.length, 1);
  assert.match(reel, /<img [^>]*object-contain/);
  assert.doesNotMatch(reel, /data-caption/);
  const { default: viewer } = await vite.ssrLoadModule("/src/components/ReelsViewer.vue");
  for (const sample of [policy, globalToon]) {
    const toon = await loadReel(sample.id, async () => Response.json(sample));
    const dialogue = "아주 긴 한글 자막입니다. ".repeat(45);
    toon.cuts[0].primaryDialogue = dialogue;
    toon.cuts[0].secondaryDialogue = "두 번째 화자입니다.";
    const show = attrs => renderToString(createSSRApp(viewer, {
      toon, cuts: toon.cuts, toonIndex: 0, totalToons: 2, activeCutIndex: 0, viewMode: "reels",
      isPlaying: false, autoPlaySeconds: 3.5, isLiked: false, isBookmarked: false,
      commentsCount: 0, stylePreset: props.stylePreset, ...attrs,
    }));
    const cover = await show({ cover: true });
    assert.ok(cover.includes("[1] " + sample.source.publisher));
    const dedicated = await show({ cover: true, toon: { ...toon, thumbnailUrl: "/images/cover.jpg" } });
    assert.ok(dedicated.includes('src="/images/cover.jpg"'));
    const fallback = await show({ cover: true, toon: { ...toon, thumbnailUrl: null } });
    assert.ok(fallback.includes('src="' + toon.cuts[0].imageUrl + '"'));
    const scene = await show({});
    assert.ok(scene.includes(dialogue.trim()) && scene.includes("두 번째 화자입니다."));
    assert.match(scene, /data-caption/);
    const overview = await show({ viewMode: "grid", activeCutIndex: 2 });
    const visibleText = overview.replace(/<[^>]*>/g, "");
    for (const cut of toon.cuts) assert.ok(visibleText.includes(cut.primaryDialogue.trim()));
    assert.match(overview, /aria-current="step" aria-label="3컷/);
    const end = await show({ ending: true });
    for (const text of ["참고문헌", "[1]", sample.source.publisher, sample.source.publishedDate,
      sample.source.license.code, sample.source.adaptation, sample.source.url, 'target="_blank"', 'rel="noopener noreferrer"']) {
      assert.ok(end.includes(text), text);
    }
  }
});

test("표지, 본편 네 컷, 자동 정지, 역방향 이동과 다시 보기", () => {
  const p = useReelNavigation();
  assert.ok(p.cover.value && p.isPlaying.value);
  for (let i = 0; i < 4; i++) {
    p.nextCut();
    assert.equal(p.activeCutIndex.value, i);
    assert.ok(!p.cover.value && !p.ending.value);
  }
  p.nextCut();
  assert.ok(p.ending.value && !p.isPlaying.value);
  press(p, "ArrowRight");
  assert.ok(p.cover.value && !p.isPlaying.value);
  p.showEnding();
  press(p, " ");
  assert.ok(p.cover.value && p.isPlaying.value);
  press(p, "ArrowRight");
  press(p, "ArrowLeft");
  assert.ok(p.cover.value);
  p.showEnding();
  p.previousCut();
  assert.equal(p.activeCutIndex.value, 3);
  assert.ok(!p.ending.value && !p.isPlaying.value);
});

test("모션 감소를 설정한 독자는 새 기사에서도 수동으로 시작한다", () => {
  const p = useReelNavigation("reels", () => true);
  assert.equal(p.isPlaying.value, false);
  p.togglePlay();
  p.nextCut();
  p.resetSlides();
  assert.ok(p.cover.value && !p.isPlaying.value);
});

test("필터가 비거나 한 건이면 기사 이동으로 같은 기사를 다시 열지 않는다", () => {
  for (const count of [0, 1]) {
    for (const delta of [-1, 1]) assert.equal(adjacentArticle(0, delta, count), null);
  }
  assert.equal(adjacentArticle(2, 1, 3), 0);
  assert.equal(adjacentArticle(0, -1, 3), 2);
  const player = useReelNavigation();
  player.showEnding();
  let calls = 0;
  player.navigate({ key: "ArrowRight", preventDefault() {} }, assert.fail, () => calls++, true);
  assert.equal(calls, 1);
  assert.equal(player.ending.value, true);
});

test("휠 임계값과 연속 입력 제한을 적용하고 확대·입력·패널 스크롤은 통과시킨다", () => {
  const step = createWheelStep();
  const move = (timeStamp, deltaY, extra) => step({ timeStamp, deltaY, deltaX: 0, preventDefault() {}, ...extra });
  assert.equal(move(0, 15), 0);
  assert.equal(move(14, 30), 1);
  assert.equal(move(38, 100), 0);
  assert.equal(move(120, 80), 0);
  assert.equal(move(350, 3, { deltaMode: 1 }), 1);
  assert.equal(move(361, -1, { deltaMode: 2 }), -1);
  for (const extra of [{ ctrlKey: true }, { deltaX: 1000 }, { target: { isContentEditable: true } },
    { target: { closest: selector => selector.includes("data-reader-scroll") } }]) {
    assert.equal(move(560, 100, { ...extra, preventDefault: assert.fail }), 0);
  }
});

test("자동 넘김은 재생 중에만 작동하고 출처 뒤에만 6초간 대기한다", () => {
  const active = { viewMode: "reels", isPlaying: true, autoPlaySeconds: 5 };
  assert.equal(playbackDelay(active, true), 5000);
  assert.equal(playbackDelay(active, false), 0);
  for (const props of [{ blocked: true }, { isRemixing: true }, { viewMode: "grid" }, { isPlaying: false }, { ending: true }]) {
    assert.equal(playbackDelay({ ...active, ...props }, true), 0);
  }
  const end = { ...active, ending: true, isPlaying: false, continueAfterEnd: true };
  assert.equal(playbackDelay(end, true), 6000);
  assert.equal(playbackDelay({ ...end, blocked: true }, true), 0);
  assert.equal(playbackDelay({ ...end, continueAfterEnd: false }, true), 0);
});

test("진행바가 멈춘 위치부터 다시 차고 속도를 바꿔도 남은 비율만 재생한다", () => {
  const clock = createPlaybackClock();
  assert.equal(clock.sync("article-3", 3500, 100), 0);
  assert.equal(clock.progress(1850), 0.5);
  assert.equal(clock.sync("article-3", 0, 1850), 0.5);
  assert.equal(clock.progress(7050), 0.5);
  assert.equal(clock.sync("article-3", 3500, 7050), 0.5);
  assert.equal(clock.sync("article-3", 2500, 7925), 0.75);
  assert.ok(clock.progress(8549) < 1);
  assert.equal(clock.progress(8550), 1);
  assert.equal(clock.progress(8650), 1);
  assert.equal(clock.sync("article-4", 2500, 8650), 0);
  assert.equal(clock.sync("new-article-4", 0, 9650), 0);
});

test("홈은 기사 수에 따라 대표·주요·후속 기사를 중복 없이 배치한다", async t => {
  const vite = await createServer({
    configFile: false, plugins: [vue()], appType: "custom", optimizeDeps: { noDiscovery: true },
    server: { middlewareMode: true, ws: false, hmr: false, watch: null },
  });
  t.after(() => vite.close());
  const { default: home } = await vite.ssrLoadModule("/src/components/HomeFeedView.vue");
  const sample = await loadReel(policy.id, async () => Response.json(policy));
  for (const count of [0, 1, 2, 3, 5]) {
    const toons = Array.from({ length: count }, (_, i) => ({ ...sample, id: String(i + 1), title: "기사" + i }));
    const html = await renderToString(createSSRApp(home, { toons, categories: [], category: "ALL" }));
    assert.equal(html.match(/<article\b/g)?.length ?? 0, count);
    for (const toon of toons) assert.equal(html.split(toon.title + " 읽기").length, 2);
    if (count === 0) assert.match(html, /조건에 맞는 기사가 없어요/);
    if (count >= 3) {
      assert.equal(html.match(/class="lead"/g)?.length, 1);
      assert.equal(html.match(/class="feature"/g)?.length, 2);
      assert.equal(html.match(/class="digest"/g)?.length ?? 0, count - 3);
    }
  }
});
