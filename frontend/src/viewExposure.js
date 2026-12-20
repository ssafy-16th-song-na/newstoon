import { onMounted, onUnmounted, ref, watchPostEffect } from "vue";

// Observe only the displayed stage, never preloaded cards, covers or hidden panels.
export function observePart(element, report, Observer = IntersectionObserver) {
  let active = true;
  const image = element.tagName === "IMG";
  const loaded = () => !image || (element.complete && element.naturalWidth > 0);
  const observer = new Observer(entries => {
    const entry = entries.at(-1);
    if (!active || !element.isConnected || !loaded() || element.ownerDocument.visibilityState !== "visible") return;
    if (!entry.isIntersecting || entry.intersectionRatio < 0.5 ||
        !entry.intersectionRect.width || !entry.intersectionRect.height) return;
    stop();
    report();
  }, { threshold: [0, 0.5] });
  function start() {
    if (active && loaded()) observer.observe(element);
  }
  function stop() {
    active = false;
    observer.disconnect();
    if (image) element.removeEventListener("load", start);
  }
  // An unloaded image may have zero height but an intersection ratio of 1.
  if (loaded()) start();
  else element.addEventListener("load", start);
  return stop;
}

export function useViewExposure(stage, current) {
  const foreground = ref(false);
  const sync = () => { foreground.value = document.visibilityState === "visible"; };
  onMounted(() => {
    sync();
    document.addEventListener("visibilitychange", sync);
  });
  onUnmounted(() => document.removeEventListener("visibilitychange", sync));

  watchPostEffect(onCleanup => {
    if (!foreground.value || !stage.value || typeof IntersectionObserver === "undefined") return;
    const { events, id, cuts, ending } = current();
    if (!events || !id) return;
    const stops = [];
    if (ending) {
      const source = stage.value.querySelector("[data-view-end]");
      if (source) stops.push(observePart(source, () => events.show(id, "end")));
    } else {
      for (const img of stage.value.querySelectorAll("img")) {
        const cut = cuts.find(item => item.imageUrl === img.getAttribute("src"));
        if (cut) stops.push(observePart(img, () => events.show(id, cut.cutOrder)));
      }
    }
    onCleanup(() => stops.forEach(stop => stop()));
  });
  return foreground;
}
