import { reactive } from "vue";
import { adminApi, adminPatch } from "./api.js";

const endpoint = "/api/admin/members";
export const initialFilters = { q: "", role: "ALL", status: "ALL" };
export const statusText = { ACTIVE: "정상", SUSPENDED: "이용 정지" };
const nextStatus = { ACTIVE: "SUSPENDED", SUSPENDED: "ACTIVE" };

function pathFor(member) {
  const id = member.userId;
  if (typeof id !== "string" || !/^[1-9]\d{0,18}$/.test(id) || BigInt(id) > 9223372036854775807n) {
    throw new Error("회원 번호를 확인할 수 없습니다.");
  }
  return endpoint + "/" + id;
}

export function createMembers(onUnauthorized, get = adminApi, patch = adminPatch) {
  const state = reactive({
    filters: { ...initialFilters }, page: 0, records: null, counts: null,
    loading: false, error: "", notice: "",
    selectedId: null, detail: null, detailError: "", confirming: false, saving: false,
  });
  let revision = 0;
  let disposed = false;

  function closeDetail() {
    if (state.saving) return;
    revision++;
    state.selectedId = null;
    state.detail = null;
    state.detailError = "";
    state.confirming = false;
  }

  function dispose() {
    disposed = true;
    revision++;
  }

  function expired(error) {
    if (![401, 403].includes(error.status)) return false;
    dispose();
    state.records = state.detail = state.counts = null;
    state.notice = "";
    onUnauthorized();
    return true;
  }

  function list(params) {
    return get(endpoint + "?" + new URLSearchParams(params));
  }

  // Counts describe all members, never just the displayed page.
  async function totals(rows, filters) {
    const unfiltered = !filters.q && filters.role === "ALL" && filters.status === "ALL";
    const [all, admins, suspended] = await Promise.all([
      unfiltered ? rows : list({ size: 1 }),
      list({ role: "ADMIN", size: 1 }),
      list({ status: "SUSPENDED", size: 1 }),
    ]);
    return {
      total: all.totalElements, admins: admins.totalElements,
      active: all.totalElements - suspended.totalElements, suspended: suspended.totalElements,
    };
  }

  async function load(filters = state.filters, page = state.page, recount = false, notice = "") {
    if (disposed || state.saving) return;
    closeDetail();
    const request = revision;
    const query = { q: filters.q.trim(), role: filters.role, status: filters.status };
    state.filters = query;
    state.page = page;
    state.loading = true;
    state.error = "";
    state.notice = notice;
    state.records = null;
    if (recount) state.counts = null;
    try {
      const size = 10;
      const rows = list({ ...query, page, size });
      let [records, counts] = await Promise.all([rows, state.counts ?? totals(rows, query)]);
      if (request !== revision) return;

      // A status change can remove the only row on the last filtered page.
      const last = Math.max(0, Math.ceil(records.totalElements / size) - 1);
      if (page > last) {
        records = await list({ ...query, page: last, size });
        if (request !== revision) return;
      }
      state.page = records.page;
      state.records = records;
      state.counts = counts;
    } catch (error) {
      if (request !== revision || expired(error)) return;
      state.error = error.message;
    } finally {
      if (request === revision) state.loading = false;
    }
  }

  async function openDetail(row, confirm = false) {
    if (disposed || state.loading || state.saving) return;
    closeDetail();
    const request = revision;
    state.selectedId = row.userId;
    state.notice = "";
    try {
      const detail = await get(pathFor(row));
      if (request !== revision) return;
      if (detail.userId !== row.userId) throw new Error("요청한 회원과 응답이 일치하지 않습니다.");
      if (detail.role !== row.role || detail.status !== row.status ||
          detail.email !== row.email || detail.nickname !== row.nickname) {
        return load(state.filters, state.page, true, "회원 정보가 변경되어 목록을 새로고침했습니다. 다시 확인해 주세요.");
      }
      state.detail = detail;
      state.confirming = confirm && detail.role === "USER";
    } catch (error) {
      if (request !== revision || expired(error)) return;
      state.detailError = error.message;
    }
  }

  async function changeStatus() {
    const member = state.detail;
    if (disposed || state.saving || !state.confirming || member?.role !== "USER") return;
    const status = nextStatus[member.status];
    if (!status) return;
    state.saving = true;
    state.confirming = false;
    let notice;
    try {
      const saved = await patch(pathFor(member) + "/status", { status });
      if (disposed) return;
      if (saved.userId !== member.userId || saved.status !== status) {
        throw new Error("서버에서 변경 결과를 확인할 수 없습니다.");
      }
      notice = member.nickname + (status === "SUSPENDED"
        ? "님의 이용을 정지했습니다." : "님의 이용 정지를 해제했습니다. 다시 로그인해야 합니다.");
    } catch (error) {
      if (disposed || expired(error)) return;
      // A lost response may follow a successful write. Only offer another GET.
      state.detail = null;
      state.detailError = error.message + " 상태를 다시 조회한 뒤 확인해 주세요.";
      return;
    } finally {
      state.saving = false;
    }
    await load(state.filters, state.page, true, notice);
  }

  return { state, load, openDetail, closeDetail, changeStatus, dispose };
}
