import assert from "node:assert/strict";
import test from "node:test";
import { createSSRApp } from "vue";
import { renderToString } from "vue/server-renderer";
import { readingPreferences } from "../src/readerSettings.js";
import { vueFixture } from "./vueFixture.js";

test("이전 화풍과 손상된 읽기 설정을 복원하고 계정 정보는 설정에서 제외한다", () => {
  const defaults = {
    preferredStyle: "ORIGINAL", styleVersion: 2, autoPlaySeconds: 3.5, defaultViewMode: "reels", bubbles: true,
  };
  assert.deepEqual(readingPreferences(null), defaults);
  assert.deepEqual(readingPreferences({
    preferredStyle: "EDITORIAL", nickname: "독자", autoPlaySeconds: -1, defaultViewMode: "other",
  }), defaults);
  assert.deepEqual(readingPreferences({ preferredStyle: "CUSTOM" }), defaults);
  const saved = { ...defaults, preferredStyle: "EDITORIAL", autoPlaySeconds: 5, defaultViewMode: "grid", bubbles: false };
  assert.deepEqual(readingPreferences(saved), saved);
});

test("일반 실행에는 예시 기사, 댓글, 알림이 없다", async t => {
  const vite = await vueFixture(t);
  const samples = await vite.ssrLoadModule("/src/readerDemo.js");
  assert.equal(samples.demo, false);
  assert.deepEqual(samples.INITIAL_TOONS, []);
  assert.deepEqual(samples.INITIAL_COMMENTS, {});
  assert.deepEqual(samples.INITIAL_NOTIFICATIONS, []);
});

test("시연 모드의 모든 컷이 개발용 이미지에 연결된다", async t => {
  const vite = await vueFixture(t, true);
  const samples = await vite.ssrLoadModule("/src/readerDemo.js");
  assert.equal(samples.demo, true);
  assert.ok(samples.INITIAL_TOONS.length);
  for (const article of samples.INITIAL_TOONS) {
    assert.equal(article.cuts.length, 4);
    for (const cut of article.cuts) assert.match(cut.imageUrl, /^\/mocks\/images\/[a-z0-9-]+\.svg(?:\?no-inline)?$/);
  }
});

test("내 활동은 저장함 오류가 나도 좋아요와 댓글을 따로 보여준다", async t => {
  const vite = await vueFixture(t);
  const { default: activity } = await vite.ssrLoadModule("/src/components/profile/ProfileActivity.vue");
  const html = await renderToString(createSSRApp(activity, {
    bookmarkStatus: "error", bookmarkedToons: [],
    likedToons: [{ id: "1", title: "좋아요 예시" }],
    myComments: [{ id: "2", toonId: "1", content: "댓글 예시" }],
  }));
  for (const phrase of ["다시 시도", "좋아요 예시", "댓글 예시"]) assert.ok(html.includes(phrase));
});
