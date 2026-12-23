import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";

// #65 시연 묶음에서 실행한다. 네 JPEG를 컷 순서대로 연결한 SHA-256이다.
const expected = {
  "policy/market/EDITORIAL": "e1bd33f91652c545d1b43baf78b863e57b5f418ebfd1de9465cc68d13019e382",
  "policy/market/SITCOM_2D": "3178fe4682bb297fb0758489b108aba3012b152ebe782ea68f3c455d5e92e4fb",
  "policy/market/RETRO_COMIC": "671fa29c3e6fb85556d8436381025b78dac202675745b9eb71cbb16e4ae0cbf1",
  "policy/farm/EDITORIAL": "9a63fbc89e873316c64e99239d41150bcc64fd479767995486826c52eb3e4e55",
  "policy/farm/SITCOM_2D": "fe5d7d7e10a6090fa3d93854d5f14f131bfb1fc8e84998a8ba1413ad10def76e",
  "policy/farm/RETRO_COMIC": "d0be40c70dc2a37f2b60654fe6045cd8f701a81d2491209adf2f8c6a0ca0d6ab",
  "global-voices/rajab/SITCOM_2D": "c265eb5ddf8e12ecf0e3022944ade9ea5c97b90eec17bf3d204e61aad6b3e2dc",
  "global-voices/rajab/RETRO_COMIC": "e602f271d404eb8e4fb2246222a8d5307e59c4d993d58bb8ee3a44edf823a4ca",
  "global-voices/rajab/PASTEL_CUTE": "21329c69bdfcae113efb8bb63226ad74904ebc3e79917adab838fad9b2c60e53",
};
const read = path => JSON.parse(readFileSync(path, "utf8"));
const panel = order => "0" + order + ".jpg";
const sets = new Map();
const role = (doc, id) => id === null ? null : doc.request.characters.find(c => c.characterId === id).role;
for (const [name, digest] of Object.entries(expected)) {
  const folder = name.slice(0, name.lastIndexOf("/"));
  const dir = "variants/" + name + "/";
  const base = read("seed/" + folder + "/storyboard.json");
  const board = read(dir + "storyboard.json");
  const key = board.request.style.styleKey;
  assert.equal(name, folder + "/" + key);
  assert.notEqual(key, base.request.style.styleKey);
  assert.deepEqual(board.request.article, base.request.article, name);
  assert.deepEqual(read(dir + "variant.json"), { generationSource: "PREGENERATED", promptVersion: "v2" });
  const hash = createHash("sha256");
  assert.equal(board.storyboard.cuts.length, 4);
  for (const [i, cut] of board.storyboard.cuts.entries()) {
    const original = base.storyboard.cuts[i];
    assert.equal(cut.cutOrder, i + 1);
    assert.equal(cut.beat, original.beat);
    assert.deepEqual(cut.evidenceIds, original.evidenceIds);
    const { speakerId, ...dialogue } = original.overlay;
    const { speakerId: nextSpeaker, ...actual } = cut.overlay;
    assert.deepEqual(actual, dialogue, name);
    assert.equal(role(board, nextSpeaker), role(base, speakerId));
    hash.update(readFileSync(dir + panel(i + 1)));
  }
  assert.equal(hash.digest("hex"), digest, name);
  const url = board.request.article.url;
  if (!sets.has(url)) sets.set(url, new Map());
  sets.get(url).set(key, { dir, board });
}
assert.equal(sets.size, 3);
for (const styles of sets.values()) assert.equal(styles.size, 3);
if (process.argv[2] === "--paths") {
  for (const name of Object.keys(expected)) console.log("variants/" + name);
  process.exit(0);
}

const port = Number(process.argv[2] ?? 8000);
assert.ok(Number.isInteger(port) && port > 0 && port < 65536);
async function get(path, status = 200) {
  assert.ok(path.startsWith("/"));
  const res = await fetch("http://127.0.0.1:" + port + path, { redirect: "error" });
  assert.equal(res.status, status, path);
  return res;
}

const catalog = await (await get("/api/styles")).json();
assert.equal(catalog.localConfigured, false);
assert.equal(catalog.promptVersion, "v2");
assert.deepEqual(catalog.styles.map(s => s.styleKey).sort(),
  ["DOOLY_DOUNER", "EDITORIAL", "HAND_DRAWN", "PASTEL_CUTE", "RETRO_COMIC", "SITCOM_2D", "TORI_CLAY", "YELLOW_SITCOM"]);
assert.deepEqual(catalog.defaultCharacterIds.HAND_DRAWN, ["DOYUN", "SEOYUN"]);
assert.deepEqual(catalog.defaultCharacterIds.YELLOW_SITCOM, ["JUN", "RUBY"]);
assert.deepEqual(catalog.defaultCharacterIds.TORI_CLAY, ["TORI", "GOMI"]);
assert.deepEqual(catalog.defaultCharacterIds.DOOLY_DOUNER, ["DOUNER", "DOOLY"]);
const feed = await (await get("/api/toons?size=50")).json();
assert.equal(feed.totalElements, 20);
assert.equal(feed.items.length, 20);
assert.equal(new Set(feed.items.map(item => item.id)).size, 20);
const ids = new Set();
for (const { id } of feed.items) {
  const path = "/api/toons/" + id;
  const article = await (await get(path)).json();
  const styles = sets.get(article.source.url);
  for (const style of catalog.styles) {
    const key = style.styleKey;
    const entry = styles?.get(key);
    const res = await get(path + "/variants?styleKey=" + key, entry ? 200 : 409);
    if (!entry) {
      assert.equal((await res.json()).code, "VARIANT_UNAVAILABLE");
      continue;
    }
    const { dir, board } = entry;
    const view = await res.json();
    assert.ok(!ids.has(view.variantId), dir);
    assert.equal(view.toonId, id);
    assert.equal(view.promptVersion, catalog.promptVersion);
    assert.equal(view.sourceRevision, board.request.article.sourceRevision);
    assert.equal(view.cached, true);
    assert.equal(view.generationSource, "PREGENERATED");
    assert.equal(view.styleKey, key);
    assert.deepEqual(board.request.style, style);
    assert.deepEqual(view.characterIds, catalog.defaultCharacterIds[key]);
    assert.deepEqual(board.request.characters, view.characterIds.map(cid =>
      catalog.characters.find(c => c.characterId === cid)));
    assert.equal(view.cuts.length, 4);
    for (const [i, cut] of view.cuts.entries()) {
      const file = panel(i + 1);
      assert.equal(cut.cutOrder, i + 1);
      assert.equal(cut.beat, article.cuts[i].beat);
      assert.equal(cut.captionText, article.cuts[i].captionText);
      assert.equal(cut.altText, board.storyboard.cuts[i].action);
      assert.equal(cut.imageUrl, "/images/variants/" + view.variantId + "/" + file);
      const image = await get(cut.imageUrl);
      assert.equal(image.headers.get("content-type"), "image/jpeg");
      assert.ok(Buffer.from(await image.arrayBuffer()).equals(readFileSync(dir + file)), dir + file);
    }
    ids.add(view.variantId);
    console.log(path, key, view.variantId);
  }
  sets.delete(article.source.url);
}
assert.equal(sets.size, 0);
assert.equal(ids.size, 9);
console.log("원본 20편 · 지원 기사 3편 · 추가 화풍 9세트 · JPEG 36장 확인");
