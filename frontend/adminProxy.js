import { randomBytes } from "node:crypto";
import { Router } from "express";

const boot = "http://127.0.0.1:8000";
const cookie = "nt_admin";
const cookieOptions = { path: "/api", httpOnly: true, sameSite: "strict" };

// Only these routes may carry a server-held Spring access token.
const adminGet = /^\/api\/(?:admin\/(?:verify|batch\/executions(?:\/[1-9]\d{0,18})?)|batch\/options)$/;
const adminPost = /^\/api\/batch\/(?:run|statistics|executions\/[1-9]\d{0,18}\/retry)$/;
const statisticsGet = /^\/api\/admin\/statistics(?:\/toons\/[1-9]\d{0,18})?$/;
const memberGet = /^\/api\/admin\/members(?:\/[1-9]\d{0,18})?$/;
const memberStatus = /^\/api\/admin\/members\/[1-9]\d{0,18}\/status$/;
const publicNotices = /^\/api\/notices(?:\/[1-9]\d{0,18})?$/;
const noticeItem = /^\/api\/admin\/notices\/[1-9]\d{0,18}$/;
const noticeFlag = /^\/api\/admin\/notices\/[1-9]\d{0,18}\/(?:pin|status)$/;
const detail = /^\/api\/toons\/[1-9]\d{0,18}$/;
const articleChat = /^\/api\/toons\/[1-9]\d{0,18}\/chat$/;
const chatSuggestions = /^\/api\/toons\/[1-9]\d{0,18}\/chat\/suggestions$/;
const panel = /^\/images\/toons\/[a-zA-Z0-9_-]+\/0[1-4]\.jpg$/;
const variants = /^\/api\/toons\/[1-9]\d{0,18}\/variants$/;
const variantImage = /^\/images\/variants\/[a-f0-9-]{36}\/0[1-4]\.jpg$/;

