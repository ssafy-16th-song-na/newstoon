import crypto from "crypto";
import dotenv from "dotenv";
import express from "express";
import path from "path";
import { fileURLToPath } from "url";
import { GoogleGenAI, ThinkingLevel, Type } from "@google/genai";
import { adminProxy } from "./adminProxy.js";

dotenv.config();

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const app = express();
const PORT = Number(process.env.PORT) || 3000;
const HOST = (process.env.HOST || "127.0.0.1").trim() || "127.0.0.1";
app.use(express.json({ limit: "256kb" }));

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

// ============================================================
// Gemini API Rate Limiting & Input Validation
// ============================================================
const GEMINI_LIMITS = {
  remixWindowMs: 60 * 1000,
  remixMaxRequests: 5,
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

async function requireRemixReader(req, res, next) {
  if (mockFeed) return requireUserAuth(req, res, next);
  res.set("Cache-Control", "no-store");
  const token = extractBearerToken(req);
  if (!token) return res.status(401).json({ error: "로그인이 필요합니다." });
  try {
    const response = await fetch("http://127.0.0.1:8080/api/auth/me", {
      headers: { Authorization: "Bearer " + token },
      signal: AbortSignal.timeout(12000), redirect: "error",
    });
    if (response.status === 401) return res.status(401).json({ error: "다시 로그인해 주세요." });
    if (!response.ok) throw new Error();
    const { userId } = await response.json();
    if (!userId) throw new Error();
    req.userSession = { user: { id: userId } };
    next();
  } catch {
    res.status(502).json({ error: "회원 정보를 확인하지 못했습니다." });
  }
}

app.post("/api/remix", requireRemixReader, async (req, res) => {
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
    app.use(express.static(distPath));
    app.get("*", (_req, res) => {
      res.sendFile(path.join(distPath, "index.html"));
    });
  }

  app.listen(PORT, HOST, () => {
    console.log(`NewsToon server listening on http://${HOST}:${PORT}`);
  });
}

startServer();
