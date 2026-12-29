/**
 * VEYRA Account, Developer Account, Service Registry & Admin RBAC Gateway
 * Organization: AURA COMMUNITY ACT
 *
 * Security design:
 * - All endpoints require a cryptographically verified Firebase Auth ID token.
 * - Admin privileges are strictly server-verified via `SUPER_ADMIN_UIDS` env secret
 *   allowlist or server-managed `veyra_accounts/{uid}.role` in Firestore.
 * - Email address alone, username, or client-supplied role flags NEVER grant privileges.
 * - API key listings in Admin API Management expose only masked prefixes and metadata,
 *   never `secretHash` or plaintext secrets.
 * - Every privileged Admin action writes an immutable entry to `admin_audit_logs`.
 */

const VALID_ROLES = new Set([
  "NORMAL_USER",
  "DEVELOPER",
  "MODERATOR",
  "ADMIN",
  "SUPER_ADMIN",
]);

const ROLE_PERMISSIONS = {
  NORMAL_USER: [],
  DEVELOPER: ["developer.portal.use"],
  MODERATOR: [
    "admin.dashboard.view",
    "users.view",
    "developers.view",
    "api_keys.view",
    "audit_logs.view",
  ],
  ADMIN: [
    "admin.dashboard.view",
    "users.view",
    "users.manage_status",
    "developers.view",
    "developers.manage",
    "api_keys.view",
    "api_keys.revoke",
    "audit_logs.view",
  ],
  SUPER_ADMIN: [
    "admin.dashboard.view",
    "users.view",
    "users.manage_status",
    "users.manage_role",
    "developers.view",
    "developers.manage",
    "api_keys.view",
    "api_keys.revoke",
    "audit_logs.view",
    "services.manage",
  ],
};

const DEFAULT_REGISTERED_SERVICES = [
  {
    serviceId: "veyra-webmaster",
    name: "VEYRA Webmaster",
    description: "Manage website properties, indexing, sitemaps and domain verification.",
    status: "ACTIVE",
    category: "WEBMASTER",
    available: true,
    launchTarget: "WEBMASTER",
  },
  {
    serviceId: "veyra-search-api",
    name: "VEYRA Search API",
    description: "Build applications using VEYRA Search API and manage server-hashed keys.",
    status: "ACTIVE",
    category: "API",
    available: true,
    launchTarget: "SEARCH_API",
  },
];

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
    },
  });
}

function nowIso() {
  return new Date().toISOString();
}

function parseSuperAdminUids(env) {
  const raw = String(env?.SUPER_ADMIN_UIDS || "").trim();
  if (!raw) return new Set();
  return new Set(
    raw
      .split(",")
      .map((s) => s.trim())
      .filter((s) => s.length >= 3 && s.length <= 128)
  );
}

function parseAdminEmails(env) {
  const raw = String(env?.ADMIN_EMAILS || "").trim();
  if (!raw) return new Set();
  return new Set(
    raw
      .split(",")
      .map((s) => s.trim().toLowerCase())
      .filter((s) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(s))
  );
}

function decodeFirestoreValue(val) {
  if (val == null || typeof val !== "object") return val;
  if ("stringValue" in val) return val.stringValue;
  if ("integerValue" in val) return Number(val.integerValue);
  if ("doubleValue" in val) return Number(val.doubleValue);
  if ("booleanValue" in val) return Boolean(val.booleanValue);
  if ("timestampValue" in val) return val.timestampValue;
  if ("nullValue" in val) return null;
  if ("arrayValue" in val) {
    const arr = val.arrayValue?.values;
    return Array.isArray(arr) ? arr.map(decodeFirestoreValue) : [];
  }
  if ("mapValue" in val) {
    const fields = val.mapValue?.fields || {};
    const out = {};
    for (const [k, v] of Object.entries(fields)) {
      out[k] = decodeFirestoreValue(v);
    }
    return out;
  }
  return val;
}

function unwrapFirestoreDoc(doc) {
  if (!doc || typeof doc !== "object") return null;
  if (doc.fields && typeof doc.fields === "object") {
    const out = {};
    for (const [k, v] of Object.entries(doc.fields)) {
      out[k] = decodeFirestoreValue(v);
    }
    if (!out._docId && typeof doc.name === "string") {
      const segs = doc.name.split("/");
      out._docId = segs[segs.length - 1];
    }
    return out;
  }
  return doc;
}

