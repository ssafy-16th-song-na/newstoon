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

export function useReelNavigation(initialMode) {
  const activeCutIndex = ref(0);
  const ending = ref(false);
  const viewMode = ref(initialMode === "grid" ? "grid" : "reels");
  const isPlaying = ref(viewMode.value === "reels");

  function changeViewMode(mode) {
    ending.value = false;
    if (mode === "grid") isPlaying.value = false;
    viewMode.value = mode;
  }

  function selectCut(index) {
    if (!Number.isInteger(index) || index < 0 || index > 3) return;
    ending.value = false;
    activeCutIndex.value = index;
    // Manual selection from the overview stays still until the reader resumes.
    if (viewMode.value === "grid") changeViewMode("reels");
  }

  function showEnding() {
    changeViewMode("reels");
    activeCutIndex.value = 3;
    ending.value = true;
  }

  function nextCut() {
    if (viewMode.value === "reels" && !ending.value && activeCutIndex.value === 3) {
      showEnding();
    } else {
      activeCutIndex.value = adjacentCut(activeCutIndex.value, 1);
      ending.value = false;
    }
  }

  function navigate(event, previousArticle, nextArticle) {
    const action = readerKey(event, viewMode.value === "grid");
    if (!action) return;
    event.preventDefault();
    switch (action) {
      case "previousArticle": return previousArticle();
      case "nextArticle": return nextArticle();
      case "previousCut":
        if (ending.value) ending.value = false;
        else activeCutIndex.value = adjacentCut(activeCutIndex.value, -1);
        break;
      case "nextCut": nextCut(); break;
      case "openCut": selectCut(activeCutIndex.value); break;
      case "play": isPlaying.value = !isPlaying.value; break;
    }
  }

  return { activeCutIndex, viewMode, isPlaying, changeViewMode, selectCut, navigate, ending, showEnding, nextCut };
}
