import crypto from "crypto";
import dotenv from "dotenv";
import express from "express";
import path from "path";
import { fileURLToPath } from "url";
import { GoogleGenAI, ThinkingLevel, Type } from "@google/genai";

dotenv.config();

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const app = express();
const PORT = Number(process.env.PORT) || 3000;
const HOST = (process.env.HOST || "127.0.0.1").trim() || "127.0.0.1";
const LOOPBACK_HOSTS = new Set(["127.0.0.1", "localhost", "::1"]);
const IS_EXTERNAL_BIND = !LOOPBACK_HOSTS.has(HOST.toLowerCase());

app.use(express.json({ limit: "256kb" }));

// ============================================================
// Server-Side Admin Authentication (Bearer Session + scrypt)
// ============================================================
const SESSION_TTL_MS = 8 * 60 * 60 * 1000; // 8 hours
const SESSION_SIGNING_KEY =
  process.env.SESSION_SECRET || crypto.randomBytes(32).toString("hex");

// In-memory active admin sessions: sessionId -> { adminEmail, expiresAt }
const activeAdminSessions = new Map();

// One-time first-run claimed admin hash (used only when ADMIN_PASSCODE env var is unset)
let claimedAdminCredential = null;

// Basic per-IP failed login rate limiter (10 attempts per 10 minutes)
const loginAttemptsByIp = new Map();
const MAX_LOGIN_FAILURES = 10;
const LOGIN_WINDOW_MS = 10 * 60 * 1000;

function getEnvAdminPasscode() {
  const raw = process.env.ADMIN_PASSCODE;
  return typeof raw === "string" && raw.trim().length > 0 ? raw.trim() : null;
}

function getEnvAdminSetupToken() {
  const raw = process.env.ADMIN_SETUP_TOKEN;
  return typeof raw === "string" && raw.trim().length > 0 ? raw.trim() : null;
}

function isLoopbackAddress(addr) {
  if (typeof addr !== "string") return false;
  const normalized = addr.trim().toLowerCase();
  return (
    normalized === "127.0.0.1" ||
    normalized === "::1" ||
    normalized === "::ffff:127.0.0.1"
  );
}

function canAllowAdminSetup(req) {
  const envConfigured = Boolean(getEnvAdminPasscode());
  if (envConfigured || claimedAdminCredential !== null) {
    return { allowed: false, requiresSetupToken: false };
  }
  const setupToken = getEnvAdminSetupToken();
  const isLocalClient = isLoopbackAddress(req.socket?.remoteAddress);
  if (!IS_EXTERNAL_BIND && isLocalClient && !setupToken) {
    return { allowed: true, requiresSetupToken: false };
  }
  if (setupToken) {
    return { allowed: true, requiresSetupToken: true };
  }
  return { allowed: false, requiresSetupToken: true };
}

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

function createAdminSession(adminEmail) {
  const sessionId = crypto.randomBytes(24).toString("hex");
  const expiresAt = Date.now() + SESSION_TTL_MS;
  activeAdminSessions.set(sessionId, { adminEmail, expiresAt });
  const token = `${sessionId}.${signSessionId(sessionId)}`;
  return { token, adminEmail, expiresAt };
}

function extractBearerToken(req) {
  const header = req.headers.authorization;
  if (typeof header !== "string" || !header.startsWith("Bearer ")) {
    return null;
  }
  const token = header.slice(7).trim();
  return token.length > 0 ? token : null;
}

function verifyAdminToken(token) {
  if (!token || typeof token !== "string") return null;
  const parts = token.split(".");
  if (parts.length !== 2) return null;
  const [sessionId, sigHex] = parts;
  if (!sessionId || !sigHex) return null;

  const expectedSigHex = signSessionId(sessionId);
  if (!constantTimeStringEqual(sigHex, expectedSigHex)) {
    return null;
  }

  const session = activeAdminSessions.get(sessionId);
  if (!session) return null;
  if (Date.now() > session.expiresAt) {
    activeAdminSessions.delete(sessionId);
    return null;
  }
  return { sessionId, ...session };
}

