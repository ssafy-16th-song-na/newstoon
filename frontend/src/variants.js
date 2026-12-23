import { reactive } from "vue";
import { publicId } from "./readerChat.js";

// Keep display names independent of the API keys and the original article's artwork.
export const originalStyle = "ORIGINAL";
export const styleChoices = [
  { key: originalStyle, displayName: "오리지널", subtitle: "기사의 기본 그림" },
  { key: "EDITORIAL", displayName: "잉크 웹툰", subtitle: "섬세한 펜 선과 채색" },
  { key: "PASTEL_CUTE", displayName: "포근한 파스텔", subtitle: "부드러운 색감과 질감" },
  { key: "SITCOM_2D", displayName: "컬러 카툰", subtitle: "선명한 색과 굵은 선" },
  { key: "RETRO_COMIC", displayName: "레트로 만화", subtitle: "옛 신문 만화의 질감" },
  { key: "TORI_CLAY", displayName: "3D 클레이", subtitle: "말랑한 점토와 부드러운 빛" },
  { key: "DOOLY_DOUNER", displayName: "낙서 만화", subtitle: "삐뚤빼뚤한 선과 능청스러운 표정" },
  { key: "HAND_DRAWN", displayName: "손그림 웹툰", subtitle: "섬세한 펜선과 따뜻한 수채 채색" },
  { key: "YELLOW_SITCOM", displayName: "심슨풍 시트콤", subtitle: "노란 피부와 과장된 표정" },
];
export const labels = Object.fromEntries(styleChoices.map(({ key, displayName }) => [key, displayName]));
labels.CUSTOM = "직접 입력";

export function checkPrompt(raw, max) {
  const normalized = raw.normalize("NFC");
  const value = normalized.trim().replace(/ +/g, " ");
  const length = [...value].length;
  let error = "";
  if (raw.length > 512 || length > max) error = max + "자 이내로 줄여 주세요.";
  else if (!/^[\p{L}\p{N} ,·-]*$/u.test(normalized) || !/[\p{L}\p{Nd}]/u.test(value)) {
    error = "글자나 숫자를 넣어 주세요. 기호는 쉼표, 가운뎃점, 붙임표만 쓸 수 있어요.";
  }
  return { value, length, error };
}

const beats = ["SETUP", "DEVELOPMENT", "TURN", "RESOLUTION"];

function validate(view, status, selection) {
  const { id, key, ids, version } = selection;
  const uuid = view?.variantId;
  if (typeof uuid !== "string" || !/^[a-f\d]{8}-(?:[a-f\d]{4}-){3}[a-f\d]{12}$/.test(uuid) ||
      view.toonId !== id || view.styleKey !== key || view.promptVersion !== version ||
      !Array.isArray(view.characterIds) || view.characterIds.length !== ids.length ||
      !ids.every((v, i) => v === view.characterIds[i]) ||
      !["PREGENERATED", "LOCAL"].includes(view.generationSource) ||
      (key === "CUSTOM" && view.generationSource !== "LOCAL") ||
      (status === 201 && view.generationSource !== "LOCAL") ||
      view.cached !== (status === 200) ||
      !Array.isArray(view.cuts) || view.cuts.length !== 4 ||
      !view.cuts.every((cut, i) =>
        cut?.cutOrder === i + 1 && cut.beat === beats[i] &&
        cut.imageUrl === "/images/variants/" + uuid + "/0" + (i + 1) + ".jpg" &&
        [cut.altText, cut.captionText].every(text => typeof text === "string" && text.trim()))) {
    throw new Error("Invalid variant");
  }
  return view;
}

async function decodeJpeg(url) {
  const image = new Image();
  image.src = url;
  await image.decode();
  if (image.naturalWidth !== 1080 || image.naturalHeight !== 1920) throw new Error("Invalid size");
}

function release(active) {
  active?.cuts.forEach(cut => URL.revokeObjectURL(cut.imageUrl));
}

function initial() {
  return {
    id: null, signedIn: false, catalog: null, loading: false, availability: {}, previews: {},
    characterIds: [], draft: "", active: null, pending: "", error: "", retry: "",
  };
}