export function adminProxy(request = fetch) {
  const router = Router();
  const sessions = new Map();
  const failures = new Map();

  function upstream(path, init = {}, timeout = 12000) {
    return request(boot + path, { ...init, signal: AbortSignal.timeout(timeout), redirect: "error" });
  }

  function handle(handler) {
    return async (req, res) => {
      res.set("Cache-Control", "no-store");
      try {
        await handler(req, res);
      } catch {
        res.status(502).json({ code: "BOOT_UNAVAILABLE" });
      }
    };
  }

  function sessionId(req) {
    return req.headers.cookie?.match(/(?:^|;\s*)nt_admin=([a-f0-9]{64})(?:;|$)/)?.[1];
  }

  function forget(req, res) {
    sessions.delete(sessionId(req));
    res.clearCookie(cookie, cookieOptions);
  }

  router.use(["/api/admin", "/api/batch"], (req, res, next) => {
    if (req.get("X-NewsToon-Admin") !== "1" ||
        (req.get("Origin") && req.get("Origin") !== req.protocol + "://" + req.get("host"))) {
      return res.status(403).json({ code: "ACCESS_DENIED" });
    }
    next();
  });

  router.post("/api/admin/auth/login", handle(async (req, res) => {
    const now = Date.now();
    for (const [key, value] of sessions) if (value.until <= now) sessions.delete(key);
    for (const [ip, value] of failures) if (value.until <= now) failures.delete(ip);
    const attempts = failures.get(req.ip) ?? { count: 0, until: now + 600000 };
    if (attempts.count >= 10) return res.status(429).json({ code: "TOO_MANY_ATTEMPTS" });
    const { email, password } = req.body ?? {};
    const response = await upstream("/api/auth/login", {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email, password }),
    });
    if (response.status >= 500) throw new Error();
    const data = await response.json();
    if (!response.ok || data.user?.role !== "ADMIN") {
      attempts.count++;
      failures.set(req.ip, attempts);
      return res.status(401).json({ code: "ADMIN_LOGIN_FAILED" });
    }
    if (!data.accessToken || !data.user.email || !(data.expiresIn > 0)) throw new Error();
    failures.delete(req.ip);
    sessions.delete(sessionId(req));
    const id = randomBytes(32).toString("hex");
    const until = now + data.expiresIn * 1000;
    sessions.set(id, { token: data.accessToken, until });
    res.cookie(cookie, id, { ...cookieOptions, secure: req.secure });
    res.json({ adminEmail: data.user.email });
  }));

  router.post("/api/admin/auth/logout", (req, res) => {
    forget(req, res);
    res.sendStatus(204);
  });

  const forward = handle(async (req, res) => {
    const session = sessions.get(sessionId(req));
    if (!session || session.until <= Date.now()) {
      if (session) forget(req, res);
      return res.status(401).json({ code: "AUTH_REQUIRED" });
    }
    const headers = { Authorization: "Bearer " + session.token };
    const init = { method: req.method, headers };
    if (["POST", "PUT", "PATCH"].includes(req.method)) {
      headers["Content-Type"] = "application/json";
      if (req.method === "POST" && req.get("Idempotency-Key")) {
        headers["Idempotency-Key"] = req.get("Idempotency-Key");
      }
      init.body = JSON.stringify(req.body);
    }
    const response = await upstream(req.originalUrl, init);
    if ([401, 403].includes(response.status)) forget(req, res);
    if (response.status === 204) return res.status(204).end();
    res.status(response.status).json(await response.json());
  });
  router.get(adminGet, forward);
  router.post(adminPost, forward);
  router.get([statisticsGet, /^\/api\/admin\/ai\/usage$/], (_req, res, next) => {
    res.set("Cache-Control", "no-store");
    next();
  }, forward);
  router.get(memberGet, forward);
  router.patch(memberStatus, forward);

  router.get(["/api/admin/notices", noticeItem], forward);
  router.post("/api/admin/notices", forward);
  router.put(noticeItem, forward);
  router.patch(noticeFlag, forward);
  router.delete(noticeItem, forward);

  // Reader requests use only the caller's Bearer token, never the admin session.
  router.post(["/api/auth/signup", "/api/auth/login"], handle(async (req, res) => {
    const { email, password, nickname } = req.body ?? {};
    const body = req.path === "/api/auth/signup" ? { email, password, nickname } : { email, password };
    const response = await upstream(req.path, {
      method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body),
    });
    const data = await response.json();
    if (req.path === "/api/auth/login" && response.ok && data.user?.role !== "USER") {
      return res.status(403).json({ code: "READER_REQUIRED", message: "관리자 계정은 관리자 로그인을 이용해 주세요." });
    }
    res.status(response.status).json(data);
  }));

  const polls = /^\/api\/toons\/[1-9]\d{0,18}\/poll$/;
  const comments = /^\/api\/toons\/[1-9]\d{0,18}\/comments$/;
  const viewEvents = /^\/api\/toons\/[1-9]\d{0,18}\/view-events$/;
  const reader = handle(async (req, res) => {
    const authorization = req.get("Authorization");
    const publicRead = (polls.test(req.path) || comments.test(req.path) || variantImage.test(req.path)) && ["GET", "HEAD"].includes(req.method);
    if (((!publicRead && !viewEvents.test(req.path)) || authorization !== undefined) && !/^Bearer [\w.-]+$/.test(authorization ?? "")) {
      return res.status(401).json({ code: "AUTH_REQUIRED" });
    }
    const headers = authorization ? { Authorization: authorization } : {};
    const init = { method: req.method, headers };
    if (polls.test(req.path)) {
      res.set("Cache-Control", "no-store");
      if (req.originalUrl !== req.path) return res.status(400).json({ code: "INVALID_PARAMETER" });
      if (req.method === "POST") {
        if (Object.keys(req.body ?? {}).length !== 1 || !["A", "B"].includes(req.body?.choice)) {
          return res.status(400).json({ code: "INVALID_PARAMETER" });
        }
        headers["Content-Type"] = "application/json";
        init.body = JSON.stringify({ choice: req.body.choice });
      }
    }
    if (viewEvents.test(req.path)) {
      const fields = ["viewSessionId", "eventType", "occurredAt"];
      if (req.originalUrl !== req.path || Object.keys(req.body ?? {}).length !== fields.length ||
          !fields.every(key => typeof req.body[key] === "string")) {
        return res.status(400).json({ code: "INVALID_PARAMETER" });
      }
      headers["Content-Type"] = "application/json";
      init.body = req.viewEventBody ?? JSON.stringify(req.body);
    }
    if (req.path === "/api/auth/me/age-group") {
      if (req.originalUrl !== req.path || !Object.hasOwn(req.body ?? {}, "ageGroup") ||
          Object.keys(req.body).length !== 1 ||
          (req.body.ageGroup !== null && typeof req.body.ageGroup !== "string")) {
        return res.status(400).json({ code: "INVALID_PARAMETER" });
      }
      headers["Content-Type"] = "application/json";
      init.body = req.ageGroupBody ?? JSON.stringify(req.body);
    }
    if (comments.test(req.path) && req.method === "POST") {
      if (typeof req.body?.content !== "string" || Object.keys(req.body).length !== 1) {
        return res.status(400).json({ code: "INVALID_PARAMETER" });
      }
      headers["Content-Type"] = "application/json";
      init.body = JSON.stringify({ content: req.body.content });
    }
    if (variants.test(req.path)) {
      const allowed = ["styleKey", "characterIds", "customPrompt"];
      if (req.originalUrl !== req.path || typeof req.body?.styleKey !== "string" ||
          !Object.keys(req.body).every(key => allowed.includes(key)) ||
          ("characterIds" in req.body && (!Array.isArray(req.body.characterIds) ||
            !req.body.characterIds.every(id => typeof id === "string"))) ||
          ("customPrompt" in req.body && typeof req.body.customPrompt !== "string")) {
        return res.status(400).json({ code: "INVALID_PARAMETER" });
      }
      headers["Content-Type"] = "application/json";
      init.body = JSON.stringify(req.body);
    }
    if (req.path === "/api/users/me/notifications" || req.path === "/api/users/me/notifications/read") {
      res.set("Cache-Control", "no-store");
      if (req.originalUrl !== req.path) return res.status(400).json({ code: "INVALID_PARAMETER" });
      if (req.method === "POST") {
        if (!Array.isArray(req.body?.ids) || Object.keys(req.body).length !== 1 ||
            !req.body.ids.every(id => typeof id === "string" && /^(toon|notice)-[1-9]\d{0,18}$/.test(id))) {
          return res.status(400).json({ code: "INVALID_PARAMETER" });
        }
        headers["Content-Type"] = "application/json";
        init.body = JSON.stringify({ ids: req.body.ids });
      }
    }
    if (["/api/users/me/profile", "/api/users/me/password", "/api/users/me/account"].includes(req.path)) {
      res.set("Cache-Control", "no-store");
      if (req.originalUrl !== req.path) return res.status(400).json({ code: "INVALID_PARAMETER" });
      if (!["GET", "HEAD"].includes(req.method)) {
        headers["Content-Type"] = "application/json";
        init.body = JSON.stringify(req.body);
      }
    }
    // Only an explicit generation request may wait for the local processor's 60 s read timeout.
    const response = await upstream(req.originalUrl, init, variants.test(req.path) ? 75000 : 12000);
    if (variantImage.test(req.path)) {
      if (!response.ok) return res.sendStatus(response.status);
      if (!response.headers.get("Content-Type")?.startsWith("image/jpeg")) return res.sendStatus(502);
      if (req.method === "HEAD") return res.type("jpeg").end();
      return res.type("jpeg").send(Buffer.from(await response.arrayBuffer()));
    }
    if (req.method === "HEAD" || response.status === 204) return res.status(response.status).end();
    res.status(response.status).json(await response.json());
  });
  router.get(/^\/api\/auth\/me$/, reader);
  router.patch(/^\/api\/auth\/me\/age-group$/, reader);
  router.get(polls, reader);
  router.post(polls, reader);
  router.post(viewEvents, reader);
  router.post(variants, reader);
  router.get(variantImage, reader);
  router.get(comments, reader);
  router.post(comments, reader);
  router.delete(/^\/api\/comments\/[1-9]\d{0,18}$/, reader);
  router.get(/^\/api\/toons\/[1-9]\d{0,18}\/reactions$/, reader);
  router.post(/^\/api\/toons\/[1-9]\d{0,18}\/(?:like|bookmark)$/, reader);
  router.get("/api/users/me/bookmarks", reader);
  router.get("/api/users/me/notifications", reader);
  router.post("/api/users/me/notifications/read", reader);
  router.get("/api/users/me/profile", reader);
  router.patch("/api/users/me/profile", reader);
  router.post("/api/users/me/password", reader);
  router.delete("/api/users/me/account", reader);

  // Only the dedicated event route records a view.
  router.get([publicNotices, "/api/styles", variants], handle(async (req, res) => {
    const response = await upstream(req.originalUrl, { method: req.method });
    if (req.method === "HEAD") return res.status(response.status).end();
    res.status(response.status).json(await response.json());
  }));
  // Public feed and questions never forward browser credentials or an admin session.
  router.get("/api/toons", handle(async (req, res) => {
    const response = await upstream(req.originalUrl);
    res.status(response.status).json(await response.json());
  }));
  router.post(articleChat, handle(async (req, res) => {
    if (typeof req.body?.question !== "string" || Object.keys(req.body).length !== 1) {
      return res.status(400).json({ code: "INVALID_PARAMETER", field: "question" });
    }
    const response = await upstream(req.path, {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ question: req.body.question }),
    }, 27000); // Allow model latency within the reader’s 30-second timeout.
    res.status(response.status).json(await response.json());
  }));
  router.get([detail, chatSuggestions], handle(async (req, res) => {
    const response = await upstream(req.path);
    if (chatSuggestions.test(req.path)) {
      const mode = response.headers.get("X-NewsToon-Chat-Mode");
      if (mode === "LOCAL" || mode === "GMS") res.set("X-NewsToon-Chat-Mode", mode);
    }
    res.status(response.status).json(await response.json());
  }));
  router.get(panel, handle(async (req, res) => {
    const response = await upstream(req.path);
    if (!response.ok || !response.headers.get("Content-Type")?.startsWith("image/jpeg")) {
      return res.sendStatus(404);
    }
    res.type("jpeg").send(Buffer.from(await response.arrayBuffer()));
  }));
  return router;
}