function requireAdminAuth(req, res, next) {
  res.setHeader("Cache-Control", "no-store");
  const token = extractBearerToken(req);
  const session = verifyAdminToken(token);
  if (!session) {
    res.status(401).json({ error: "관리자 인증이 필요합니다." });
    return;
  }
  req.adminSession = session;
  next();
}

function checkLoginRateLimit(ipKey) {
  const now = Date.now();
  const record = loginAttemptsByIp.get(ipKey);
  if (!record || now > record.resetAt) {
    return { allowed: true };
  }
  if (record.count >= MAX_LOGIN_FAILURES) {
    return { allowed: false, retryAfterSec: Math.ceil((record.resetAt - now) / 1000) };
  }
  return { allowed: true };
}

function recordLoginFailure(ipKey) {
  const now = Date.now();
  const record = loginAttemptsByIp.get(ipKey);
  if (!record || now > record.resetAt) {
    loginAttemptsByIp.set(ipKey, { count: 1, resetAt: now + LOGIN_WINDOW_MS });
  } else {
    record.count += 1;
  }
}

app.get("/api/admin/auth/status", (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  const envConfigured = Boolean(getEnvAdminPasscode());
  const setupPolicy = canAllowAdminSetup(req);
  const needsSetup = !envConfigured && claimedAdminCredential === null && setupPolicy.allowed;
  const session = verifyAdminToken(extractBearerToken(req));
  res.json({
    authenticated: Boolean(session),
    adminEmail: session ? session.adminEmail : null,
    needsSetup,
    envConfigured,
    setupAllowed: setupPolicy.allowed,
    requiresSetupToken: setupPolicy.requiresSetupToken,
  });
});

app.post("/api/admin/auth/setup", (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  const envConfigured = Boolean(getEnvAdminPasscode());
  if (envConfigured || claimedAdminCredential !== null) {
    res.status(403).json({
      error: "관리자 비밀번호가 이미 설정되어 있습니다. 로그인 화면을 이용해 주세요.",
    });
    return;
  }

  const setupPolicy = canAllowAdminSetup(req);
  if (!setupPolicy.allowed) {
    res.status(403).json({
      error:
        "외부 바인딩 환경에서는 최초 관리자 설정이 비활성화됩니다. ADMIN_PASSCODE 또는 ADMIN_SETUP_TOKEN을 설정해 주세요.",
    });
    return;
  }

  if (setupPolicy.requiresSetupToken) {
    const ipKey = `setup:${req.ip || "local"}`;
    const rate = checkLoginRateLimit(ipKey);
    if (!rate.allowed) {
      res.setHeader("Retry-After", String(rate.retryAfterSec));
      res.status(429).json({
        error: `초기 설정 시도가 너무 많습니다. ${Math.max(1, Math.ceil(rate.retryAfterSec / 60))}분 후 다시 시도해 주세요.`,
      });
      return;
    }

    const headerToken = req.headers["x-admin-setup-token"];
    const bodyToken = req.body?.setupToken;
    const providedToken =
      typeof headerToken === "string" && headerToken.trim().length > 0
        ? headerToken.trim()
        : typeof bodyToken === "string" && bodyToken.trim().length > 0
          ? bodyToken.trim()
          : null;

    const expectedToken = getEnvAdminSetupToken();
    if (!providedToken || !expectedToken || !constantTimeStringEqual(providedToken, expectedToken)) {
      recordLoginFailure(ipKey);
      res.status(401).json({
        error: "관리자 초기 설정 사전 인증 토큰(X-Admin-Setup-Token)이 필요합니다.",
      });
      return;
    }
    loginAttemptsByIp.delete(ipKey);
  }

  const { password, adminEmail } = req.body ?? {};
  if (typeof password !== "string" || password.trim().length < 8 || password.length > 128) {
    res.status(400).json({
      error: "관리자 비밀번호는 8자 이상 128자 이하로 입력해 주세요.",
    });
    return;
  }

  const normalizedEmail =
    typeof adminEmail === "string" &&
    /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(adminEmail.trim()) &&
    adminEmail.trim().length <= 120
      ? adminEmail.trim()
      : "admin@newstoon.kr";

  const { salt, hash } = hashPasswordScrypt(password.trim());
  claimedAdminCredential = {
    salt,
    hash,
    adminEmail: normalizedEmail,
  };

  const session = createAdminSession(normalizedEmail);
  res.status(201).json(session);
});

