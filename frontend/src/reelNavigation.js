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

  function resetSlides() {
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

  function navigate(event, previousArticle, nextArticle) {
    const action = readerKey(event, viewMode.value === "grid");
    if (!action) return;
    event.preventDefault();
    switch (action) {
      case "previousArticle": return previousArticle();
      case "nextArticle": return nextArticle();
      case "previousCut": previousCut(); break;
      case "nextCut": nextCut(); break;
      case "openCut": selectCut(activeCutIndex.value); break;
      case "play": togglePlay(); break;
    }
  }

  return { cover, resetSlides, previousCut, togglePlay, activeCutIndex, viewMode, isPlaying, changeViewMode, selectCut, navigate, ending, showEnding, nextCut };
}
