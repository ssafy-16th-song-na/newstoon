import crypto from "crypto";
import dotenv from "dotenv";
import express from "express";
import { readFileSync } from "node:fs";
import path from "path";
import { fileURLToPath } from "url";
import { adminProxy } from "./adminProxy.js";

dotenv.config();

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const app = express();
const PORT = Number(process.env.PORT) || 3000;
const HOST = (process.env.HOST || "127.0.0.1").trim() || "127.0.0.1";
app.use(express.json({
  limit: "256kb",
  verify(req, _res, bytes) {
    // Preserve duplicate keys for strict validation in Spring.
    if (req.method === "POST" && req.path.endsWith("/view-events")) req.viewEventBody = bytes;
    if (req.method === "PATCH" && req.path === "/api/auth/me/age-group") req.ageGroupBody = bytes;
  },
}));

// Reader prototype sessions
const SESSION_TTL_MS = 8 * 60 * 60 * 1000; // 8 hours
const SESSION_SIGNING_KEY =
  process.env.SESSION_SECRET || crypto.randomBytes(32).toString("hex");

const MAX_LOGIN_FAILURES = 10;
const LOGIN_WINDOW_MS = 10 * 60 * 1000;

function constantTimeStringEqual(a, b) {
  const digestA = crypto.createHash("sha256").update(String(a)).digest();
  const digestB = crypto.createHash("sha256").update(String(b)).digest();
  return crypto.timingSafeEqual(digestA, digestB);
}

function hashPasswordScrypt(password) {
  const salt = crypto.randomBytes(16).toString("hex");
  const hash = crypto.scryptSync(password, salt, 64).toString("hex");
  return { salt, hash };
}

function verifyPasswordScrypt(password, salt, expectedHashHex) {
  const derived = crypto.scryptSync(password, salt, 64);
  const expected = Buffer.from(expectedHashHex, "hex");
  if (derived.length !== expected.length) return false;
  return crypto.timingSafeEqual(derived, expected);
}

function signSessionId(sessionId) {
  return crypto
    .createHmac("sha256", SESSION_SIGNING_KEY)
    .update(sessionId)
    .digest("hex");
}

function extractBearerToken(req) {
  const header = req.headers.authorization;
  if (typeof header !== "string" || !header.startsWith("Bearer ")) {
    return null;
  }
  const token = header.slice(7).trim();
  return token.length > 0 ? token : null;
}

// ============================================================
// Server-Side User Authentication & Profile Management
// ============================================================
const registeredUsersByEmail = new Map();
const activeUserSessions = new Map();
const userLoginAttemptsByIp = new Map();

const VALID_AGE_GROUPS = new Set(["10s", "20s", "30s", "40s", "50p", "UNSPECIFIED"]);
const VALID_GENDERS = new Set(["FEMALE", "MALE", "UNSPECIFIED"]);
const VALID_INTEREST_CATEGORIES = new Set(["POLICY", "ECONOMY", "TECH", "SOCIETY", "GLOBAL"]);

function sanitizePublicUser(record) {
  return {
    id: record.id,
    email: record.email,
    name: record.name,
    nickname: record.nickname,
    phone: record.phone,
    bio: record.bio,
    ageGroup: record.ageGroup,
    gender: record.gender,
    preferredCategories: record.preferredCategories,
    noticePushOptIn: record.noticePushOptIn,
    marketingEmailOptIn: record.marketingEmailOptIn,
    joinedAt: record.joinedAt,
  };
}

function formatKoreanDotDate() {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, "0");
  const d = String(now.getDate()).padStart(2, "0");
  return `${y}.${m}.${d}`;
}

function createUserSession(email) {
  const sessionId = crypto.randomBytes(24).toString("hex");
  const expiresAt = Date.now() + SESSION_TTL_MS;
  activeUserSessions.set(sessionId, { email, expiresAt });
  const token = `u_${sessionId}.${signSessionId(`u_${sessionId}`)}`;
  return { token, expiresAt };
}

function verifyUserToken(token) {
  if (!token || typeof token !== "string") return null;
  const parts = token.split(".");
  if (parts.length !== 2) return null;
  const [rawId, sigHex] = parts;
  if (!rawId || !rawId.startsWith("u_") || !sigHex) return null;

  const expectedSigHex = signSessionId(rawId);
  if (!constantTimeStringEqual(sigHex, expectedSigHex)) {
    return null;
  }

  const sessionId = rawId.slice(2);
  const session = activeUserSessions.get(sessionId);
  if (!session) return null;
  if (Date.now() > session.expiresAt) {
    activeUserSessions.delete(sessionId);
    return null;
  }
  const user = registeredUsersByEmail.get(session.email);
  if (!user) {
    activeUserSessions.delete(sessionId);
    return null;
  }
  return { sessionId, user };
}

function requireUserAuth(req, res, next) {
  res.setHeader("Cache-Control", "no-store");
  const token = extractBearerToken(req);
  const verified = verifyUserToken(token);
  if (!verified) {
    res.status(401).json({ error: "로그인이 필요합니다." });
    return;
  }
  req.userSession = verified;
  next();
}

