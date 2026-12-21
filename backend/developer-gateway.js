/**
 * VEYRA Developer Gateway & Secure API Key Management Module (Phase 1)
 * Organization: AURA COMMUNITY ACT
 *
 * Security Guarantees:
 * - Developer management routes require a cryptographically verified Firebase Auth ID token
 *   and strictly enforce ownerUid resource ownership.
 * - API keys use high-entropy CSPRNG secrets (`veyra_live_<16-hex-keyId>_<base64url-secret>`).
 * - Only SHA-256 `secretHash` is persisted in Firestore (`developer_api_keys/{keyId}`);
 *   plaintext secrets are returned strictly ONCE on creation or regeneration.
 * - API keys are accepted only via headers (`X-API-Key`, `Authorization: ApiKey ...`,
 *   or `Authorization: Bearer veyra_live_...`), never in query strings.
 * - Constant-time hex comparison verifies API key hashes.
 * - Per-key minute & daily rate limits/quotas are enforced server-side with durable
 *   Firestore usage counters (`developer_api_usage/{keyId}`).
 * - Privacy-safe access logs (`developer_api_logs/{logId}`) store endpoint, status,
 *   latency, result count, and queryLength (never raw secrets or raw user queries).
 * - Search requests delegate directly to the existing `handlePublicSearch` and
 *   `handleSearchSuggest` handlers — zero duplicate search infrastructure.
 */

export const DEVELOPER_KEY_COLLECTION = "developer_api_keys";
export const DEVELOPER_USAGE_COLLECTION = "developer_api_usage";
export const DEVELOPER_LOGS_COLLECTION = "developer_api_logs";

export const DEFAULT_RATE_LIMIT_PER_MINUTE = 60;
export const DEFAULT_QUOTA_PER_DAY = 1000;
export const MAX_ACTIVE_KEYS_PER_USER = 10;
export const MAX_API_KEY_LABEL_LENGTH = 60;

const API_KEY_PATTERN = /^veyra_live_([a-f0-9]{16})_([A-Za-z0-9_-]{32,64})$/;
const KEY_ID_PATTERN = /^[a-f0-9]{16}$/;
const DEFAULT_PUBLIC_BASE_URL = "https://veyra-webmaster-api.auralearning.workers.dev";

function devJsonResponse(body, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
      ...extraHeaders,
    },
  });
}