app.post("/api/admin/auth/login", (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  const ipKey = req.ip || "local";
  const rate = checkLoginRateLimit(ipKey);
  if (!rate.allowed) {
    res.status(429).json({
      error: `로그인 시도가 너무 많습니다. ${Math.max(1, Math.ceil(rate.retryAfterSec / 60))}분 후 다시 시도해 주세요.`,
    });
    return;
  }

  const { password, adminEmail } = req.body ?? {};
  if (typeof password !== "string" || password.trim().length === 0 || password.length > 128) {
    res.status(400).json({ error: "비밀번호를 입력해 주세요." });
    return;
  }

  const candidate = password.trim();
  const envPasscode = getEnvAdminPasscode();

  if (envPasscode) {
    // Configured environment secret always overrides any claimed fallback hash
    if (!constantTimeStringEqual(candidate, envPasscode)) {
      recordLoginFailure(ipKey);
      res.status(401).json({ error: "관리자 비밀번호가 올바르지 않습니다." });
      return;
    }
    loginAttemptsByIp.delete(ipKey);
    const resolvedEmail =
      typeof adminEmail === "string" &&
      /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(adminEmail.trim()) &&
      adminEmail.trim().length <= 120
        ? adminEmail.trim()
        : "admin@newstoon.kr";
    res.json(createAdminSession(resolvedEmail));
    return;
  }

  if (!claimedAdminCredential) {
    const setupPolicy = canAllowAdminSetup(req);
    if (!setupPolicy.allowed) {
      res.status(403).json({
        error:
          "외부 바인딩 환경에서는 서버 환경변수 ADMIN_PASSCODE를 설정한 뒤 로그인해 주세요.",
      });
      return;
    }
    res.status(409).json({
      error: "먼저 최초 관리자 비밀번호를 설정해 주세요.",
      needsSetup: true,
      requiresSetupToken: setupPolicy.requiresSetupToken,
    });
    return;
  }

  const valid = verifyPasswordScrypt(
    candidate,
    claimedAdminCredential.salt,
    claimedAdminCredential.hash
  );
  if (!valid) {
    recordLoginFailure(ipKey);
    res.status(401).json({ error: "관리자 비밀번호가 올바르지 않습니다." });
    return;
  }

  loginAttemptsByIp.delete(ipKey);
  res.json(createAdminSession(claimedAdminCredential.adminEmail));
});

app.post("/api/admin/auth/logout", (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  const session = verifyAdminToken(extractBearerToken(req));
  if (session) {
    activeAdminSessions.delete(session.sessionId);
  }
  res.json({ ok: true });
});

app.get("/api/admin/verify", requireAdminAuth, (req, res) => {
  res.json({
    authenticated: true,
    adminEmail: req.adminSession.adminEmail,
    expiresAt: req.adminSession.expiresAt,
  });
});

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

// ============================================================
// Gemini API Rate Limiting & Input Validation
// ============================================================
const GEMINI_LIMITS = {
  chatWindowMs: 60 * 1000,
  chatMaxRequests: 15,
  remixWindowMs: 60 * 1000,
  remixMaxRequests: 5,
  maxChatMessageLength: 500,
  maxHistoryItems: 6,
  maxHistoryTextLength: 1000,
  maxStyleKeyLength: 40,
  maxStyleNameLength: 80,
  maxToneGuideLength: 200,
  maxCustomPromptLength: 60,
  maxToonTitleLength: 200,
  maxToonSubtitleLength: 300,
  maxToonMetaLength: 100,
  maxToonContextLength: 4000,
  maxSummaryPoints: 10,
  maxSummaryPointLength: 300,
  maxCuts: 6,
  maxCutFieldLength: 300,
};