export function createVariants({ login, expired, request = fetch, decode = decodeJpeg }) {
  const state = reactive(initial());
  let token = null;
  let lookup;
  let change;

  function clearError() {
    state.error = "";
    state.retry = "";
  }

  function original() {
    change?.abort();
    state.pending = "";
    clearError();
    release(state.active);
    state.active = null;
  }

  function context(id, nextToken) {
    id = publicId(id) ? id : null;
    if (id === state.id && token === nextToken) return;
    // A guest may finish signing in with the same dialog open. Never replay a POST.
    if (id !== state.id || (token && state.active?.styleKey === "CUSTOM")) {
      lookup?.controller.abort();
      original();
      Object.assign(state, initial(), { id });
    } else if (token) {
      // Keep a public version visible if authentication expires during generation.
      change?.abort();
      state.pending = "";
      state.draft = "";
      clearError();
    }
    token = nextToken;
    state.signedIn = Boolean(token);
  }

  function selection(key) {
    const { id, characterIds, catalog } = state;
    const ids = characterIds.length ? [...characterIds] : catalog.defaultCharacterIds[key];
    const query = new URLSearchParams({ styleKey: key });
    const body = { styleKey: key };
    if (characterIds.length) {
      ids.forEach(value => query.append("characterIds", value));
      body.characterIds = ids;
    }
    return { id, key, ids, version: catalog.promptVersion, query, body };
  }

  async function fetchView(choice, signal, post) {
    const path = "/api/toons/" + choice.id + "/variants";
    const response = await request(post ? path : path + "?" + choice.query, {
      signal, redirect: "error", cache: "no-store",
      ...(post && {
        method: "POST", body: JSON.stringify(choice.body),
        headers: { Authorization: "Bearer " + token, "Content-Type": "application/json" },
      }),
    });
    if (response.status !== 200 && !(post && response.status === 201)) throw response;
    return validate(await response.json(), response.status, choice);
  }

  async function open(refresh = false) {
    if (!state.id || state.pending) return;
    // The picker and saved preference can request the same catalog on article change.
    if (!refresh && state.loading) return lookup.done;
    if (!refresh && state.catalog) return;
    return lookupStyles(refresh);
  }

  function lookupStyles(refresh) {
    lookup?.controller.abort();
    const controller = new AbortController();
    const done = loadStyles(refresh, controller.signal);
    lookup = { controller, done };
    return done;
  }

  async function loadStyles(refresh, signal) {
    state.loading = true;
    state.availability = {};
    state.previews = {};
    clearError();
    try {
      if (!state.catalog || refresh) {
        const response = await request("/api/styles", { signal, cache: "no-store" });
        if (!response.ok) throw response;
        const catalog = await response.json();
        if (signal.aborted) return;
        if (!Array.isArray(catalog.styles) || !catalog.styles.length ||
            !Array.isArray(catalog.characters) || !catalog.characters.length ||
            !Number.isInteger(catalog.customMaxLength) || !Number.isInteger(catalog.dailyCustomLimit) ||
            !catalog.styles.every(s => s.styleKey !== "CUSTOM" && s.styleKey !== originalStyle && Object.hasOwn(labels, s.styleKey)) ||
            ![...catalog.styles.map(s => s.styleKey), "CUSTOM"].every(key =>
              Array.isArray(catalog.defaultCharacterIds?.[key]) && catalog.defaultCharacterIds[key].length) ||
            typeof catalog.localConfigured !== "boolean" || !catalog.promptVersion) throw new Error();
        state.catalog = catalog;
      }
      await Promise.all(state.catalog.styles.map(async ({ styleKey: key }) => {
        let status;
        try {
          const view = await fetchView(selection(key), signal, false);
          if (!signal.aborted) state.previews[key] = view.cuts[0].imageUrl;
          status = "ready";
        } catch (error) {
          status = error.status === 409 ? (state.catalog.localConfigured ? "request" : "unavailable") : "error";
        }
        if (!signal.aborted) state.availability[key] = status;
      }));
      if (!signal.aborted && Object.values(state.availability).includes("error")) {
        state.error = "일부 화풍을 확인하지 못했어요. 다시 확인해 주세요.";
      }
    } catch {
      if (!signal.aborted) {
        state.catalog = null;
        state.error = "화풍 목록을 불러오지 못했어요.";
      }
    } finally {
      if (!signal.aborted) state.loading = false;
    }
  }

  function select(id) {
    if (!state.catalog || state.pending) return;
    if (id && !state.catalog.characters.some(c => c.characterId === id)) return;
    const ids = state.characterIds;
    state.characterIds = !id ? [] : ids.includes(id) ? ids.filter(v => v !== id) : [...ids, id];
    return lookupStyles(false);
  }

  async function loadCuts(view, signal) {
    // Only validated, same-origin image paths can receive a reader credential.
    const headers = view.styleKey === "CUSTOM" ? { Authorization: "Bearer " + token } : {};
    const blobs = await Promise.all(view.cuts.map(async cut => {
      const response = await request(cut.imageUrl, { signal, headers, redirect: "error", cache: "no-store" });
      if (response.status !== 200) throw response;
      const blob = await response.blob();
      if (blob.type !== "image/jpeg" || !blob.size || blob.size > 1572864) throw new Error();
      return blob;
    }));
    signal.throwIfAborted();
    const cuts = [];
    try {
      for (const [i, cut] of view.cuts.entries()) {
        cuts.push({
          ...cut, imageUrl: URL.createObjectURL(blobs[i]),
          sceneBanner: cut.altText, primaryDialogue: cut.captionText, speakerName: cut.speakerName ?? "",
        });
      }
      await Promise.all(cuts.map(cut => decode(cut.imageUrl)));
      signal.throwIfAborted();
      return cuts;
    } catch (error) {
      release({ cuts });
      throw error;
    }
  }

  async function apply(key) {
    if (!state.catalog || state.loading || state.pending) return;
    const custom = key === "CUSTOM";
    const status = state.availability[key];
    if (!custom && !["ready", "request", "retry"].includes(status)) return;
    clearError();
    const post = custom || status === "request";
    const choice = selection(key);
    if (custom) {
      const { value, error } = checkPrompt(state.draft, state.catalog.customMaxLength);
      if (error) {
        state.error = error;
        return;
      }
      choice.body.customPrompt = value;
    }
    if (post && !token) return login();

    change = new AbortController();
    const { signal } = change;
    state.pending = key;
    let received = false;
    try {
      const view = await fetchView(choice, signal, post);
      if (signal.aborted) return;
      received = true;
      const cuts = await loadCuts(view, signal);
      if (signal.aborted) return release({ cuts });
      if (!custom) {
        state.availability[key] = "ready";
        state.previews[key] = view.cuts[0].imageUrl;
      }
      const previous = state.active;
      state.active = { ...view, styleLabel: labels[key], cuts };
      release(previous);
    } catch (error) {
      if (signal.aborted) return;
      if (error.status === 401 && post) {
        expired();
      } else if (error.status === 409) {
        if (!custom) state.availability[key] = "unavailable";
        state.error = "이 화풍은 지금 이용할 수 없어요. 준비된 화풍이나 원본을 선택해 주세요.";
      } else if (error.status === 429) {
        state.error = "오늘 생성 한도를 다 썼어요. 저장된 버전은 계속 볼 수 있어요.";
      } else if (error.status === 400) {
        state.error = "화풍과 입력한 문구를 확인해 주세요.";
      } else {
        // A complete response with broken images must not be advertised as ready.
        if (!custom && (received || !post)) state.availability[key] = "retry";
        state.error = "네 컷을 불러오지 못했어요. 보던 화면을 유지했습니다.";
        state.retry = key;
      }
    } finally {
      if (!signal.aborted) state.pending = "";
    }
  }

  return {
    state, context, open, apply, select, original, clearError, dispose: () => context(null, null),
    availableStyles() {
      if (!state.catalog || state.loading) return [];
      return state.catalog.styles.filter(({ styleKey }) =>
        ["ready", "request"].includes(state.availability[styleKey]));
    },
  };
}
