import { reactive } from "vue";
import { adminRequest } from "./api.js";
import { adminPath, createNoticeList, itemPath } from "../notices.js";

function blank() {
  return { title: "", content: "", category: "SERVICE", author: "운영팀", isPinned: false, status: "DRAFT" };
}

export function noticeBody(form, original) {
  const body = {};
  for (const [key, label, limit] of [["title", "제목", 200], ["content", "본문", 10000], ["author", "작성 부서", 50]]) {
    const text = form[key].trim();
    if (!text || [...text].length > limit) throw new Error(label + " 입력 범위는 1~" + limit + "자입니다.");
    body[key] = text;
  }
  // Omit untouched optional fields so editing text cannot undo a concurrent hide or unpin.
  for (const key of ["status", "isPinned", "category", "author"]) {
    if (original && original[key] === form[key]) delete body[key];
    else if (key !== "author") body[key] = form[key];
  }
  return body;
}

export function createNoticeManager({ changed, unauthorized }, request = adminRequest) {
  const list = createNoticeList({ admin: true, get: path => request(path, "GET"), unauthorized });
  const editor = reactive({
    form: null, original: null, deleting: null, busy: false, error: "", message: "",
  });
  let disposed = false;

  function reset() {
    Object.assign(editor, { form: null, original: null, deleting: null, error: "", message: "" });
  }

  function create() {
    if (editor.busy || editor.form) return;
    reset();
    editor.form = blank();
  }

  async function edit(id) {
    if (editor.busy || editor.form) return;
    reset();
    editor.busy = true;
    try {
      const fresh = await request(itemPath(adminPath, id), "GET");
      if (disposed) return;
      if (fresh.id !== id) throw new Error("수정할 공지를 다시 확인해 주세요.");
      editor.original = fresh;
      editor.form = { ...fresh };
    } catch (error) {
      await showError(error, id);
    } finally {
      editor.busy = false;
    }
  }

  async function showError(error, id) {
    if (disposed) return;
    if ([401, 403].includes(error.status)) return unauthorized();
    editor.error = error.message;
    editor.deleting = null;
    if (error.status === 404) {
      editor.form = null;
      changed(id);
      await list.load(list.state.page);
    }
  }

  async function write(path, method, body, message, id) {
    if (editor.busy || disposed) return;
    editor.busy = true;
    editor.message = editor.error = "";
    try {
      await request(path, method, body);
      changed(id);
      if (disposed) return;
      reset();
      editor.message = message;
      if (method === "POST") {
        Object.assign(list.state, { q: "", status: "ALL", category: "ALL" });
      }
      await list.load(method === "POST" ? 0 : list.state.page);
    } catch (error) {
      await showError(error, id);
    } finally {
      editor.busy = false;
    }
  }

  function save() {
    if (!editor.form || editor.busy) return;
    const original = editor.original;
    try {
      const body = noticeBody(editor.form, original);
      return original
        ? write(itemPath(adminPath, original.id), "PUT", body, "공지를 수정했습니다.", original.id)
        : write(adminPath, "POST", body, body.status === "PUBLISHED" ? "공지를 게시했습니다." : "공지를 임시저장했습니다.");
    } catch (error) {
      editor.error = error.message;
    }
  }

  function togglePin(notice) {
    return write(itemPath(adminPath, notice.id) + "/pin", "PATCH", { isPinned: !notice.isPinned },
      notice.isPinned ? "상단 고정을 해제했습니다." : "공지를 상단에 고정했습니다.", notice.id);
  }

  function toggleStatus(notice) {
    const publish = notice.status === "DRAFT";
    return write(itemPath(adminPath, notice.id) + "/status", "PATCH", { status: publish ? "PUBLISHED" : "DRAFT" },
      publish ? "공지를 게시했습니다." : "공지를 숨겼습니다.", notice.id);
  }

  function remove(id) {
    if (editor.deleting !== id) return;
    return write(itemPath(adminPath, id), "DELETE", undefined, "공지를 삭제했습니다.", id);
  }

  function dispose() {
    disposed = true;
    list.clear();
  }

  return { list, editor, create, edit, reset, save, togglePin, toggleStatus, remove, dispose };
}