const apiRateBuckets = new Map();

function checkSlidingWindowLimit(bucketKey, maxRequests, windowMs) {
  const now = Date.now();
  if (apiRateBuckets.size > 5000) {
    for (const [key, entry] of apiRateBuckets.entries()) {
      if (now >= entry.resetAt) {
        apiRateBuckets.delete(key);
      }
    }
  }
  const existing = apiRateBuckets.get(bucketKey);
  if (!existing || now >= existing.resetAt) {
    apiRateBuckets.set(bucketKey, { count: 1, resetAt: now + windowMs });
    return { allowed: true };
  }
  if (existing.count >= maxRequests) {
    return {
      allowed: false,
      retryAfterSec: Math.max(1, Math.ceil((existing.resetAt - now) / 1000)),
    };
  }
  existing.count += 1;
  return { allowed: true };
}

function normalizeStringField(value, maxLen, fieldLabel, { required = false } = {}) {
  if (value === undefined || value === null) {
    if (required) {
      return { error: `${fieldLabel}이(가) 필요합니다.` };
    }
    return { value: "" };
  }
  if (typeof value !== "string") {
    return { error: `${fieldLabel} 형식이 올바르지 않습니다.` };
  }
  const normalized = value.trim();
  if (required && !normalized) {
    return { error: `${fieldLabel}이(가) 필요합니다.` };
  }
  if (normalized.length > maxLen) {
    return { error: `${fieldLabel}은(는) ${maxLen}자 이하로 입력해 주세요.` };
  }
  return { value: normalized };
}