function checkUserLoginRateLimit(ipKey) {
  const now = Date.now();
  const record = userLoginAttemptsByIp.get(ipKey);
  if (!record || now > record.resetAt) return { allowed: true };
  if (record.count >= MAX_LOGIN_FAILURES) {
    return { allowed: false, retryAfterSec: Math.ceil((record.resetAt - now) / 1000) };
  }
  return { allowed: true };
}

function recordUserLoginFailure(ipKey) {
  const now = Date.now();
  const record = userLoginAttemptsByIp.get(ipKey);
  if (!record || now > record.resetAt) {
    userLoginAttemptsByIp.set(ipKey, { count: 1, resetAt: now + LOGIN_WINDOW_MS });
  } else {
    record.count += 1;
  }
}

app.post("/api/user/auth/register", (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  const { email, password, name, nickname, ageGroup, gender } = req.body ?? {};

  if (
    typeof email !== "string" ||
    !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim()) ||
    email.trim().length > 120
  ) {
    res.status(400).json({ error: "올바른 이메일 주소를 입력해 주세요." });
    return;
  }

  if (typeof password !== "string" || password.trim().length < 8 || password.length > 128) {
    res.status(400).json({ error: "비밀번호는 8자 이상 128자 이하로 입력해 주세요." });
    return;
  }

  if (typeof name !== "string" || name.trim().length < 2 || name.trim().length > 30) {
    res.status(400).json({ error: "이름은 2자 이상 30자 이하로 입력해 주세요." });
    return;
  }

  const trimmedNickname =
    typeof nickname === "string" && nickname.trim().length >= 2
      ? nickname.trim().slice(0, 20)
      : name.trim().slice(0, 20);

  const normalizedEmail = email.trim().toLowerCase();
  if (registeredUsersByEmail.has(normalizedEmail)) {
    res.status(409).json({ error: "이미 가입된 이메일입니다. 로그인해 주세요." });
    return;
  }

  const { salt, hash } = hashPasswordScrypt(password.trim());
  const userRecord = {
    id: `usr-${crypto.randomBytes(6).toString("hex")}`,
    email: normalizedEmail,
    name: name.trim(),
    nickname: trimmedNickname,
    phone: "",
    bio: "",
    ageGroup: VALID_AGE_GROUPS.has(ageGroup) ? ageGroup : "UNSPECIFIED",
    gender: VALID_GENDERS.has(gender) ? gender : "UNSPECIFIED",
    preferredCategories: ["POLICY", "ECONOMY"],
    noticePushOptIn: true,
    marketingEmailOptIn: false,
    joinedAt: formatKoreanDotDate(),
    salt,
    hash,
  };

  registeredUsersByEmail.set(normalizedEmail, userRecord);
  const { token, expiresAt } = createUserSession(normalizedEmail);
  res.status(201).json({
    token,
    expiresAt,
    user: sanitizePublicUser(userRecord),
  });
});

app.post("/api/user/auth/login", (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  const ipKey = req.ip || "local";
  const rate = checkUserLoginRateLimit(ipKey);
  if (!rate.allowed) {
    res.status(429).json({
      error: `로그인 시도가 너무 많습니다. ${Math.max(1, Math.ceil(rate.retryAfterSec / 60))}분 후 다시 시도해 주세요.`,
    });
    return;
  }

  const { email, password } = req.body ?? {};
  if (typeof email !== "string" || typeof password !== "string" || !email.trim() || !password.trim()) {
    res.status(400).json({ error: "이메일과 비밀번호를 모두 입력해 주세요." });
    return;
  }

  const normalizedEmail = email.trim().toLowerCase();
  const userRecord = registeredUsersByEmail.get(normalizedEmail);
  if (
    !userRecord ||
    !verifyPasswordScrypt(password.trim(), userRecord.salt, userRecord.hash)
  ) {
    recordUserLoginFailure(ipKey);
    res.status(401).json({ error: "이메일 또는 비밀번호가 올바르지 않습니다." });
    return;
  }

  userLoginAttemptsByIp.delete(ipKey);
  const { token, expiresAt } = createUserSession(normalizedEmail);
  res.json({
    token,
    expiresAt,
    user: sanitizePublicUser(userRecord),
  });
});

app.post("/api/user/auth/logout", (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  const verified = verifyUserToken(extractBearerToken(req));
  if (verified) {
    activeUserSessions.delete(verified.sessionId);
  }
  res.json({ ok: true });
});

app.get("/api/user/me", requireUserAuth, (req, res) => {
  res.json({ user: sanitizePublicUser(req.userSession.user) });
});