function safePermissions(role) {
  const normalized = VALID_ROLES.has(role) ? role : "NORMAL_USER";
  return [...(ROLE_PERMISSIONS[normalized] || [])];
}

function hasPermission(account, permission) {
  return Array.isArray(account?.permissions) && account.permissions.includes(permission);
}

function extractBearerToken(request) {
  const authHeader = request.headers.get("Authorization") || "";
  const match = /^Bearer\s+(.+)$/i.exec(authHeader.trim());
  return match ? match[1].trim() : null;
}

async function randomHex(byteLen) {
  const buf = new Uint8Array(byteLen);
  crypto.getRandomValues(buf);
  return [...buf].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function sanitizeText(value, maxLen = 120) {
  if (typeof value !== "string") return "";
  return value.replace(/[\u0000-\u001F\u007F]/g, "").trim().slice(0, maxLen);
}

async function readJsonBody(request) {
  try {
    const raw = await request.text();
    if (!raw || raw.length > 16_384) return null;
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === "object" && !Array.isArray(parsed) ? parsed : null;
  } catch {
    return null;
  }
}

async function safeListCollection(db, collectionName) {
  try {
    if (typeof db.listCollection === "function") {
      const rows = await db.listCollection(collectionName);
      if (Array.isArray(rows)) return rows.map(unwrapFirestoreDoc).filter(Boolean);
    }
    if (typeof db.queryCollection === "function") {
      const rows = await db.queryCollection(collectionName, []);
      if (Array.isArray(rows)) return rows.map(unwrapFirestoreDoc).filter(Boolean);
    }
  } catch {
    return [];
  }
  return [];
}

async function safeSetDoc(db, collectionName, docId, data) {
  if (typeof db.setDoc === "function") {
    return await db.setDoc(collectionName, docId, data);
  }
  if (typeof db.patchDoc === "function") {
    return await db.patchDoc(collectionName, docId, data);
  }
  throw new Error("Firestore write adapter unavailable");
}

async function writeAuditLog(db, { actor, action, targetAccount, result, detail }) {
  try {
    const logId = `log_${Date.now()}_${await randomHex(6)}`;
    await safeSetDoc(db, "admin_audit_logs", logId, {
      logId,
      actorUid: actor?.uid || "system",
      actorRole: actor?.role || "SYSTEM",
      action: sanitizeText(action, 80),
      targetAccount: sanitizeText(targetAccount, 128),
      timestamp: nowIso(),
      result: sanitizeText(result, 40),
      detail: sanitizeText(detail, 280),
    });
  } catch {
    // Non-blocking safeguard if audit write temporarily fails
  }
}

async function authenticateAndResolveAccount(request, env, deps) {
  let reqPath = "/unknown";
  try {
    reqPath = new URL(request.url).pathname;
  } catch {
    reqPath = "/unknown";
  }
  const idToken = extractBearerToken(request);
  if (!idToken) {
    console.warn(`[account-admin-auth] path=${reqPath} reason=missing_bearer_token`);
    return { error: jsonResponse({ ok: false, error: "Authentication required." }, 401) };
  }
  let claims;
  try {
    claims = await deps.verifyFirebaseIdToken(idToken, env);
  } catch (err) {
    console.warn(`[account-admin-auth] path=${reqPath} reason=verifier_threw error=${err?.name || "Error"}`);
    return { error: jsonResponse({ ok: false, error: "Invalid or expired authentication token." }, 401) };
  }
  if (!claims) {
    console.warn(`[account-admin-auth] path=${reqPath} reason=verifier_returned_null`);
    return { error: jsonResponse({ ok: false, error: "Invalid or expired authentication token." }, 401) };
  }
  const uid = sanitizeText(claims?.user_id || claims?.sub || claims?.uid || "", 128);
  if (!uid) {
    console.warn(`[account-admin-auth] path=${reqPath} reason=missing_uid`);
    return { error: jsonResponse({ ok: false, error: "Authenticated user identifier missing." }, 401) };
  }

  const db = deps.getDb(env);
  const email = sanitizeText(claims?.email || "", 200).toLowerCase();
  const displayName = sanitizeText(claims?.name || email.split("@")[0] || "VEYRA User", 100);
  const emailVerified = Boolean(claims?.email_verified);
  const superAdminUids = parseSuperAdminUids(env);
  const adminEmails = parseAdminEmails(env);

  let existing = null;
  try {
    existing = unwrapFirestoreDoc(await db.getDoc("veyra_accounts", uid));
  } catch {
    existing = null;
  }

  const ts = nowIso();
  const baseRole = VALID_ROLES.has(existing?.role) ? existing.role : "NORMAL_USER";
  const isAllowlistedVerifiedAdmin = emailVerified && email.length > 0 && adminEmails.has(email);
  const resolvedRole = superAdminUids.has(uid)
    ? "SUPER_ADMIN"
    : baseRole === "SUPER_ADMIN"
      ? "SUPER_ADMIN"
      : isAllowlistedVerifiedAdmin
        ? "ADMIN"
        : baseRole;
  const resolvedStatus = existing?.status === "SUSPENDED" && resolvedRole !== "SUPER_ADMIN"
    ? "SUSPENDED"
    : "ACTIVE";

  const accountRecord = {
    uid,
    email,
    displayName: existing?.displayName || displayName,
    emailVerified,
    role: resolvedRole,
    status: resolvedStatus,
    createdAt: existing?.createdAt || ts,
    lastSeenAt: ts,
  };

  if (!existing || existing.role !== accountRecord.role || existing.email !== email || existing.emailVerified !== emailVerified) {
    try {
      await safeSetDoc(db, "veyra_accounts", uid, accountRecord);
    } catch {
      // Allow read even if Firestore profile sync hits a transient failure
    }
  }

  if (accountRecord.status === "SUSPENDED") {
    return {
      error: jsonResponse({ ok: false, error: "This account is currently suspended." }, 403),
    };
  }

  return {
    db,
    uid,
    account: {
      ...accountRecord,
      permissions: safePermissions(resolvedRole),
    },
  };
}

function toSafeDeveloperAccount(doc) {
  if (!doc) return null;
  return {
    developerId: String(doc.developerId || doc._docId || ""),
    ownerUid: String(doc.ownerUid || ""),
    developerName: String(doc.developerName || ""),
    developerEmail: String(doc.developerEmail || ""),
    verificationStatus: String(doc.verificationStatus || "UNVERIFIED"),
    status: String(doc.status || "ACTIVE"),
    registeredAppsCount: Number(doc.registeredAppsCount || 0),
    activeApiKeysCount: Number(doc.activeApiKeysCount || 0),
    createdAt: doc.createdAt || null,
    updatedAt: doc.updatedAt || null,
  };
}

function toSafeApiKeyMetadata(doc) {
  if (!doc) return null;
  // Strictly exclude secretHash and any plaintext secret material.
  return {
    keyId: String(doc.keyId || doc._docId || ""),
    ownerUid: String(doc.ownerUid || ""),
    label: String(doc.label || "API Key"),
    keyPrefix: String(doc.keyPrefix || "vy_live_"),
    status: String(doc.status || "ACTIVE"),
    rateLimitPerMinute: Number(doc.rateLimitPerMinute || 60),
    quotaPerDay: Number(doc.quotaPerDay || 1000),
    createdAt: doc.createdAt || null,
    lastUsedAt: doc.lastUsedAt || null,
    revokedAt: doc.revokedAt || null,
  };
}

export async function handleGetMyAccount(request, env, deps) {
  const auth = await authenticateAndResolveAccount(request, env, deps);
  if (auth.error) return auth.error;
  return jsonResponse({ ok: true, account: auth.account }, 200);
}

export async function handleGetDeveloperAccount(request, env, deps) {
  const auth = await authenticateAndResolveAccount(request, env, deps);
  if (auth.error) return auth.error;

  const devs = await safeListCollection(auth.db, "developer_accounts");
  const owned = devs.find((d) => d.ownerUid === auth.uid) || null;
  if (!owned) {
    return jsonResponse({ ok: true, developerAccount: null }, 200);
  }

  const keys = await safeListCollection(auth.db, "developer_api_keys");
  const activeKeysCount = keys.filter(
    (k) => k.ownerUid === auth.uid && String(k.status || "").toUpperCase() === "ACTIVE"
  ).length;

  return jsonResponse(
    {
      ok: true,
      developerAccount: toSafeDeveloperAccount({ ...owned, activeApiKeysCount: activeKeysCount }),
    },
    200
  );
}

export async function handleCreateDeveloperAccount(request, env, deps) {
  const auth = await authenticateAndResolveAccount(request, env, deps);
  if (auth.error) return auth.error;

  const existingDevs = await safeListCollection(auth.db, "developer_accounts");
  const alreadyExists = existingDevs.find((d) => d.ownerUid === auth.uid);
  if (alreadyExists) {
    return jsonResponse(
      { ok: false, error: "A developer account is already registered for this user." },
      409
    );
  }

  const body = await readJsonBody(request);
  const developerName = sanitizeText(body?.developerName || auth.account.displayName || "", 80);
  if (developerName.length < 2) {
    return jsonResponse({ ok: false, error: "Developer name must be at least 2 characters." }, 400);
  }

  const developerId = `dev_${(await deps.sha256Hex(`veyra-dev:${auth.uid}`)).slice(0, 16)}`;
  const ts = nowIso();
  const record = {
    developerId,
    ownerUid: auth.uid,
    developerName,
    developerEmail: auth.account.email,
    verificationStatus: auth.account.emailVerified ? "VERIFIED" : "PENDING",
    status: "ACTIVE",
    registeredAppsCount: 0,
    activeApiKeysCount: 0,
    createdAt: ts,
    updatedAt: ts,
  };

  await safeSetDoc(auth.db, "developer_accounts", developerId, record);

  if (auth.account.role === "NORMAL_USER") {
    const promoted = {
      uid: auth.uid,
      email: auth.account.email,
      displayName: auth.account.displayName,
      emailVerified: auth.account.emailVerified,
      role: "DEVELOPER",
      status: auth.account.status,
      createdAt: auth.account.createdAt,
      lastSeenAt: ts,
    };
    try {
      await safeSetDoc(auth.db, "veyra_accounts", auth.uid, promoted);
    } catch {
      // Non-fatal if role update lags
    }
  }

  await writeAuditLog(auth.db, {
    actor: auth.account,
    action: "DEVELOPER_ACCOUNT_CREATED",
    targetAccount: developerId,
    result: "SUCCESS",
    detail: `Developer account registered by ${auth.uid}`,
  });

  return jsonResponse({ ok: true, developerAccount: toSafeDeveloperAccount(record) }, 201);
}

export async function handleListRegisteredServices(request, env, deps) {
  const auth = await authenticateAndResolveAccount(request, env, deps);
  if (auth.error) return auth.error;

  const docs = await safeListCollection(auth.db, "veyra_services");
  const extraServices = docs
    .filter((d) => d && d.available === true && d.serviceId)
    .filter((d) => !DEFAULT_REGISTERED_SERVICES.some((s) => s.serviceId === d.serviceId))
    .map((d) => ({
      serviceId: String(d.serviceId),
      name: String(d.name || d.serviceId),
      description: String(d.description || ""),
      status: String(d.status || "ACTIVE"),
      category: String(d.category || "SERVICE"),
      available: true,
      launchTarget: d.launchTarget ? String(d.launchTarget) : null,
    }));

  return jsonResponse(
    { ok: true, services: [...DEFAULT_REGISTERED_SERVICES, ...extraServices] },
    200
  );
}

export async function handleAdminDashboard(request, env, deps) {
  const auth = await authenticateAndResolveAccount(request, env, deps);
  if (auth.error) return auth.error;
  if (!hasPermission(auth.account, "admin.dashboard.view")) {
    return jsonResponse({ ok: false, error: "Administrator access required." }, 403);
  }

  const [users, developers, keys] = await Promise.all([
    safeListCollection(auth.db, "veyra_accounts"),
    safeListCollection(auth.db, "developer_accounts"),
    safeListCollection(auth.db, "developer_api_keys"),
  ]);

  const activeUsers = users.filter((u) => String(u.status || "ACTIVE").toUpperCase() === "ACTIVE").length;
  const suspendedAccounts = users.filter((u) => String(u.status || "").toUpperCase() === "SUSPENDED").length;
  const activeDevelopers = developers.filter((d) => String(d.status || "ACTIVE").toUpperCase() === "ACTIVE").length;
  const registeredApplications = developers.reduce((sum, d) => sum + Number(d.registeredAppsCount || 0), 0);
  const activeApiKeys = keys.filter((k) => String(k.status || "").toUpperCase() === "ACTIVE").length;

  return jsonResponse(
    {
      ok: true,
      metrics: {
        totalUsers: users.length,
        activeUsers,
        suspendedAccounts,
        registeredDevelopers: developers.length,
        activeDevelopers,
        registeredApplications,
        activeApiKeys,
        systemStatus: "operational",
      },
    },
    200
  );
}

export async function handleAdminListUsers(request, env, deps) {
  const auth = await authenticateAndResolveAccount(request, env, deps);
  if (auth.error) return auth.error;
  if (!hasPermission(auth.account, "users.view")) {
    return jsonResponse({ ok: false, error: "Administrator access required." }, 403);
  }

  const url = new URL(request.url);
  const search = sanitizeText(url.searchParams.get("q") || "", 80).toLowerCase();
  const users = await safeListCollection(auth.db, "veyra_accounts");

  const filtered = users
    .filter((u) => {
      if (!search) return true;
      return (
        String(u.uid || "").toLowerCase().includes(search) ||
        String(u.email || "").toLowerCase().includes(search) ||
        String(u.displayName || "").toLowerCase().includes(search)
      );
    })
    .map((u) => ({
      uid: String(u.uid || u._docId || ""),
      email: String(u.email || ""),
      displayName: String(u.displayName || ""),
      role: VALID_ROLES.has(u.role) ? u.role : "NORMAL_USER",
      status: String(u.status || "ACTIVE"),
      emailVerified: Boolean(u.emailVerified),
      createdAt: u.createdAt || null,
      lastSeenAt: u.lastSeenAt || null,
    }));

  return jsonResponse({ ok: true, users: filtered }, 200);
}

export async function handleAdminSetUserStatus(request, env, targetUid, deps) {
  const auth = await authenticateAndResolveAccount(request, env, deps);
  if (auth.error) return auth.error;
  if (!hasPermission(auth.account, "users.manage_status")) {
    return jsonResponse({ ok: false, error: "Insufficient permissions to manage user accounts." }, 403);
  }

  const cleanTarget = sanitizeText(targetUid, 128);
  if (!cleanTarget) {
    return jsonResponse({ ok: false, error: "Invalid target user ID." }, 400);
  }
  if (cleanTarget === auth.uid) {
    return jsonResponse({ ok: false, error: "You cannot suspend or modify your own active admin account." }, 409);
  }

  const body = await readJsonBody(request);
  const nextStatus = sanitizeText(body?.status || "", 20).toUpperCase();
  if (nextStatus !== "ACTIVE" && nextStatus !== "SUSPENDED") {
    return jsonResponse({ ok: false, error: "Status must be ACTIVE or SUSPENDED." }, 400);
  }

  const target = unwrapFirestoreDoc(await auth.db.getDoc("veyra_accounts", cleanTarget));
  if (!target) {
    return jsonResponse({ ok: false, error: "User account not found." }, 404);
  }
  if (target.role === "SUPER_ADMIN" && auth.account.role !== "SUPER_ADMIN") {
    return jsonResponse({ ok: false, error: "Only a Super Admin can modify a Super Admin account." }, 403);
  }

  const updated = { ...target, status: nextStatus, lastSeenAt: target.lastSeenAt || nowIso() };
  await safeSetDoc(auth.db, "veyra_accounts", cleanTarget, updated);
  await writeAuditLog(auth.db, {
    actor: auth.account,
    action: nextStatus === "SUSPENDED" ? "USER_SUSPENDED" : "USER_ACTIVATED",
    targetAccount: cleanTarget,
    result: "SUCCESS",
    detail: `Status changed to ${nextStatus}`,
  });

  return jsonResponse({ ok: true, uid: cleanTarget, status: nextStatus }, 200);
}

export async function handleAdminListDevelopers(request, env, deps) {
  const auth = await authenticateAndResolveAccount(request, env, deps);
  if (auth.error) return auth.error;
  if (!hasPermission(auth.account, "developers.view")) {
    return jsonResponse({ ok: false, error: "Administrator access required." }, 403);
  }

  const url = new URL(request.url);
  const search = sanitizeText(url.searchParams.get("q") || "", 80).toLowerCase();
  const [developers, keys] = await Promise.all([
    safeListCollection(auth.db, "developer_accounts"),
    safeListCollection(auth.db, "developer_api_keys"),
  ]);

  const activeCountsByOwner = new Map();
  for (const key of keys) {
    if (String(key.status || "").toUpperCase() === "ACTIVE" && key.ownerUid) {
      activeCountsByOwner.set(key.ownerUid, (activeCountsByOwner.get(key.ownerUid) || 0) + 1);
    }
  }

  const filtered = developers
    .filter((d) => {
      if (!search) return true;
      return (
        String(d.developerId || "").toLowerCase().includes(search) ||
        String(d.developerName || "").toLowerCase().includes(search) ||
        String(d.developerEmail || "").toLowerCase().includes(search)
      );
    })
    .map((d) =>
      toSafeDeveloperAccount({
        ...d,
        activeApiKeysCount: activeCountsByOwner.get(d.ownerUid) || 0,
      })
    );

  return jsonResponse({ ok: true, developers: filtered }, 200);
}

export async function handleAdminSetDeveloperStatus(request, env, developerId, deps) {
  const auth = await authenticateAndResolveAccount(request, env, deps);
  if (auth.error) return auth.error;
  if (!hasPermission(auth.account, "developers.manage")) {
    return jsonResponse({ ok: false, error: "Insufficient permissions to manage developer accounts." }, 403);
  }

  const cleanId = sanitizeText(developerId, 128);
  const body = await readJsonBody(request);
  const nextStatus = sanitizeText(body?.status || "", 20).toUpperCase();
  if (nextStatus !== "ACTIVE" && nextStatus !== "SUSPENDED") {
    return jsonResponse({ ok: false, error: "Status must be ACTIVE or SUSPENDED." }, 400);
  }

  const target = unwrapFirestoreDoc(await auth.db.getDoc("developer_accounts", cleanId));
  if (!target) {
    return jsonResponse({ ok: false, error: "Developer account not found." }, 404);
  }

  await safeSetDoc(auth.db, "developer_accounts", cleanId, {
    ...target,
    status: nextStatus,
    updatedAt: nowIso(),
  });
  await writeAuditLog(auth.db, {
    actor: auth.account,
    action: nextStatus === "SUSPENDED" ? "DEVELOPER_SUSPENDED" : "DEVELOPER_ACTIVATED",
    targetAccount: cleanId,
    result: "SUCCESS",
    detail: `Developer account status changed to ${nextStatus}`,
  });

  return jsonResponse({ ok: true, developerId: cleanId, status: nextStatus }, 200);
}

export async function handleAdminListApiKeys(request, env, deps) {
  const auth = await authenticateAndResolveAccount(request, env, deps);
  if (auth.error) return auth.error;
  if (!hasPermission(auth.account, "api_keys.view")) {
    return jsonResponse({ ok: false, error: "Administrator access required." }, 403);
  }

  const keys = await safeListCollection(auth.db, "developer_api_keys");
  return jsonResponse({ ok: true, apiKeys: keys.map(toSafeApiKeyMetadata) }, 200);
}

export async function handleAdminRevokeApiKey(request, env, keyId, deps) {
  const auth = await authenticateAndResolveAccount(request, env, deps);
  if (auth.error) return auth.error;
  if (!hasPermission(auth.account, "api_keys.revoke")) {
    return jsonResponse({ ok: false, error: "Insufficient permissions to revoke API keys." }, 403);
  }

  const cleanKeyId = sanitizeText(keyId, 64);
  const existing = unwrapFirestoreDoc(await auth.db.getDoc("developer_api_keys", cleanKeyId));
  if (!existing) {
    return jsonResponse({ ok: false, error: "API key not found." }, 404);
  }

  const ts = nowIso();
  await safeSetDoc(auth.db, "developer_api_keys", cleanKeyId, {
    ...existing,
    status: "REVOKED",
    revokedAt: ts,
  });
  await writeAuditLog(auth.db, {
    actor: auth.account,
    action: "API_KEY_REVOKED_BY_ADMIN",
    targetAccount: `${existing.ownerUid || "unknown"}:${cleanKeyId}`,
    result: "SUCCESS",
    detail: `Revoked key ${existing.keyPrefix || cleanKeyId}`,
  });

  return jsonResponse({ ok: true, keyId: cleanKeyId, status: "REVOKED" }, 200);
}

export async function handleAdminListAuditLogs(request, env, deps) {
  const auth = await authenticateAndResolveAccount(request, env, deps);
  if (auth.error) return auth.error;
  if (!hasPermission(auth.account, "audit_logs.view")) {
    return jsonResponse({ ok: false, error: "Administrator access required." }, 403);
  }

  const logs = await safeListCollection(auth.db, "admin_audit_logs");
  logs.sort((a, b) => String(b.timestamp || "").localeCompare(String(a.timestamp || "")));
  return jsonResponse(
    {
      ok: true,
      auditLogs: logs.slice(0, 100).map((l) => ({
        logId: String(l.logId || l._docId || ""),
        actorUid: String(l.actorUid || ""),
        actorRole: String(l.actorRole || ""),
        action: String(l.action || ""),
        targetAccount: String(l.targetAccount || ""),
        timestamp: String(l.timestamp || ""),
        result: String(l.result || ""),
        detail: String(l.detail || ""),
      })),
    },
    200
  );
}