function normalizeToonPayload(toon) {
  if (!toon || typeof toon !== "object" || Array.isArray(toon)) {
    return { error: "뉴스 문맥 정보가 올바르지 않습니다." };
  }

  const titleRes = normalizeStringField(
    toon.title,
    GEMINI_LIMITS.maxToonTitleLength,
    "뉴스 제목",
    { required: true }
  );
  if (titleRes.error) return { error: titleRes.error };

  const subtitleRes = normalizeStringField(
    toon.subtitle,
    GEMINI_LIMITS.maxToonSubtitleLength,
    "뉴스 부제"
  );
  if (subtitleRes.error) return { error: subtitleRes.error };

  const categoryRes = normalizeStringField(
    toon.categoryLabel,
    GEMINI_LIMITS.maxToonMetaLength,
    "카테고리"
  );
  if (categoryRes.error) return { error: categoryRes.error };

  const sourceRes = normalizeStringField(
    toon.sourceName,
    GEMINI_LIMITS.maxToonMetaLength,
    "출처"
  );
  if (sourceRes.error) return { error: sourceRes.error };

  const licenseRes = normalizeStringField(
    toon.licenseType,
    GEMINI_LIMITS.maxToonMetaLength,
    "라이선스"
  );
  if (licenseRes.error) return { error: licenseRes.error };

  const contextRes = normalizeStringField(
    toon.fullArticleContext,
    GEMINI_LIMITS.maxToonContextLength,
    "기사 원문 맥락"
  );
  if (contextRes.error) return { error: contextRes.error };

  const aiSummaryPoints = [];
  if (toon.aiSummaryPoints !== undefined) {
    if (
      !Array.isArray(toon.aiSummaryPoints) ||
      toon.aiSummaryPoints.length > GEMINI_LIMITS.maxSummaryPoints
    ) {
      return {
        error: `요약 항목은 최대 ${GEMINI_LIMITS.maxSummaryPoints}개까지 허용됩니다.`,
      };
    }
    for (const pt of toon.aiSummaryPoints) {
      const ptRes = normalizeStringField(
        pt,
        GEMINI_LIMITS.maxSummaryPointLength,
        "요약 항목"
      );
      if (ptRes.error) return { error: ptRes.error };
      if (ptRes.value) {
        aiSummaryPoints.push(ptRes.value);
      }
    }
  }

  const cuts = [];
  if (toon.cuts !== undefined) {
    if (!Array.isArray(toon.cuts) || toon.cuts.length > GEMINI_LIMITS.maxCuts) {
      return {
        error: `컷 데이터는 최대 ${GEMINI_LIMITS.maxCuts}개까지 허용됩니다.`,
      };
    }
    for (const cut of toon.cuts) {
      if (!cut || typeof cut !== "object" || Array.isArray(cut)) {
        return { error: "컷 데이터 형식이 올바르지 않습니다." };
      }
      if (
        !Number.isInteger(cut.cutOrder) ||
        cut.cutOrder < 1 ||
        cut.cutOrder > GEMINI_LIMITS.maxCuts
      ) {
        return {
          error: `컷 순서(cutOrder)는 1 이상 ${GEMINI_LIMITS.maxCuts} 이하의 정수여야 합니다.`,
        };
      }
      const sceneBannerRes = normalizeStringField(
        cut.sceneBanner,
        GEMINI_LIMITS.maxCutFieldLength,
        "장면 배너"
      );
      if (sceneBannerRes.error) return { error: sceneBannerRes.error };
      const speakerNameRes = normalizeStringField(
        cut.speakerName,
        GEMINI_LIMITS.maxCutFieldLength,
        "화자 이름"
      );
      if (speakerNameRes.error) return { error: speakerNameRes.error };
      const primaryDialogueRes = normalizeStringField(
        cut.primaryDialogue,
        GEMINI_LIMITS.maxCutFieldLength,
        "기본 대사"
      );
      if (primaryDialogueRes.error) return { error: primaryDialogueRes.error };
      const secondarySpeakerRes = normalizeStringField(
        cut.secondarySpeaker,
        GEMINI_LIMITS.maxCutFieldLength,
        "보조 화자"
      );
      if (secondarySpeakerRes.error) return { error: secondarySpeakerRes.error };
      const secondaryDialogueRes = normalizeStringField(
        cut.secondaryDialogue,
        GEMINI_LIMITS.maxCutFieldLength,
        "보조 대사"
      );
      if (secondaryDialogueRes.error) return { error: secondaryDialogueRes.error };

      cuts.push({
        cutOrder: cut.cutOrder,
        sceneBanner: sceneBannerRes.value,
        speakerName: speakerNameRes.value,
        primaryDialogue: primaryDialogueRes.value,
        secondarySpeaker: secondarySpeakerRes.value,
        secondaryDialogue: secondaryDialogueRes.value,
      });
    }
  }

  return {
    value: {
      title: titleRes.value,
      subtitle: subtitleRes.value,
      categoryLabel: categoryRes.value,
      sourceName: sourceRes.value,
      licenseType: licenseRes.value,
      fullArticleContext: contextRes.value,
      aiSummaryPoints,
      cuts,
    },
  };
}

function getGeminiClient() {
  const apiKey = process.env.GEMINI_API_KEY;
  if (!apiKey) {
    throw new Error(
      "GEMINI_API_KEY가 설정되어 있지 않습니다. Settings > Secrets에서 API 키를 확인해주세요."
    );
  }
  return new GoogleGenAI({
    apiKey,
    httpOptions: {
      headers: {
        "User-Agent": "aistudio-build",
      },
    },
  });
}

