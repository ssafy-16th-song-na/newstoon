import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import { adminApi } from "./api.js";

export function adminRoute(path) {
  const match = /^\/admin(?:\/(batch|stats|usage|members|notices)(?:\/([1-9]\d{0,18}))?)?\/?$/.exec(path);
  if (!match || (match[2] && match[1] !== "batch")) return null;
  return { tab: match[1] ?? "batch", id: match[2] ?? null };
}

export function useAdminRoute(section, modal, openLogin, toast) {
  const adminEmail = ref(null);
  const isAdminAuthenticated = computed(() => Boolean(adminEmail.value));
  const route = ref(adminRoute(location.pathname));
  const failedBatchesCount = ref(0);
  let version = 0;

  function navigateAdmin(tab, id = null) {
    const path = "/admin/" + tab + (id ? "/" + id : "");
    if (path !== location.pathname) history.pushState(null, "", path);
    route.value = adminRoute(path);
    section.value = "admin";
  }

  function enterAdmin() {
    if (section.value === "admin") return navigateAdmin("batch", route.value?.id);
    history.pushState(null, "", "/admin/batch");
    restore();
  }

  function leave() {
    version++;
    if (route.value) history.pushState(null, "", "/");
    route.value = null;
  }

  watch(section, (next, previous) => {
    if (previous === "admin" && next !== "admin") leave();
  }, { flush: "sync" });

  function requireAdmin() {
    version++;
    adminEmail.value = null;
    failedBatchesCount.value = 0;
    openLogin("admin");
  }

  async function restore() {
    const request = ++version;
    route.value = adminRoute(location.pathname);
    if (!route.value) {
      if (section.value === "admin") {
        modal.value = false;
        section.value = "reels";
      }
      return;
    }
    adminEmail.value = null;
    section.value = "admin";
    try {
      const data = await adminApi("/api/admin/verify");
      if (request !== version) return;
      if (!data.authenticated || !data.adminEmail) return requireAdmin();
      adminEmail.value = data.adminEmail;
    } catch (error) {
      if (request !== version) return;
      requireAdmin();
      if (error.status !== 401) toast(error.message);
    }
  }

  function handleAdminAuthenticated({ adminEmail: email }) {
    version++;
    adminEmail.value = email;
    modal.value = false;
    if (!route.value) navigateAdmin("batch");
    else section.value = "admin";
  }

  async function handleAdminLogout() {
    try {
      await adminApi("/api/admin/auth/logout", {});
      adminEmail.value = null;
      failedBatchesCount.value = 0;
      section.value = "reels";
      toast("관리자 로그아웃되었습니다.");
    } catch {
      toast("로그아웃에 실패했습니다. 다시 시도해 주세요.");
    }
  }

  function closeAuth() {
    modal.value = false;
    if (!adminEmail.value && section.value === "admin") section.value = "reels";
  }

  onMounted(() => {
    window.addEventListener("popstate", restore);
    restore();
  });
  onUnmounted(() => {
    version++;
    window.removeEventListener("popstate", restore);
  });

  return { route, adminEmail, isAdminAuthenticated, enterAdmin, navigateAdmin, requireAdmin, closeAuth,
    failedBatchesCount, handleAdminAuthenticated, handleAdminLogout };
}