function bytesToHex(bytes) {
  return [...bytes].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function bytesToBase64Url(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function docToObject(rawDoc) {
  if (!rawDoc) return null;
  if (rawDoc.fields && rawDoc.name) {
    // Safety fallback if a raw REST shape slips through
    return rawDoc;
  }
  return rawDoc;
}

export function sanitizeApiKeyLabel(rawLabel) {
  const cleaned = String(rawLabel || "")
    .replace(/[\u0000-\u001F\u007F]/g, " ")
    .replace(/\s+/g, " ")
    .trim();
  if (cleaned.length < 2 || cleaned.length > MAX_API_KEY_LABEL_LENGTH) {
    return null;
  }
  return cleaned;
}

export function generateApiKeyPair(existingKeyId = null) {
  const keyId =
    existingKeyId && KEY_ID_PATTERN.test(existingKeyId)
      ? existingKeyId
      : bytesToHex(crypto.getRandomValues(new Uint8Array(8)));
  const secretBytes = crypto.getRandomValues(new Uint8Array(32));
  const secretPart = bytesToBase64Url(secretBytes);
  const fullKey = `veyra_live_${keyId}_${secretPart}`;
  const keyPrefix = `veyra_live_${keyId}_${secretPart.slice(0, 6)}...`;
  return { keyId, fullKey, keyPrefix };
}

export function extractApiKeyFromRequest(request) {
  const xApiKey = request.headers.get("X-API-Key")?.trim();
  if (xApiKey) return { source: "header", value: xApiKey };

  const authHeader = request.headers.get("Authorization")?.trim() || "";
  if (authHeader.startsWith("ApiKey ")) {
    const val = authHeader.slice(7).trim();
    if (val) return { source: "header", value: val };
  }
  if (authHeader.startsWith("Bearer ")) {
    const val = authHeader.slice(7).trim();
    if (val.startsWith("veyra_live_")) return { source: "header", value: val };
  }

  // Explicitly reject query-string keys to prevent leaking credentials in URL logs.
  try {
    const url = new URL(request.url);
    if (url.searchParams.has("api_key") || url.searchParams.has("apiKey") || url.searchParams.has("key")) {
      return { source: "query_rejected", value: null };
    }
  } catch {
    // ignore malformed URL
  }
  return { source: "none", value: null };
}

function toSafeKeyMetadata(doc, usageDoc = null) {
  if (!doc) return null;
  const nowIso = new Date().toISOString();
  const currentMinuteBucket = nowIso.slice(0, 16); // YYYY-MM-DDTHH:mm
  const currentDayBucket = nowIso.slice(0, 10); // YYYY-MM-DD
  const rateLimitPerMinute =
    Number.isInteger(doc.rateLimitPerMinute) && doc.rateLimitPerMinute > 0
      ? doc.rateLimitPerMinute
      : DEFAULT_RATE_LIMIT_PER_MINUTE;
  const quotaPerDay =
    Number.isInteger(doc.quotaPerDay) && doc.quotaPerDay > 0
      ? doc.quotaPerDay
      : DEFAULT_QUOTA_PER_DAY;

  const minuteUsed =
    usageDoc && usageDoc.minuteBucket === currentMinuteBucket ? Number(usageDoc.minuteCount || 0) : 0;
  const dayUsed =
    usageDoc && usageDoc.dayBucket === currentDayBucket ? Number(usageDoc.dayCount || 0) : 0;

  return {
    keyId: doc.keyId,
    label: doc.label,
    keyPrefix: doc.keyPrefix,
    status: doc.status || "ACTIVE",
    rateLimitPerMinute,
    quotaPerDay,
    secretVersion: Number.isInteger(doc.secretVersion) ? doc.secretVersion : 1,
    createdAt: doc.createdAt || null,
    updatedAt: doc.updatedAt || null,
    lastUsedAt: doc.lastUsedAt || null,
    revokedAt: doc.revokedAt || null,
    regeneratedAt: doc.regeneratedAt || null,
    totalRequests: Number(usageDoc?.totalRequests || doc.totalRequests || 0),
    requestsThisMinute: minuteUsed,
    requestsToday: dayUsed,
  };
}

function decodeRestDocIfNeeded(raw) {
  if (!raw || !raw.fields) return raw;
  const out = {};
  for (const [k, fv] of Object.entries(raw.fields)) {
    if ("stringValue" in fv) out[k] = fv.stringValue;
    else if ("integerValue" in fv) out[k] = Number(fv.integerValue);
    else if ("doubleValue" in fv) out[k] = Number(fv.doubleValue);
    else if ("booleanValue" in fv) out[k] = Boolean(fv.booleanValue);
    else if ("timestampValue" in fv) out[k] = fv.timestampValue;
    else if ("nullValue" in fv) out[k] = null;
    else out[k] = null;
  }
  return out;
}

function getMinuteAndDayBuckets(nowMs) {
  const iso = new Date(nowMs).toISOString();
  const minuteResetMs = Math.ceil(nowMs / 60_000) * 60_000;
  return {
    iso,
    minuteBucket: iso.slice(0, 16),
    dayBucket: iso.slice(0, 10),
    minuteResetEpochSec: Math.ceil(minuteResetMs / 1000),
    retryAfterSeconds: Math.max(1, Math.ceil((minuteResetMs - nowMs) / 1000)),
  };
}

function buildRateLimitHeaders(rateInfo) {
  return {
    "X-RateLimit-Limit-Minute": String(rateInfo.limitMinute),
    "X-RateLimit-Remaining-Minute": String(Math.max(0, rateInfo.remainingMinute)),
    "X-RateLimit-Limit-Day": String(rateInfo.limitDay),
    "X-RateLimit-Remaining-Day": String(Math.max(0, rateInfo.remainingDay)),
    "X-RateLimit-Reset": String(rateInfo.resetEpochSec),
  };
}

function generateLogId(nowMs) {
  const rand = bytesToHex(crypto.getRandomValues(new Uint8Array(6)));
  return `log_${nowMs}_${rand}`;
}

export async function handleCreateDeveloperKey(request, env, deps) {
  const user = await deps.verifyFirebaseIdToken(request, env);
  if (!user) {
    return devJsonResponse(
      { ok: false, code: "AUTH_REQUIRED", error: "Sign in with a verified VEYRA account to create API keys." },
      401
    );
  }

  let payload = {};
  try {
    payload = await request.json();
  } catch {
    return devJsonResponse(
      { ok: false, code: "INVALID_JSON", error: "Request body must be valid JSON containing a label." },
      400
    );
  }

  const label = sanitizeApiKeyLabel(payload?.label);
  if (!label) {
    return devJsonResponse(
      {
        ok: false,
        code: "INVALID_LABEL",
        error: `API key label must be between 2 and ${MAX_API_KEY_LABEL_LENGTH} characters.`,
      },
      400
    );
  }

  try {
    const db = deps.getDb(env);
    const listRes = await db.listCollection(DEVELOPER_KEY_COLLECTION);
    const existingKeys = (Array.isArray(listRes?.documents) ? listRes.documents : [])
      .map(decodeRestDocIfNeeded)
      .filter((d) => d && d.ownerUid === user.uid);
    const activeCount = existingKeys.filter((d) => d.status === "ACTIVE").length;

    if (activeCount >= MAX_ACTIVE_KEYS_PER_USER) {
      return devJsonResponse(
        {
          ok: false,
          code: "KEY_LIMIT_REACHED",
          error: `Maximum of ${MAX_ACTIVE_KEYS_PER_USER} active API keys per account reached. Revoke an unused key first.`,
        },
        429
      );
    }

    const { keyId, fullKey, keyPrefix } = generateApiKeyPair();
    const secretHash = await deps.sha256Hex(fullKey);
    const nowIso = new Date((deps.nowMs || Date.now)()).toISOString();

    const docData = {
      keyId,
      ownerUid: user.uid,
      ownerEmail: user.email || null,
      label,
      keyPrefix,
      secretHash,
      status: "ACTIVE",
      rateLimitPerMinute: DEFAULT_RATE_LIMIT_PER_MINUTE,
      quotaPerDay: DEFAULT_QUOTA_PER_DAY,
      secretVersion: 1,
      totalRequests: 0,
      createdAt: nowIso,
      updatedAt: nowIso,
      lastUsedAt: null,
      revokedAt: null,
      regeneratedAt: null,
    };

    await db.createDocIfAbsent(DEVELOPER_KEY_COLLECTION, keyId, docData);
    return devJsonResponse(
      {
        ok: true,
        apiKey: fullKey,
        oneTimeSecretNotice:
          "Copy and store this API key securely now. For your protection, it will not be shown again.",
        key: toSafeKeyMetadata(docData, null),
      },
      201
    );
  } catch (err) {
    const status = err?.httpStatus === 403 ? 403 : 500;
    return devJsonResponse(
      {
        ok: false,
        code: status === 403 ? "PERMISSION_DENIED" : "KEY_CREATION_FAILED",
        error: status === 403 ? "Permission denied creating API key." : "Unable to create API key right now.",
      },
      status
    );
  }
}

export async function handleListDeveloperKeys(request, env, deps) {
  const user = await deps.verifyFirebaseIdToken(request, env);
  if (!user) {
    return devJsonResponse(
      { ok: false, code: "AUTH_REQUIRED", error: "Sign in to view your developer API keys." },
      401
    );
  }

  try {
    const db = deps.getDb(env);
    const [keysRes, usageRes] = await Promise.all([
      db.listCollection(DEVELOPER_KEY_COLLECTION),
      db.listCollection(DEVELOPER_USAGE_COLLECTION),
    ]);

    const usageByKeyId = new Map();
    for (const raw of Array.isArray(usageRes?.documents) ? usageRes.documents : []) {
      const u = decodeRestDocIfNeeded(raw);
      if (u?.keyId && u?.ownerUid === user.uid) {
        usageByKeyId.set(u.keyId, u);
      }
    }

    const keys = (Array.isArray(keysRes?.documents) ? keysRes.documents : [])
      .map(decodeRestDocIfNeeded)
      .filter((d) => d && d.ownerUid === user.uid)
      .sort((a, b) => String(b.createdAt || "").localeCompare(String(a.createdAt || "")))
      .map((d) => toSafeKeyMetadata(d, usageByKeyId.get(d.keyId)));

    return devJsonResponse({
      ok: true,
      keys,
      limits: {
        maxActiveKeysPerUser: MAX_ACTIVE_KEYS_PER_USER,
        defaultRateLimitPerMinute: DEFAULT_RATE_LIMIT_PER_MINUTE,
        defaultQuotaPerDay: DEFAULT_QUOTA_PER_DAY,
      },
    });
  } catch (err) {
    const status = err?.httpStatus === 403 ? 403 : 500;
    return devJsonResponse(
      {
        ok: false,
        code: status === 403 ? "PERMISSION_DENIED" : "KEY_LIST_FAILED",
        error: status === 403 ? "Permission denied reading API keys." : "Unable to load API keys right now.",
      },
      status
    );
  }
}

export async function handleRevokeDeveloperKey(request, env, keyId, deps) {
  const user = await deps.verifyFirebaseIdToken(request, env);
  if (!user) {
    return devJsonResponse(
      { ok: false, code: "AUTH_REQUIRED", error: "Sign in to revoke an API key." },
      401
    );
  }
  if (!KEY_ID_PATTERN.test(keyId)) {
    return devJsonResponse({ ok: false, code: "INVALID_KEY_ID", error: "Invalid API key identifier." }, 400);
  }

  try {
    const db = deps.getDb(env);
    const existing = docToObject(await db.getDoc(DEVELOPER_KEY_COLLECTION, keyId));
    if (!existing) {
      return devJsonResponse({ ok: false, code: "KEY_NOT_FOUND", error: "API key not found." }, 404);
    }
    if (existing.ownerUid !== user.uid) {
      return devJsonResponse(
        { ok: false, code: "FORBIDDEN", error: "You do not have permission to revoke this API key." },
        403
      );
    }

    if (existing.status === "REVOKED") {
      return devJsonResponse({ ok: true, key: toSafeKeyMetadata(existing, null), alreadyRevoked: true });
    }

    const nowIso = new Date((deps.nowMs || Date.now)()).toISOString();
    const updates = {
      status: "REVOKED",
      revokedAt: nowIso,
      updatedAt: nowIso,
    };
    const updated = await db.patchDoc(DEVELOPER_KEY_COLLECTION, keyId, updates);
    const merged = { ...existing, ...updates, ...(updated || {}) };
    return devJsonResponse({ ok: true, key: toSafeKeyMetadata(merged, null) });
  } catch (err) {
    const status = err?.httpStatus === 403 ? 403 : 500;
    return devJsonResponse(
      { ok: false, code: "KEY_REVOKE_FAILED", error: "Unable to revoke API key right now." },
      status
    );
  }
}

export async function handleRegenerateDeveloperKey(request, env, keyId, deps) {
  const user = await deps.verifyFirebaseIdToken(request, env);
  if (!user) {
    return devJsonResponse(
      { ok: false, code: "AUTH_REQUIRED", error: "Sign in to regenerate an API key." },
      401
    );
  }
  if (!KEY_ID_PATTERN.test(keyId)) {
    return devJsonResponse({ ok: false, code: "INVALID_KEY_ID", error: "Invalid API key identifier." }, 400);
  }

  try {
    const db = deps.getDb(env);
    const existing = docToObject(await db.getDoc(DEVELOPER_KEY_COLLECTION, keyId));
    if (!existing) {
      return devJsonResponse({ ok: false, code: "KEY_NOT_FOUND", error: "API key not found." }, 404);
    }
    if (existing.ownerUid !== user.uid) {
      return devJsonResponse(
        { ok: false, code: "FORBIDDEN", error: "You do not have permission to regenerate this API key." },
        403
      );
    }
    if (existing.status === "REVOKED") {
      return devJsonResponse(
        {
          ok: false,
          code: "KEY_REVOKED",
          error: "Revoked keys cannot be regenerated. Create a new API key instead.",
        },
        409
      );
    }

    const { fullKey, keyPrefix } = generateApiKeyPair(keyId);
    const secretHash = await deps.sha256Hex(fullKey);
    const nowIso = new Date((deps.nowMs || Date.now)()).toISOString();
    const nextVersion = (Number.isInteger(existing.secretVersion) ? existing.secretVersion : 1) + 1;

    const updates = {
      keyPrefix,
      secretHash,
      secretVersion: nextVersion,
      regeneratedAt: nowIso,
      updatedAt: nowIso,
    };
    await db.patchDoc(DEVELOPER_KEY_COLLECTION, keyId, updates);
    const merged = { ...existing, ...updates };
    return devJsonResponse({
      ok: true,
      apiKey: fullKey,
      oneTimeSecretNotice:
        "Your previous secret has been immediately invalidated. Copy and store this new key securely now.",
      key: toSafeKeyMetadata(merged, null),
    });
  } catch (err) {
    const status = err?.httpStatus === 403 ? 403 : 500;
    return devJsonResponse(
      { ok: false, code: "KEY_REGENERATE_FAILED", error: "Unable to regenerate API key right now." },
      status
    );
  }
}

export async function handleDeveloperUsage(request, env, deps) {
  const user = await deps.verifyFirebaseIdToken(request, env);
  if (!user) {
    return devJsonResponse(
      { ok: false, code: "AUTH_REQUIRED", error: "Sign in to view developer API usage." },
      401
    );
  }

  try {
    const db = deps.getDb(env);
    const nowMs = (deps.nowMs || Date.now)();
    const { dayBucket, minuteBucket } = getMinuteAndDayBuckets(nowMs);
    const [keysRes, usageRes, logsRes] = await Promise.all([
      db.listCollection(DEVELOPER_KEY_COLLECTION),
      db.listCollection(DEVELOPER_USAGE_COLLECTION),
      db.listCollection(DEVELOPER_LOGS_COLLECTION),
    ]);

    const ownKeys = (Array.isArray(keysRes?.documents) ? keysRes.documents : [])
      .map(decodeRestDocIfNeeded)
      .filter((d) => d && d.ownerUid === user.uid);
    const ownKeyIds = new Set(ownKeys.map((k) => k.keyId));

    let totalRequests = 0;
    let requestsToday = 0;
    let requestsThisMinute = 0;
    const usageByKeyId = new Map();

    for (const raw of Array.isArray(usageRes?.documents) ? usageRes.documents : []) {
      const u = decodeRestDocIfNeeded(raw);
      if (u?.keyId && ownKeyIds.has(u.keyId)) {
        usageByKeyId.set(u.keyId, u);
        totalRequests += Number(u.totalRequests || 0);
        if (u.dayBucket === dayBucket) requestsToday += Number(u.dayCount || 0);
        if (u.minuteBucket === minuteBucket) requestsThisMinute += Number(u.minuteCount || 0);
      }
    }

    const recentLogs = (Array.isArray(logsRes?.documents) ? logsRes.documents : [])
      .map(decodeRestDocIfNeeded)
      .filter((l) => l && l.ownerUid === user.uid && ownKeyIds.has(l.keyId))
      .sort((a, b) => String(b.createdAt || "").localeCompare(String(a.createdAt || "")))
      .slice(0, 20)
      .map((l) => ({
        logId: l.logId,
        keyId: l.keyId,
        endpoint: l.endpoint,
        method: l.method,
        statusCode: Number(l.statusCode || 0),
        queryLength: Number(l.queryLength || 0),
        resultCount: Number(l.resultCount || 0),
        latencyMs: Number(l.latencyMs || 0),
        createdAt: l.createdAt || null,
      }));

    const activeKeysCount = ownKeys.filter((k) => k.status === "ACTIVE").length;
    const revokedKeysCount = ownKeys.filter((k) => k.status === "REVOKED").length;

    return devJsonResponse({
      ok: true,
      summary: {
        activeKeysCount,
        revokedKeysCount,
        totalRequests,
        requestsToday,
        requestsThisMinute,
        dailyQuotaPerKey: DEFAULT_QUOTA_PER_DAY,
        rateLimitPerMinutePerKey: DEFAULT_RATE_LIMIT_PER_MINUTE,
      },
      perKey: ownKeys.map((k) => toSafeKeyMetadata(k, usageByKeyId.get(k.keyId))),
      recentLogs,
    });
  } catch (err) {
    const status = err?.httpStatus === 403 ? 403 : 500;
    return devJsonResponse(
      { ok: false, code: "USAGE_FETCH_FAILED", error: "Unable to load API usage statistics right now." },
      status
    );
  }
}

async function authenticateAndConsumeQuota(request, env, deps, endpointLabel) {
  const extracted = extractApiKeyFromRequest(request);
  if (extracted.source === "query_rejected") {
    return {
      errorResponse: devJsonResponse(
        {
          ok: false,
          code: "API_KEY_IN_QUERY_FORBIDDEN",
          error: "Pass your API key in the X-API-Key header or Authorization: ApiKey header, never in the URL query string.",
        },
        400
      ),
    };
  }
  if (!extracted.value) {
    return {
      errorResponse: devJsonResponse(
        {
          ok: false,
          code: "API_KEY_REQUIRED",
          error: "Missing API key. Provide X-API-Key: <key> or Authorization: ApiKey <key>.",
        },
        401
      ),
    };
  }

  const match = API_KEY_PATTERN.exec(extracted.value);
  if (!match) {
    return {
      errorResponse: devJsonResponse(
        { ok: false, code: "INVALID_API_KEY", error: "Invalid VEYRA API key format." },
        401
      ),
    };
  }

  const keyId = match[1];
  const db = deps.getDb(env);
  const keyDoc = docToObject(await db.getDoc(DEVELOPER_KEY_COLLECTION, keyId));
  if (!keyDoc || typeof keyDoc.secretHash !== "string") {
    return {
      errorResponse: devJsonResponse(
        { ok: false, code: "INVALID_API_KEY", error: "Invalid or unrecognized API key." },
        401
      ),
    };
  }

  const suppliedHash = await deps.sha256Hex(extracted.value);
  if (!deps.timingSafeEqualHex(suppliedHash, keyDoc.secretHash)) {
    return {
      errorResponse: devJsonResponse(
        { ok: false, code: "INVALID_API_KEY", error: "Invalid API key credentials." },
        401
      ),
    };
  }

  if (keyDoc.status !== "ACTIVE") {
    return {
      errorResponse: devJsonResponse(
        { ok: false, code: "KEY_REVOKED", error: "This API key has been revoked. Generate a new key in the Developer Portal." },
        403
      ),
    };
  }

  const nowMs = (deps.nowMs || Date.now)();
  const { iso, minuteBucket, dayBucket, minuteResetEpochSec, retryAfterSeconds } =
    getMinuteAndDayBuckets(nowMs);
  const limitMinute =
    Number.isInteger(keyDoc.rateLimitPerMinute) && keyDoc.rateLimitPerMinute > 0
      ? keyDoc.rateLimitPerMinute
      : DEFAULT_RATE_LIMIT_PER_MINUTE;
  const limitDay =
    Number.isInteger(keyDoc.quotaPerDay) && keyDoc.quotaPerDay > 0
      ? keyDoc.quotaPerDay
      : DEFAULT_QUOTA_PER_DAY;

  const existingUsage = docToObject(await db.getDoc(DEVELOPER_USAGE_COLLECTION, keyId));
  const prevMinCount =
    existingUsage && existingUsage.minuteBucket === minuteBucket ? Number(existingUsage.minuteCount || 0) : 0;
  const prevDayCount =
    existingUsage && existingUsage.dayBucket === dayBucket ? Number(existingUsage.dayCount || 0) : 0;
  const prevTotal = Number(existingUsage?.totalRequests || keyDoc.totalRequests || 0);

  if (prevDayCount >= limitDay) {
    const headers = buildRateLimitHeaders({
      limitMinute,
      remainingMinute: Math.max(0, limitMinute - prevMinCount),
      limitDay,
      remainingDay: 0,
      resetEpochSec: minuteResetEpochSec,
    });
    return {
      errorResponse: devJsonResponse(
        {
          ok: false,
          code: "QUOTA_EXCEEDED",
          error: `Daily quota of ${limitDay} requests exceeded for this API key.`,
        },
        429,
        { ...headers, "Retry-After": String(retryAfterSeconds) }
      ),
    };
  }

  if (prevMinCount >= limitMinute) {
    const headers = buildRateLimitHeaders({
      limitMinute,
      remainingMinute: 0,
      limitDay,
      remainingDay: Math.max(0, limitDay - prevDayCount),
      resetEpochSec: minuteResetEpochSec,
    });
    return {
      errorResponse: devJsonResponse(
        {
          ok: false,
          code: "RATE_LIMIT_EXCEEDED",
          error: `Rate limit of ${limitMinute} requests/minute exceeded. Retry in ${retryAfterSeconds}s.`,
        },
        429,
        { ...headers, "Retry-After": String(retryAfterSeconds) }
      ),
    };
  }

  const nextMinCount = prevMinCount + 1;
  const nextDayCount = prevDayCount + 1;
  const nextTotal = prevTotal + 1;

  await db.setDoc(DEVELOPER_USAGE_COLLECTION, keyId, {
    keyId,
    ownerUid: keyDoc.ownerUid,
    minuteBucket,
    minuteCount: nextMinCount,
    dayBucket,
    dayCount: nextDayCount,
    totalRequests: nextTotal,
    lastEndpoint: endpointLabel,
    lastUsedAt: iso,
    updatedAt: iso,
  });

  await db.patchDoc(DEVELOPER_KEY_COLLECTION, keyId, {
    lastUsedAt: iso,
    totalRequests: nextTotal,
    updatedAt: iso,
  });

  return {
    keyDoc,
    db,
    nowMs,
    iso,
    rateLimitHeaders: buildRateLimitHeaders({
      limitMinute,
      remainingMinute: limitMinute - nextMinCount,
      limitDay,
      remainingDay: limitDay - nextDayCount,
      resetEpochSec: minuteResetEpochSec,
    }),
  };
}

async function writeAccessLogSafely(db, { keyDoc, endpoint, method, statusCode, queryLength, resultCount, latencyMs, iso, nowMs }) {
  try {
    const logId = generateLogId(nowMs);
    await db.setDoc(DEVELOPER_LOGS_COLLECTION, logId, {
      logId,
      keyId: keyDoc.keyId,
      ownerUid: keyDoc.ownerUid,
      endpoint,
      method,
      statusCode,
      queryLength,
      resultCount,
      latencyMs,
      createdAt: iso,
    });
  } catch {
    // Non-fatal: logging failure must never break authenticated search responses
  }
}

export async function handleDeveloperSearch(request, env, deps) {
  const startedMs = (deps.nowMs || Date.now)();
  let auth;
  try {
    auth = await authenticateAndConsumeQuota(request, env, deps, "/v1/developer/search");
  } catch {
    return devJsonResponse(
      { ok: false, code: "GATEWAY_AUTH_ERROR", error: "Unable to verify API key credentials right now." },
      500
    );
  }
  if (auth.errorResponse) return auth.errorResponse;

  const url = new URL(request.url);
  const queryLen = (url.searchParams.get("q")?.trim() || "").slice(0, 200).length;

  const delegateUrl = new URL(url.toString());
  delegateUrl.pathname = "/v1/search";
  const delegateReq = new Request(delegateUrl.toString(), { method: "GET" });

  const searchRes = await deps.handlePublicSearch(delegateReq, env);
  const latencyMs = Math.max(0, (deps.nowMs || Date.now)() - startedMs);

  let payload = {};
  try {
    payload = await searchRes.json();
  } catch {
    payload = { error: "Search index response unreadable." };
  }

  const resultCount = Array.isArray(payload?.results) ? payload.results.length : 0;
  await writeAccessLogSafely(auth.db, {
    keyDoc: auth.keyDoc,
    endpoint: "/v1/developer/search",
    method: "GET",
    statusCode: searchRes.status,
    queryLength: queryLen,
    resultCount,
    latencyMs,
    iso: auth.iso,
    nowMs: auth.nowMs,
  });

  if (!searchRes.ok) {
    return devJsonResponse(
      {
        ok: false,
        code: "SEARCH_FAILED",
        error: payload?.error || "Search index query failed.",
      },
      searchRes.status,
      auth.rateLimitHeaders
    );
  }

  return devJsonResponse(
    {
      ok: true,
      apiVersion: "v1",
      ...payload,
    },
    200,
    auth.rateLimitHeaders
  );
}

export async function handleDeveloperSuggest(request, env, deps) {
  const startedMs = (deps.nowMs || Date.now)();
  let auth;
  try {
    auth = await authenticateAndConsumeQuota(request, env, deps, "/v1/developer/search/suggest");
  } catch {
    return devJsonResponse(
      { ok: false, code: "GATEWAY_AUTH_ERROR", error: "Unable to verify API key credentials right now." },
      500
    );
  }
  if (auth.errorResponse) return auth.errorResponse;

  const url = new URL(request.url);
  const queryLen = (url.searchParams.get("q")?.trim() || "").slice(0, 100).length;

  const delegateUrl = new URL(url.toString());
  delegateUrl.pathname = "/v1/search/suggest";
  const delegateReq = new Request(delegateUrl.toString(), { method: "GET" });

  const suggestRes = await deps.handleSearchSuggest(delegateReq, env);
  const latencyMs = Math.max(0, (deps.nowMs || Date.now)() - startedMs);

  let payload = {};
  try {
    payload = await suggestRes.json();
  } catch {
    payload = { error: "Search suggestions response unreadable." };
  }

  const resultCount = Array.isArray(payload?.suggestions) ? payload.suggestions.length : 0;
  await writeAccessLogSafely(auth.db, {
    keyDoc: auth.keyDoc,
    endpoint: "/v1/developer/search/suggest",
    method: "GET",
    statusCode: suggestRes.status,
    queryLength: queryLen,
    resultCount,
    latencyMs,
    iso: auth.iso,
    nowMs: auth.nowMs,
  });

  if (!suggestRes.ok) {
    return devJsonResponse(
      {
        ok: false,
        code: "SUGGEST_FAILED",
        error: payload?.error || "Search suggestions unavailable.",
      },
      suggestRes.status,
      auth.rateLimitHeaders
    );
  }

  return devJsonResponse(
    {
      ok: true,
      apiVersion: "v1",
      ...payload,
    },
    200,
    auth.rateLimitHeaders
  );
}

export function handleDeveloperDocs(request) {
  const origin = (() => {
    try {
      return new URL(request.url).origin;
    } catch {
      return DEFAULT_PUBLIC_BASE_URL;
    }
  })();

  return devJsonResponse({
    ok: true,
    service: "VEYRA Developer Gateway",
    organization: "AURA COMMUNITY ACT",
    apiVersion: "v1",
    baseUrl: origin,
    authentication: {
      developerSearchEndpoints: [
        "X-API-Key: veyra_live_<keyId>_<secret>",
        "Authorization: ApiKey veyra_live_<keyId>_<secret>",
        "Authorization: Bearer veyra_live_<keyId>_<secret>",
      ],
      keyManagementEndpoints: ["Authorization: Bearer <firebase_id_token>"],
      notes: "API keys are never accepted in URL query parameters.",
    },
    rateLimits: {
      perMinutePerKey: DEFAULT_RATE_LIMIT_PER_MINUTE,
      perDayPerKey: DEFAULT_QUOTA_PER_DAY,
      maxActiveKeysPerAccount: MAX_ACTIVE_KEYS_PER_USER,
      headers: [
        "X-RateLimit-Limit-Minute",
        "X-RateLimit-Remaining-Minute",
        "X-RateLimit-Limit-Day",
        "X-RateLimit-Remaining-Day",
        "X-RateLimit-Reset",
      ],
    },
    endpoints: {
      search: {
        method: "GET",
        path: "/v1/developer/search",
        queryParams: {
          q: "Search keywords (1–200 chars)",
          page: "Page number (default 1)",
          limit: "Results per page (1–20, default 10)",
          category: "web (images/news currently return empty honest arrays until indexed)",
          sort: "relevance | newest",
          time: "any_time | past_24_hours | past_week | past_month",
        },
        responseSchema: {
          ok: "boolean",
          apiVersion: "v1",
          query: "string",
          totalResults: "integer",
          page: "integer",
          totalPages: "integer",
          hasNextPage: "boolean",
          results: [
            {
              id: "string",
              title: "string",
              url: "string",
              description: "string",
              snippet: "string",
              domain: "string",
              canonicalUrl: "string",
              wordCount: "integer",
              score: "integer",
              lastCrawledAt: "ISO-8601 string | null",
            },
          ],
        },
      },
      suggest: {
        method: "GET",
        path: "/v1/developer/search/suggest",
        queryParams: { q: "Prefix or partial term (1–100 chars)" },
        responseSchema: {
          ok: "boolean",
          apiVersion: "v1",
          query: "string",
          suggestions: ["string"],
        },
      },
      keyManagement: [
        "POST /v1/developer/keys",
        "GET /v1/developer/keys",
        "POST /v1/developer/keys/{keyId}/revoke",
        "POST /v1/developer/keys/{keyId}/regenerate",
        "GET /v1/developer/usage",
      ],
    },
    browserIntegration: {
      searchUrlTemplate: `${origin}/v1/developer/search?q={searchTerms}&page={startPage?}`,
      openSearchDescriptorUrl: `${origin}/v1/developer/opensearch.xml`,
      publicBrowserNote:
        "For end-user browser address bars that cannot hold secrets, proxy authenticated calls through your backend or use the public /v1/search endpoint.",
    },
    examples: {
      curl: `curl -H "X-API-Key: veyra_live_<keyId>_<secret>" "${origin}/v1/developer/search?q=privacy&limit=10"`,
      kotlinAndroid: `val request = Request.Builder()\n    .url("${origin}/v1/developer/search?q=privacy&limit=10")\n    .header("X-API-Key", BuildConfig.VEYRA_API_KEY)\n    .build()`,
    },
  });
}

export function handleDeveloperOpenSearchXml(request) {
  const origin = (() => {
    try {
      return new URL(request.url).origin;
    } catch {
      return DEFAULT_PUBLIC_BASE_URL;
    }
  })();

  const safeOrigin = origin
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");

  const xml = `<?xml version="1.0" encoding="UTF-8"?>
<OpenSearchDescription xmlns="http://a9.com/-/spec/opensearch/1.1/">
  <ShortName>VEYRA Search</ShortName>
  <Description>Independent web search powered by VEYRA Search and AURA COMMUNITY ACT.</Description>
  <InputEncoding>UTF-8</InputEncoding>
  <Url type="application/json" template="${safeOrigin}/v1/search?q={searchTerms}&amp;page={startPage?}" />
  <Url type="application/x-suggestions+json" template="${safeOrigin}/v1/search/suggest?q={searchTerms}" />
</OpenSearchDescription>`;

  return new Response(xml, {
    status: 200,
    headers: {
      "Content-Type": "application/opensearchdescription+xml; charset=utf-8",
      "Cache-Control": "public, max-age=3600",
      "X-Content-Type-Options": "nosniff",
    },
  });
}