app.post("/api/chat", async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  const ipKey = `chat:${req.ip || "local"}`;
  const rate = checkSlidingWindowLimit(
    ipKey,
    GEMINI_LIMITS.chatMaxRequests,
    GEMINI_LIMITS.chatWindowMs
  );
  if (!rate.allowed) {
    res.setHeader("Retry-After", String(rate.retryAfterSec));
    res.status(429).json({
      error: `질문 요청이 너무 많습니다. ${rate.retryAfterSec}초 후 다시 시도해 주세요.`,
    });
    return;
  }

  try {
    const { toon, styleName, history, message } = req.body ?? {};

    const messageRes = normalizeStringField(
      message,
      GEMINI_LIMITS.maxChatMessageLength,
      "질문 내용",
      { required: true }
    );
    if (messageRes.error) {
      res.status(400).json({ error: messageRes.error });
      return;
    }

    const styleNameRes = normalizeStringField(
      styleName,
      GEMINI_LIMITS.maxStyleNameLength,
      "스타일 이름"
    );
    if (styleNameRes.error) {
      res.status(400).json({ error: styleNameRes.error });
      return;
    }

    const toonRes = normalizeToonPayload(toon);
    if (toonRes.error) {
      res.status(400).json({ error: toonRes.error });
      return;
    }

    if (history !== undefined && !Array.isArray(history)) {
      res.status(400).json({ error: "대화 기록 형식이 올바르지 않습니다." });
      return;
    }

    const rawRecentHistory = Array.isArray(history)
      ? history.slice(-GEMINI_LIMITS.maxHistoryItems)
      : [];
    const normalizedHistory = [];
    for (const item of rawRecentHistory) {
      if (!item || typeof item !== "object" || Array.isArray(item)) {
        res.status(400).json({ error: "대화 기록 형식이 올바르지 않습니다." });
        return;
      }
      if (item.role !== "user" && item.role !== "assistant") {
        res.status(400).json({ error: "대화 기록 역할(role)이 올바르지 않습니다." });
        return;
      }
      const textRes = normalizeStringField(
        item.text,
        GEMINI_LIMITS.maxHistoryTextLength,
        "대화 기록 항목",
        { required: true }
      );
      if (textRes.error) {
        res.status(400).json({ error: textRes.error });
        return;
      }
      normalizedHistory.push({ role: item.role, text: textRes.value });
    }

    const normalizedToon = toonRes.value;
    const normalizedStyleName = styleNameRes.value;
    const normalizedMessage = messageRes.value;

    const ai = getGeminiClient();

    const cutsText = normalizedToon.cuts
      .map(
        (c) =>
          `${c.cutOrder}컷 [${c.sceneBanner}]: ${c.speakerName} "${c.primaryDialogue}"` +
          (c.secondaryDialogue ? ` / ${c.secondarySpeaker || "상대"} "${c.secondaryDialogue}"` : "")
      )
      .join("\n");

    const systemInstruction = `당신은 '뉴스툰 (NewsToon)' 플랫폼의 실시간 AI 뉴스 문맥 챗봇 '인턴 쇼판'입니다.
현재 사용자가 보고 있는 4컷 만화 뉴스의 내용과 공공·외신 원문 컨텍스트를 바탕으로 정확하고 친절하게 한국어로 답변하세요.

[현재 뉴스 정보]
- 제목: ${normalizedToon.title}
- 부제: ${normalizedToon.subtitle}
- 분야: ${normalizedToon.categoryLabel}
- 출처: ${normalizedToon.sourceName} (${normalizedToon.licenseType})
- 현재 적용 캐릭터/화풍: ${normalizedStyleName || "뉴스툰 오리지널"}
- 핵심 요약:
${normalizedToon.aiSummaryPoints.map((p, i) => `  ${i + 1}. ${p}`).join("\n")}

[상세 원문 맥락]
${normalizedToon.fullArticleContext}

[4컷 만화 대본]
${cutsText}

[응답 규칙]
1. 뉴스 문맥에 없는 수치를 지어내지 말고, 확인이 필요한 세부 조건(지자체별 공고 등)은 공식 출처 확인을 함께 안내하세요.
2. 답변은 모바일·사이드바에서 읽기 좋게 3~5문장 또는 짧은 핵심 글머리표로 명료하게 정리하세요.
3. 전문 용어나 해외 제도 배경이 나오면 초보자도 바로 이해할 수 있게 쉽게 풀어주세요.`;

    const conversationPrompt = [
      ...normalizedHistory.map((h) => `${h.role === "user" ? "사용자" : "AI 챗봇"}: ${h.text}`),
      `사용자: ${normalizedMessage}`,
    ].join("\n\n");

    const response = await ai.models.generateContent({
      model: "gemini-4-hydrogen",
      contents: conversationPrompt,
      config: {
        systemInstruction,
        thinkingConfig: { thinkingLevel: ThinkingLevel.LOW },
      },
    });

    const reply = response.text?.trim();
    if (!reply) {
      res.status(502).json({ error: "AI 응답을 생성하지 못했습니다. 잠시 후 다시 시도해주세요." });
      return;
    }

    res.json({ reply });
  } catch (err) {
    const msg = err instanceof Error ? err.message : "AI 챗봇 처리 중 오류가 발생했습니다.";
    const status = msg.includes("GEMINI_API_KEY") ? 500 : 502;
    res.status(status).json({ error: msg });
  }
});

