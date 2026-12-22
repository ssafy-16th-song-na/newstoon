import { ref } from "vue";

export function adjacentCut(index, delta) {
  return (index + delta + 4) % 4;
}

export function isReaderInput(target) {
  return Boolean(target?.isContentEditable ||
    target?.closest?.("input, textarea, select, [role=textbox], [role=dialog], dialog"));
}

// Native controls keep their own Enter and Space behavior, including the four cut buttons.
export function readerKey(event, inGrid) {
  const { target, key } = event;
  if (event.defaultPrevented || event.isComposing || event.altKey || event.metaKey ||
      event.ctrlKey || event.shiftKey || isReaderInput(target)) return;
  if (key === "ArrowLeft") return "previousCut";
  if (key === "ArrowRight") return "nextCut";
  if (key === "ArrowUp") return "previousArticle";
  if (key === "ArrowDown") return "nextArticle";
  if (inGrid && key === "Escape") return "openCut";
  if (target?.closest?.("button, a, [role=button], [role=tab]") || event.repeat) return;
  if (inGrid && (key === "Enter" || key === " ")) return "openCut";
  if (key === " ") return "play";
}

export function motionReduced() {
  return Boolean(globalThis.matchMedia?.("(prefers-reduced-motion: reduce)").matches);
}

export function useReelNavigation(initialMode, reduced = motionReduced) {
  const activeCutIndex = ref(0);
  const ending = ref(false);
  const viewMode = ref(initialMode === "grid" ? "grid" : "reels");
  const cover = ref(viewMode.value === "reels");
  const isPlaying = ref(cover.value && !reduced());

  // Entering the reader uses the saved mode. Stepping to another article keeps the current mode.
  function resetSlides(mode = viewMode.value) {
    viewMode.value = mode === "grid" ? "grid" : "reels";
    cover.value = viewMode.value === "reels";
    activeCutIndex.value = 0;
    ending.value = false;
    isPlaying.value = cover.value && !reduced();
  }

  function togglePlay() {
    if (ending.value) {
      resetSlides();
      isPlaying.value = true;
    } else isPlaying.value = !isPlaying.value;
  }

  function changeViewMode(mode) {
    ending.value = false;
    if (mode === "grid") {
      cover.value = false;
      isPlaying.value = false;
    }
    viewMode.value = mode;
  }

  function selectCut(index) {
    if (!Number.isInteger(index) || index < 0 || index > 3) return;
    ending.value = false;
    cover.value = false;
    activeCutIndex.value = index;
    // Manual selection from the overview stays still until the reader resumes.
    if (viewMode.value === "grid") changeViewMode("reels");
  }

  function showEnding() {
    changeViewMode("reels");
    activeCutIndex.value = 3;
    cover.value = false;
    ending.value = true;
    isPlaying.value = false;
  }

  function nextCut() {
    if (ending.value) {
      resetSlides();
      isPlaying.value = false;
      return;
    }
    if (cover.value) return selectCut(0);
    if (viewMode.value === "reels" && activeCutIndex.value === 3) return showEnding();
    activeCutIndex.value = adjacentCut(activeCutIndex.value, 1);
  }

  function previousCut() {
    if (ending.value) return selectCut(3);
    if (viewMode.value === "reels" && activeCutIndex.value === 0) cover.value = true;
    else activeCutIndex.value = adjacentCut(activeCutIndex.value, -1);
  }

  function navigate(event, previousArticle, nextArticle, crossArticles = false) {
    const action = readerKey(event, viewMode.value === "grid");
    if (!action) return;
    event.preventDefault();
    switch (action) {
      case "previousArticle": return previousArticle();
      case "nextArticle": return nextArticle();
      case "previousCut": return crossArticles && cover.value ? previousArticle() : previousCut();
      case "nextCut": return crossArticles && ending.value ? nextArticle() : nextCut();
      case "openCut": selectCut(activeCutIndex.value); break;
      case "play": togglePlay(); break;
    }
  }

  return { cover, resetSlides, previousCut, togglePlay, activeCutIndex, viewMode, isPlaying, changeViewMode, selectCut, navigate, ending, showEnding, nextCut };
}

export function adjacentArticle(index, delta, count) {
  if (count < 2) return null;
  return (index + delta + count) % count;
}

// Touchpads emit many increasingly small events after a single wheel gesture.
export function createWheelStep() {
  let last = -Infinity;
  let total = 0;
  let moved = false;
  return event => {
    const { deltaY, deltaX, deltaMode, timeStamp } = event;
    if (event.defaultPrevented || event.ctrlKey || event.metaKey || event.altKey ||
        !deltaY || Math.abs(deltaX) > Math.abs(deltaY) || isReaderInput(event.target) ||
        event.target?.closest?.("[data-reader-scroll]")) return 0;
    event.preventDefault();
    if (timeStamp - last > 180 || Math.sign(total) !== Math.sign(deltaY)) {
      total = 0;
      moved = false;
    }
    last = timeStamp;
    total += deltaY * (deltaMode === 1 ? 18 : deltaMode === 2 ? 600 : 1);
    if (moved || Math.abs(total) < 44) return 0;
    moved = true;
    return Math.sign(total);
  };
}

export const playbackSpeeds = [2.5, 3.5, 5];

export function playbackSeconds(value) {
  return playbackSpeeds.includes(value) ? value : 3.5;
}

export function playbackDelay({ blocked, isPlaying, isRemixing, viewMode, ending, continueAfterEnd, autoPlaySeconds }, visible) {
  if (!visible || blocked || isRemixing || viewMode !== "reels") return 0;
  if (ending) return continueAfterEnd ? 6000 : 0;
  if (!isPlaying) return 0;
  return playbackSeconds(autoPlaySeconds) * 1000;
}

// The active bar and automatic advance share the same elapsed time. A zero
// duration freezes the current fraction, even while a panel or another tab is open.
export function createPlaybackClock() {
  let scene;
  let fraction = 0;
  let startedAt = 0;
  let duration = 0;
  function progress(now) {
    return duration ? Math.min(1, fraction + (now - startedAt) / duration) : fraction;
  }
  function sync(key, ms, now) {
    fraction = key === scene ? progress(now) : 0;
    scene = key;
    startedAt = now;
    duration = ms;
    return fraction;
  }
  return { sync, progress };
}