app.patch("/api/user/profile", requireUserAuth, (req, res) => {
  const user = req.userSession.user;
  const {
    name,
    nickname,
    phone,
    bio,
    ageGroup,
    gender,
    preferredCategories,
    noticePushOptIn,
    marketingEmailOptIn,
  } = req.body ?? {};

  if (typeof name === "string") {
    const t = name.trim();
    if (t.length < 2 || t.length > 30) {
      res.status(400).json({ error: "이름은 2자 이상 30자 이하로 입력해 주세요." });
      return;
    }
    user.name = t;
  }

  if (typeof nickname === "string") {
    const t = nickname.trim();
    if (t.length < 2 || t.length > 20) {
      res.status(400).json({ error: "닉네임은 2자 이상 20자 이하로 입력해 주세요." });
      return;
    }
    user.nickname = t;
  }

  if (typeof phone === "string") {
    const t = phone.trim();
    if (t.length > 0 && !/^[0-9+\-\s]{7,20}$/.test(t)) {
      res.status(400).json({ error: "올바른 연락처 형식(숫자 및 하이픈)으로 입력해 주세요." });
      return;
    }
    user.phone = t;
  }

  if (typeof bio === "string") {
    user.bio = bio.trim().slice(0, 80);
  }

  if (typeof ageGroup === "string" && VALID_AGE_GROUPS.has(ageGroup)) {
    user.ageGroup = ageGroup;
  }

  if (typeof gender === "string" && VALID_GENDERS.has(gender)) {
    user.gender = gender;
  }

  if (Array.isArray(preferredCategories)) {
    user.preferredCategories = preferredCategories.filter(
      (c) => typeof c === "string" && VALID_INTEREST_CATEGORIES.has(c)
    );
  }

  if (typeof noticePushOptIn === "boolean") {
    user.noticePushOptIn = noticePushOptIn;
  }

  if (typeof marketingEmailOptIn === "boolean") {
    user.marketingEmailOptIn = marketingEmailOptIn;
  }

  res.json({ user: sanitizePublicUser(user) });
});

app.post("/api/user/password", requireUserAuth, (req, res) => {
  const user = req.userSession.user;
  const { currentPassword, newPassword } = req.body ?? {};

  if (typeof currentPassword !== "string" || typeof newPassword !== "string") {
    res.status(400).json({ error: "현재 비밀번호와 새 비밀번호를 입력해 주세요." });
    return;
  }

  if (!verifyPasswordScrypt(currentPassword.trim(), user.salt, user.hash)) {
    res.status(401).json({ error: "현재 비밀번호가 일치하지 않습니다." });
    return;
  }

  if (newPassword.trim().length < 8 || newPassword.length > 128) {
    res.status(400).json({ error: "새 비밀번호는 8자 이상 128자 이하로 입력해 주세요." });
    return;
  }

  if (currentPassword.trim() === newPassword.trim()) {
    res.status(400).json({ error: "기존과 다른 새 비밀번호를 입력해 주세요." });
    return;
  }

  const { salt, hash } = hashPasswordScrypt(newPassword.trim());
  user.salt = salt;
  user.hash = hash;
  res.json({ ok: true });
});

app.delete("/api/user/account", requireUserAuth, (req, res) => {
  const user = req.userSession.user;
  const { password } = req.body ?? {};

  if (typeof password !== "string" || !password.trim()) {
    res.status(400).json({ error: "탈퇴 확인을 위해 비밀번호를 입력해 주세요." });
    return;
  }

  if (!verifyPasswordScrypt(password.trim(), user.salt, user.hash)) {
    res.status(401).json({ error: "비밀번호가 일치하지 않습니다." });
    return;
  }

  registeredUsersByEmail.delete(user.email);
  for (const [sid, sess] of activeUserSessions.entries()) {
    if (sess.email === user.email) {
      activeUserSessions.delete(sid);
    }
  }
  res.json({ ok: true });
});

const mockFeed = process.env.NODE_ENV !== "production" && process.argv.includes("--mock-feed");

async function startServer() {
  if (mockFeed) {
    const { feedMock } = await import("./mocks/feed.js");
    app.use("/api/toons", (_req, res, next) => {
      res.set("X-NewsToon-Mock", "1");
      next();
    }, feedMock);
    app.use(["/api/admin", "/api/batch"], (_req, res) => res.status(503).json({ code: "FEED_ONLY" }));
  } else {
    app.use(adminProxy());
  }
  if (process.env.NODE_ENV !== "production") {
    const { createServer: createViteServer } = await import("vite");
    const vite = await createViteServer({
      define: { "import.meta.env.NEWSTOON_DEMO": mockFeed },
      server: { middlewareMode: true },
      appType: "spa",
    });
    app.use(vite.middlewares);
  } else {
    const distPath = path.resolve(__dirname, "dist");
    const index = path.join(distPath, "index.html");
    if (process.argv.includes("--offline-demo")) {
      // 시연 PC에서는 시스템 글꼴을 쓰고 기사·이미지·채팅은 같은 출처의 프록시만 사용한다.
      const html = readFileSync(index, "utf8").replace(/<link\b[^>]*href="https:\/\/fonts\.(?:googleapis|gstatic)\.com[^"]*"[^>]*>/gi, "");
      const page = (_req, res) => res.set("Content-Security-Policy",
        "default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' blob: data:").send(html);
      app.get(["/", "/index.html"], page);
      app.use(express.static(distPath, { index: false }));
      app.get("*", page);
    } else {
      app.use(express.static(distPath));
      app.get("*", (_req, res) => res.sendFile(index));
    }
  }

  app.listen(PORT, HOST, () => {
    console.log(`NewsToon server listening on http://${HOST}:${PORT}`);
  });
}

startServer();