app.post("/api/remix", requireUserAuth, async (req, res) => {
  const userRate = checkSlidingWindowLimit(
    `remix:user:${req.userSession.user.id}`,
    GEMINI_LIMITS.remixMaxRequests,
    GEMINI_LIMITS.remixWindowMs
  );
  if (!userRate.allowed) {
    res.setHeader("Retry-After", String(userRate.retryAfterSec));
    res.status(429).json({
      error: `화풍 각색 요청이 너무 많습니다. ${userRate.retryAfterSec}초 후 다시 시도해 주세요.`,
    });
    return;
  }

  const ipRate = checkSlidingWindowLimit(
    `remix:ip:${req.ip || "local"}`,
    GEMINI_LIMITS.remixMaxRequests * 2,
    GEMINI_LIMITS.remixWindowMs
  );
  if (!ipRate.allowed) {
    res.setHeader("Retry-After", String(ipRate.retryAfterSec));
    res.status(429).json({
      error: `화풍 각색 요청이 너무 많습니다. ${ipRate.retryAfterSec}초 후 다시 시도해 주세요.`,
    });
    return;
  }

  try {
    const { toon, styleKey, styleName, toneGuide, customPrompt } = req.body ?? {};

    const styleKeyRes = normalizeStringField(
      styleKey,
      GEMINI_LIMITS.maxStyleKeyLength,
      "스타일 키",
      { required: true }
    );
    if (styleKeyRes.error) {
      res.status(400).json({ error: styleKeyRes.error });
      return;
    }

    const styleNameRes = normalizeStringField(
      styleName,
      GEMINI_LIMITS.maxStyleNameLength,
      "스타일 이름"
    );
    if (styleNameRes.error) {
      res.status(400).json({ error: styleNameRes.error });
      return;
    }

    const toneGuideRes = normalizeStringField(
      toneGuide,
      GEMINI_LIMITS.maxToneGuideLength,
      "말투 가이드"
    );
    if (toneGuideRes.error) {
      res.status(400).json({ error: toneGuideRes.error });
      return;
    }

    const customPromptRes = normalizeStringField(
      customPrompt,
      GEMINI_LIMITS.maxCustomPromptLength,
      "직접 입력 화자"
    );
    if (customPromptRes.error) {
      res.status(400).json({ error: customPromptRes.error });
      return;
    }

    const toonRes = normalizeToonPayload(toon);
    if (toonRes.error) {
      res.status(400).json({ error: toonRes.error });
      return;
    }

    const normalizedToon = toonRes.value;
    const normalizedStyleKey = styleKeyRes.value;
    const normalizedStyleName = styleNameRes.value;
    const normalizedToneGuide = toneGuideRes.value;
    const normalizedCustomPrompt = customPromptRes.value;

    const ai = getGeminiClient();

    const targetPersona = normalizedCustomPrompt
      ? `사용자 커스텀 캐릭터: "${normalizedCustomPrompt}" (저작권 침해 없이 안전하고 개성 있는 화풍·말투로 각색)`
      : `${normalizedStyleName || normalizedStyleKey} — 말투 가이드: ${normalizedToneGuide || "친절하고 생동감 있는 대화체"}`;

    const prompt = `다음 뉴스 기사의 핵심 사실을 정확히 유지하면서, 요청된 캐릭터·화풍의 말투로 4컷 만화(기-승-전-결) 대본을 한국어로 리믹스해주세요.

[원본 뉴스]
제목: ${normalizedToon.title}
부제: ${normalizedToon.subtitle}
출처: ${normalizedToon.sourceName}
요약: ${normalizedToon.aiSummaryPoints.join(" / ")}
상세: ${normalizedToon.fullArticleContext}

[목표 캐릭터 및 말투]
${targetPersona}

[출력 조건]
- 정확히 4개의 컷(cutOrder 1~4)을 생성하세요.
- 각 컷의 primaryDialogue는 32자 이내, secondaryDialogue는 28자 이내로 말풍선에 깔끔하게 들어가도록 짧고 임팩트 있게 작성하세요.
- sceneBanner는 14자 이내의 컷 상단 상황 자막입니다.
- styleDnaNote는 저작권 캐릭터명 없이 화풍·외형 특징을 묘사하는 1줄 한국어 스타일 설명입니다.`;

    const response = await ai.models.generateContent({
      model: "gemini-4-hydrogen",
      contents: prompt,
      config: {
        thinkingConfig: { thinkingLevel: ThinkingLevel.LOW },
        responseMimeType: "application/json",
        responseSchema: {
          type: Type.OBJECT,
          properties: {
            styleDnaNote: {
              type: Type.STRING,
              description: "안전 변환된 캐릭터·화풍 특징 1줄 설명",
            },
            cuts: {
              type: Type.ARRAY,
              items: {
                type: Type.OBJECT,
                properties: {
                  cutOrder: { type: Type.INTEGER },
                  sceneBanner: { type: Type.STRING },
                  speakerName: { type: Type.STRING },
                  primaryDialogue: { type: Type.STRING },
                  secondarySpeaker: { type: Type.STRING },
                  secondaryDialogue: { type: Type.STRING },
                  bubbleType: { type: Type.STRING },
                },
                required: [
                  "cutOrder",
                  "sceneBanner",
                  "speakerName",
                  "primaryDialogue",
                  "secondarySpeaker",
                  "secondaryDialogue",
                  "bubbleType",
                ],
              },
            },
          },
          required: ["styleDnaNote", "cuts"],
        },
      },
    });

    const raw = (response.text ?? "").trim();
    const parsed = JSON.parse(raw);

    if (!parsed || !Array.isArray(parsed.cuts) || parsed.cuts.length !== 4) {
      res.status(502).json({ error: "4컷 대본 생성 형식이 올바르지 않습니다." });
      return;
    }

    res.json(parsed);
  } catch (err) {
    const msg = err instanceof Error ? err.message : "캐릭터 리믹스 생성 중 오류가 발생했습니다.";
    const status = msg.includes("GEMINI_API_KEY") ? 500 : 502;
    res.status(status).json({ error: msg });
  }
});

async function startServer() {
  if (process.env.NODE_ENV !== "production") {
    if (process.argv.includes("--mock-feed")) {
      const { feedMock } = await import("./mocks/feed.js");
      app.use("/api/toons", feedMock);
    }
    const { createServer: createViteServer } = await import("vite");
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: "spa",
    });
    app.use(vite.middlewares);
  } else {
    const distPath = path.resolve(__dirname, "dist");
    app.use(express.static(distPath));
    app.get("*", (_req, res) => {
      res.sendFile(path.join(distPath, "index.html"));
    });
  }

  app.listen(PORT, HOST, () => {
    console.log(`NewsToon server listening on http://${HOST}:${PORT}`);
    if (IS_EXTERNAL_BIND && !getEnvAdminPasscode() && !getEnvAdminSetupToken()) {
      console.warn(
        "External bind detected without ADMIN_PASSCODE or ADMIN_SETUP_TOKEN: /api/admin/auth/setup is disabled."
      );
    }
  });
}

startServer();
