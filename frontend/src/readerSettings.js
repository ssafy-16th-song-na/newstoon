import { ref, watch } from "vue";
import { originalStyle, styleChoices } from "./variants.js";
import { playbackSeconds } from "./reelNavigation.js";

const themeKey = "newstoon_editorial_theme_v2";
const settingsKey = "newstoon_settings_v1";
const votesKey = "newstoon_votes_v1";

function read(key) {
  try {
    return JSON.parse(window.localStorage.getItem(key));
  } catch {
    return null;
  }
}

function save(key, value) {
  try {
    window.localStorage.setItem(key, JSON.stringify(value));
  } catch {
    // Storage may be blocked or full. Keep the current tab usable.
  }
}

export function readingPreferences(saved) {
  const preferred = saved?.preferredStyle;
  // Before v2, EDITORIAL meant the original artwork.
  const available = styleChoices.some(style => style.key === preferred);
  return {
    styleVersion: 2,
    preferredStyle: available && (saved.styleVersion || preferred !== "EDITORIAL") ? preferred : originalStyle,
    autoPlaySeconds: playbackSeconds(saved?.autoPlaySeconds),
    defaultViewMode: saved?.defaultViewMode === "grid" ? "grid" : "reels",
    bubbles: saved?.bubbles !== false,
  };
}

export function useReaderSettings() {
  const isDark = ref(read(themeKey) === "dark");
  const settings = ref(readingPreferences(read(settingsKey)));
  const pollVotes = ref(read(votesKey) ?? {});

  watch(isDark, dark => {
    document.documentElement.classList.toggle("dark", dark);
    save(themeKey, dark ? "dark" : "light");
  }, { immediate: true });
  watch(settings, value => save(settingsKey, value));
  watch(pollVotes, value => save(votesKey, value));
  return { isDark, settings, pollVotes };
}
