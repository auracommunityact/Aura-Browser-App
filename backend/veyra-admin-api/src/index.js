/**
 * VEYRA Browser — Standalone Super Admin API Worker (`veyra-admin-api`).
 *
 * Security guarantees:
 * - Zero hardcoded secrets or tokens.
 * - Cryptographically verifies Google OAuth2 ID tokens and Firebase ID tokens
 *   against official Google JWKS endpoints (issuer, audience, exp, iat, signature,
 *   email_verified === true, exact email match against env.SUPER_ADMIN_EMAIL).
 * - Never trusts a role or identity flag supplied by the Android client.
 * - Replay protection for incoming ID tokens (SHA-256 hash stored in D1).
 * - Short-lived HMAC-SHA256 admin session tokens backed by D1 `admin_sessions`
 *   with revocation & expiration checks and timing-safe signature comparison.
 * - D1-backed rate limiting on auth and admin endpoints.
 * - Parameterized SQL queries everywhere.
 * - Append-only audit logs (reinforced by SQLite triggers in schema.sql).
 * - Restricted CORS (exact allowlist match; never `*` on authenticated routes).
 * - Strict SSRF-safe URL validation; never claims URLs are indexed without
 *   upstream Webmaster API confirmation; never fakes FCM delivery or metrics.
 */

const GOOGLE_JWKS_URL = "https://www.googleapis.com/oauth2/v3/certs";
const FIREBASE_JWKS_URL =
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

const ALLOWED_NOTIFICATION_CATEGORIES = new Set([
  "ANNOUNCEMENT",
  "UPDATE",
  "SECURITY",
  "SUBSCRIPTION",
  "FEATURE",
  "MAINTENANCE",
]);

const ALLOWED_NOTIFICATION_AUDIENCES = new Set([
  "ALL",
  "PREMIUM",
  "FREE",
  "ADMINS",
]);

const ALLOWED_WEBMASTER_ACTIONS = new Set([
  "submit_domain",
  "submit_url",
  "bulk_submit",
  "retry_failed",
  "reindex",
  "remove_url",
]);

const ALLOWED_UPDATE_ACTIONS = new Set(["save_draft", "publish", "unpublish"]);
const ALLOWED_NOTIFICATION_ACTIONS = new Set(["save_draft", "publish"]);

const DEFAULT_ORG_NAME = "AURA COMMUNITY ACT";
const DEFAULT_ROLE = "SUPER_ADMIN";
const DEFAULT_SESSION_TTL_SECONDS = 1800;
const MAX_BULK_URLS = 50;
const MAX_BODY_BYTES = 131072; // 128 KB

const textEncoder = new TextEncoder();
const textDecoder = new TextDecoder();

// In-memory JWKS cache (per isolate, respects Cache-Control max-age up to 1h).
const jwksCache = new Map();

/**
 * Main Worker entry point.
 */
export default {
  async fetch(request, env, ctx = {}) {
    const startMs = Date.now();
    const url = new URL(request.url);
    const pathname = normalizePathname(url.pathname);
    const method = request.method.toUpperCase();

    const corsResult = buildCorsHeaders(request, env);

    // Handle CORS preflight explicitly.
    if (method === "OPTIONS") {
      if (!corsResult.allowed && corsResult.hasOrigin) {
        return jsonResponse(
          { ok: false, error: "origin_not_allowed", message: "Origin is not permitted." },
          403,
          { Vary: "Origin" }
        );
      }
      return new Response(null, {
        status: 204,
        headers: {
          ...corsResult.headers,
          "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
          "Access-Control-Allow-Headers": "Content-Type, Authorization",
          "Access-Control-Max-Age": "600",
        },
      });
    }

    // Reject disallowed browser origins early on all routes except public /health.
    if (pathname !== "/health" && corsResult.hasOrigin && !corsResult.allowed) {
      return jsonResponse(
        { ok: false, error: "origin_not_allowed", message: "Origin is not permitted." },
        403,
        { Vary: "Origin" }
      );
    }

    try {
      // 1. Public health endpoint.
      if (pathname === "/health" && method === "GET") {
        return await handleHealth(env, corsResult.headers);
      }

      // Guard required infrastructure for all stateful endpoints.
      const infraError = checkRequiredInfrastructure(env);
      if (infraError) {
        return jsonResponse(infraError.body, infraError.status, corsResult.headers);
      }

      // 2. Super Admin Google / Firebase ID Token verification & session issuance.
      if (pathname === "/v1/auth/google" && method === "POST") {
        return await handleAuthGoogle(request, env, corsResult.headers);
      }

      // 3. Authenticated /v1/admin/* endpoints.
      if (pathname.startsWith("/v1/admin/")) {
        const auth = await requireSuperAdminSession(request, env);
        if (!auth.ok) {
          return jsonResponse(auth.body, auth.status, corsResult.headers);
        }

        const adminLimit = parsePositiveInt(env.RATE_LIMIT_ADMIN_PER_MINUTE, 120);
        const rateCheck = await enforceRateLimit(
          env.ADMIN_DB,
          `admin:${auth.session.email}`,
          adminLimit,
          60
        );
        if (!rateCheck.allowed) {
          return jsonResponse(
            {
              ok: false,
              error: "rate_limited",
              message: "Too many admin requests. Please try again shortly.",
              retry_after_seconds: rateCheck.retryAfterSeconds,
            },
            429,
            {
              ...corsResult.headers,
              "Retry-After": String(rateCheck.retryAfterSeconds),
            }
          );
        }

        const response = await routeAdminRequest({
          request,
          url,
          pathname,
          method,
          env,
          session: auth.session,
          corsHeaders: corsResult.headers,
          startMs,
        });
        return response;
      }

      return jsonResponse(
        { ok: false, error: "not_found", message: "Endpoint not found." },
        404,
        corsResult.headers
      );
    } catch (err) {
      const safeMessage =
        err instanceof HttpError ? err.message : "An internal server error occurred.";
      const status = err instanceof HttpError ? err.status : 500;
      const code = err instanceof HttpError ? err.code : "internal_error";
      console.error(
        JSON.stringify({
          event: "admin_worker_error",
          path: pathname,
          method,
          status,
          code,
          error_name: err?.name || "Error",
        })
      );
      return jsonResponse(
        { ok: false, error: code, message: safeMessage },
        status,
        corsResult.headers
      );
    }
  },
};

class HttpError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

function normalizePathname(raw) {
  if (!raw || raw === "/") return "/";
  return raw.endsWith("/") ? raw.slice(0, -1) : raw;
}

function jsonResponse(body, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
      "X-Frame-Options": "DENY",
      "Referrer-Policy": "no-referrer",
      ...extraHeaders,
    },
  });
}

function buildCorsHeaders(request, env) {
  const origin = request.headers.get("Origin");
  if (!origin) {
    return { hasOrigin: false, allowed: true, headers: { Vary: "Origin" } };
  }
  const allowlist = parseCsvSet(env.ALLOWED_ORIGINS);
  const allowed = allowlist.has(origin);
  if (!allowed) {
    return { hasOrigin: true, allowed: false, headers: { Vary: "Origin" } };
  }
  return {
    hasOrigin: true,
    allowed: true,
    headers: {
      "Access-Control-Allow-Origin": origin,
      "Access-Control-Allow-Credentials": "false",
      Vary: "Origin",
    },
  };
}

function parseCsvSet(raw) {
  const set = new Set();
  if (typeof raw !== "string") return set;
  for (const part of raw.split(",")) {
    const trimmed = part.trim();
    if (trimmed) set.add(trimmed);
  }
  return set;
}

function parsePositiveInt(raw, fallback) {
  const parsed = Number.parseInt(String(raw ?? ""), 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : fallback;
}

function getSuperAdminEmail(env) {
  return String(env.SUPER_ADMIN_EMAIL || "").trim().toLowerCase();
}

function getOrgName(env) {
  return String(env.ORG_NAME || DEFAULT_ORG_NAME).trim();
}

function checkRequiredInfrastructure(env) {
  if (!env || !env.ADMIN_DB) {
    return {
      status: 503,
      body: {
        ok: false,
        error: "admin_db_unconfigured",
        message: "Admin database binding (ADMIN_DB) is not configured.",
      },
    };
  }
  if (!env.ADMIN_SESSION_SECRET || String(env.ADMIN_SESSION_SECRET).trim().length < 16) {
    return {
      status: 503,
      body: {
        ok: false,
        error: "session_secret_unconfigured",
        message: "ADMIN_SESSION_SECRET must be configured as a Worker secret (min 16 characters).",
      },
    };
  }
  if (!getSuperAdminEmail(env)) {
    return {
      status: 503,
      body: {
        ok: false,
        error: "super_admin_email_unconfigured",
        message: "SUPER_ADMIN_EMAIL environment variable is not configured.",
      },
    };
  }
  return null;
}

async function handleHealth(env, corsHeaders) {
  const dbConfigured = Boolean(env && env.ADMIN_DB);
  const sessionSecretConfigured = Boolean(
    env && env.ADMIN_SESSION_SECRET && String(env.ADMIN_SESSION_SECRET).trim().length >= 16
  );
  const webmasterOverrideConfigured = Boolean(
    env && env.WEBMASTER_ADMIN_SECRET && String(env.WEBMASTER_ADMIN_SECRET).trim().length > 0
  );
  const fcmConfigured = Boolean(
    env &&
      env.FCM_PROJECT_ID &&
      String(env.FCM_PROJECT_ID).trim() &&
      env.FCM_SERVICE_ACCOUNT_JSON &&
      String(env.FCM_SERVICE_ACCOUNT_JSON).trim()
  );

  let dbReachable = false;
  if (dbConfigured) {
    try {
      await env.ADMIN_DB.prepare("SELECT 1 AS ok").first();
      dbReachable = true;
    } catch {
      dbReachable = false;
    }
  }

  return jsonResponse(
    {
      ok: dbConfigured && sessionSecretConfigured && dbReachable,
      service: "veyra-admin-api",
      organization: getOrgName(env),
      version: "1.0.0",
      timestamp: new Date().toISOString(),
      readiness: {
        admin_db_configured: dbConfigured,
        admin_db_reachable: dbReachable,
        session_secret_configured: sessionSecretConfigured,
        webmaster_override_configured: webmasterOverrideConfigured,
        webmaster_service_bound: Boolean(
          env && env.WEBMASTER_SERVICE && typeof env.WEBMASTER_SERVICE.fetch === "function"
        ),
        payments_service_bound: Boolean(
          env && env.PAYMENTS_SERVICE && typeof env.PAYMENTS_SERVICE.fetch === "function"
        ),
        fcm_configured: fcmConfigured,
        super_admin_email_configured: Boolean(getSuperAdminEmail(env)),
      },
    },
    200,
    corsHeaders
  );
}

async function handleAuthGoogle(request, env, corsHeaders) {
  const ipHash = await hashClientIp(request, env.ADMIN_SESSION_SECRET);
  const authLimit = parsePositiveInt(env.RATE_LIMIT_AUTH_PER_MINUTE, 10);
  const rate = await enforceRateLimit(env.ADMIN_DB, `auth:${ipHash}`, authLimit, 60);
  if (!rate.allowed) {
    return jsonResponse(
      {
        ok: false,
        error: "rate_limited",
        message: "Too many authentication attempts. Please wait and try again.",
        retry_after_seconds: rate.retryAfterSeconds,
      },
      429,
      {
        ...corsHeaders,
        "Retry-After": String(rate.retryAfterSeconds),
      }
    );
  }

  const body = await readJsonBody(request);
  const rawToken = typeof body.id_token === "string"
    ? body.id_token.trim()
    : typeof body.idToken === "string"
      ? body.idToken.trim()
      : "";

  if (!rawToken) {
    return jsonResponse(
      { ok: false, error: "missing_id_token", message: "A verified Google or Firebase ID token is required." },
      400,
      corsHeaders
    );
  }

  // Note: We intentionally ignore any role/isAdmin/email fields supplied in the JSON body.
  const verification = await verifyGoogleOrFirebaseIdToken(rawToken, env);
  if (!verification.ok) {
    await writeAuditLog(env.ADMIN_DB, {
      actorEmail: verification.attemptedEmail || "unknown",
      actorRole: "NONE",
      action: "ADMIN_LOGIN",
      targetType: "AUTH",
      targetId: null,
      outcome: "DENIED",
      summary: `Auth token rejected: ${verification.code}`,
      metadata: { reason: verification.code },
      clientIpHash: ipHash,
    });
    return jsonResponse(
      { ok: false, error: verification.code, message: verification.message },
      verification.status,
      corsHeaders
    );
  }

  const claims = verification.claims;
  const verifiedEmail = String(claims.email || "").trim().toLowerCase();
  const superAdminEmail = getSuperAdminEmail(env);

  if (claims.email_verified !== true) {
    await writeAuditLog(env.ADMIN_DB, {
      actorEmail: verifiedEmail || "unknown",
      actorRole: "NONE",
      action: "ADMIN_LOGIN",
      targetType: "AUTH",
      targetId: null,
      outcome: "DENIED",
      summary: "Rejected unverified email during Super Admin login.",
      metadata: { provider: verification.provider },
      clientIpHash: ipHash,
    });
    return jsonResponse(
      { ok: false, error: "email_not_verified", message: "Email address must be verified by Google." },
      403,
      corsHeaders
    );
  }

  if (verifiedEmail !== superAdminEmail) {
    await writeAuditLog(env.ADMIN_DB, {
      actorEmail: verifiedEmail || "unknown",
      actorRole: "USER",
      action: "ADMIN_LOGIN",
      targetType: "AUTH",
      targetId: null,
      outcome: "DENIED",
      summary: "Unauthorized account attempted Super Admin login.",
      metadata: { provider: verification.provider },
      clientIpHash: ipHash,
    });
    return jsonResponse(
      {
        ok: false,
        error: "forbidden_not_super_admin",
        message: "This account is not authorized for Super Admin access.",
      },
      403,
      corsHeaders
    );
  }

  // Single-use replay protection: reject already-exchanged ID tokens.
  const nowSec = Math.floor(Date.now() / 1000);
  const tokenHash = await sha256Hex(rawToken);
  const tokenExp = Number.isFinite(claims.exp) ? Math.floor(claims.exp) : nowSec + 3600;
  const replayCheck = await registerUsedToken(env.ADMIN_DB, tokenHash, nowSec, tokenExp);
  if (!replayCheck.ok) {
    await writeAuditLog(env.ADMIN_DB, {
      actorEmail: verifiedEmail,
      actorRole: DEFAULT_ROLE,
      action: "ADMIN_LOGIN",
      targetType: "AUTH",
      targetId: null,
      outcome: "DENIED",
      summary: "Blocked replayed ID token during Super Admin login.",
      metadata: { provider: verification.provider },
      clientIpHash: ipHash,
    });
    return jsonResponse(
      {
        ok: false,
        error: "token_replayed",
        message: "This authentication token has already been used. Please obtain a fresh token.",
      },
      401,
      corsHeaders
    );
  }

  // Create short-lived D1-backed session + HMAC-SHA256 signed session token.
  const ttl = parsePositiveInt(env.ADMIN_SESSION_TTL_SECONDS, DEFAULT_SESSION_TTL_SECONDS);
  const sessionId = randomId("adm");
  const expiresAt = nowSec + ttl;
  const uid = String(claims.user_id || claims.sub || "").trim() || null;

  await env.ADMIN_DB.prepare(
    `INSERT INTO admin_sessions (session_id, email, uid, role, auth_provider, issued_at, expires_at, revoked_at, client_ip_hash)
     VALUES (?, ?, ?, ?, ?, ?, ?, NULL, ?)`
  )
    .bind(sessionId, verifiedEmail, uid, DEFAULT_ROLE, verification.provider, nowSec, expiresAt, ipHash)
    .run();

  const sessionToken = await signAdminSessionToken(
    {
      sid: sessionId,
      email: verifiedEmail,
      role: DEFAULT_ROLE,
      iat: nowSec,
      exp: expiresAt,
    },
    env.ADMIN_SESSION_SECRET
  );

  await writeAuditLog(env.ADMIN_DB, {
    actorEmail: verifiedEmail,
    actorRole: DEFAULT_ROLE,
    action: "ADMIN_LOGIN",
    targetType: "SESSION",
    targetId: sessionId,
    outcome: "SUCCESS",
    summary: `Super Admin authenticated via ${verification.provider}.`,
    metadata: { provider: verification.provider, expires_at: expiresAt },
    clientIpHash: ipHash,
  });

  return jsonResponse(
    {
      ok: true,
      session_token: sessionToken,
      expires_at: new Date(expiresAt * 1000).toISOString(),
      expires_in_seconds: ttl,
      admin: {
        email: verifiedEmail,
        role: DEFAULT_ROLE,
        organization: getOrgName(env),
        uid,
        auth_provider: verification.provider,
        session_id: sessionId,
      },
    },
    200,
    corsHeaders
  );
}

async function routeAdminRequest({ request, url, pathname, method, env, session, corsHeaders }) {
  if (pathname === "/v1/admin/me" && method === "GET") {
    return jsonResponse(
      {
        ok: true,
        admin: {
          email: session.email,
          role: session.role,
          organization: getOrgName(env),
          uid: session.uid,
          auth_provider: session.auth_provider,
          session_id: session.session_id,
          expires_at: new Date(session.expires_at * 1000).toISOString(),
        },
      },
      200,
      corsHeaders
    );
  }

  if (pathname === "/v1/admin/dashboard" && method === "GET") {
    return await handleDashboard(env, session, corsHeaders);
  }

  if (pathname === "/v1/admin/webmaster/sites" && method === "GET") {
    return await handleWebmasterList(url, env, corsHeaders);
  }

  if (pathname === "/v1/admin/webmaster/index" && method === "POST") {
    return await handleWebmasterIndex(request, env, session, corsHeaders);
  }

  if (pathname === "/v1/admin/updates" && method === "GET") {
    return await handleUpdatesList(url, env, corsHeaders);
  }

  if (pathname === "/v1/admin/updates" && method === "POST") {
    return await handleUpdatesAction(request, env, session, corsHeaders);
  }

  if (pathname === "/v1/admin/notifications" && method === "GET") {
    return await handleNotificationsList(url, env, corsHeaders);
  }

  if (pathname === "/v1/admin/notifications" && method === "POST") {
    return await handleNotificationsAction(request, env, session, corsHeaders);
  }

  if (pathname === "/v1/admin/users" && method === "GET") {
    return await handleUsersList(url, env, corsHeaders);
  }

  if (pathname === "/v1/admin/logs" && method === "GET") {
    return await handleAuditLogsList(url, env, corsHeaders);
  }

  if (pathname === "/v1/admin/invoices" && method === "GET") {
    return await handleInvoicesList(url, env, corsHeaders);
  }

  const invRefundPdfMatch = pathname.match(/^\/v1\/admin\/invoices\/([^/]+)\/refunds\/([^/]+)\/pdf$/);
  if (invRefundPdfMatch && method === "GET") {
    return await handleInvoiceRefundPdf(
      request,
      decodeURIComponent(invRefundPdfMatch[1]),
      decodeURIComponent(invRefundPdfMatch[2]),
      env,
      session,
      corsHeaders
    );
  }

  const invPdfMatch = pathname.match(/^\/v1\/admin\/invoices\/([^/]+)\/pdf$/);
  if (invPdfMatch && method === "GET") {
    return await handleInvoicePdf(
      request,
      decodeURIComponent(invPdfMatch[1]),
      env,
      session,
      corsHeaders
    );
  }

  const invResendMatch = pathname.match(/^\/v1\/admin\/invoices\/([^/]+)\/resend$/);
  if (invResendMatch && method === "POST") {
    return await handleInvoiceResend(
      request,
      decodeURIComponent(invResendMatch[1]),
      env,
      session,
      corsHeaders
    );
  }

  const invDetailMatch = pathname.match(/^\/v1\/admin\/invoices\/([^/]+)$/);
  if (invDetailMatch && method === "GET") {
    return await handleInvoiceDetail(decodeURIComponent(invDetailMatch[1]), env, corsHeaders);
  }

  return jsonResponse(
    { ok: false, error: "not_found", message: "Admin endpoint not found." },
    404,
    corsHeaders
  );
}

async function handleDashboard(env, session, corsHeaders) {
  const [
    submissionStats,
    updateStats,
    notificationStats,
    userStats,
    recentNotificationsRes,
    recentLogsRes,
    webmasterHealth,
    paymentsHealth,
  ] = await Promise.all([
    env.ADMIN_DB.prepare(
      `SELECT
         COUNT(*) AS total,
         SUM(CASE WHEN status = 'INDEXED' THEN 1 ELSE 0 END) AS indexed_count,
         SUM(CASE WHEN status IN ('PENDING_SUBMISSION', 'WEBMASTER_OVERRIDE_NOT_CONFIGURED', 'SUBMITTED') THEN 1 ELSE 0 END) AS pending_count,
         SUM(CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END) AS failed_count
       FROM webmaster_submissions`
    ).first(),
    env.ADMIN_DB.prepare(
      `SELECT
         COUNT(*) AS total,
         SUM(CASE WHEN status = 'PUBLISHED' THEN 1 ELSE 0 END) AS published_count,
         SUM(CASE WHEN status = 'DRAFT' THEN 1 ELSE 0 END) AS draft_count
       FROM app_updates`
    ).first(),
    env.ADMIN_DB.prepare(
      `SELECT
         COUNT(*) AS total,
         SUM(CASE WHEN status = 'PUBLISHED' THEN 1 ELSE 0 END) AS published_count,
         SUM(CASE WHEN status = 'DRAFT' THEN 1 ELSE 0 END) AS draft_count
       FROM notifications`
    ).first(),
    env.ADMIN_DB.prepare(
      `SELECT
         COUNT(*) AS total,
         SUM(CASE WHEN is_premium = 1 THEN 1 ELSE 0 END) AS premium_count
       FROM admin_users_directory`
    ).first(),
    env.ADMIN_DB.prepare(
      `SELECT id, title, category, audience, status, delivery_status, created_at, published_at
       FROM notifications
       ORDER BY created_at DESC
       LIMIT 5`
    ).all(),
    env.ADMIN_DB.prepare(
      `SELECT id, actor_email, action, target_type, target_id, outcome, summary, created_at
       FROM admin_audit_logs
       ORDER BY created_at DESC
       LIMIT 8`
    ).all(),
    probeExternalHealth(env.WEBMASTER_API_BASE_URL, "veyra-webmaster-api", env.WEBMASTER_SERVICE),
    probeExternalHealth(env.PAYMENTS_API_BASE_URL, "veyra-payments-api", env.PAYMENTS_SERVICE),
  ]);

  const latestPublishedUpdate = await env.ADMIN_DB.prepare(
    `SELECT id, version_name, version_code, published_at
     FROM app_updates
     WHERE status = 'PUBLISHED'
     ORDER BY version_code DESC
     LIMIT 1`
  ).first();

  const totalDirectoryUsers = numberOrNull(userStats?.total);
  const hasDirectoryData = totalDirectoryUsers !== null && totalDirectoryUsers > 0;

  return jsonResponse(
    {
      ok: true,
      generated_at: new Date().toISOString(),
      admin: {
        email: session.email,
        role: session.role,
        organization: getOrgName(env),
      },
      app_info: {
        current_version_name: String(env.CURRENT_APP_VERSION_NAME || "1.0.0"),
        current_version_code: parsePositiveInt(env.CURRENT_APP_VERSION_CODE, 1),
        latest_published_update: latestPublishedUpdate
          ? {
              id: latestPublishedUpdate.id,
              version_name: latestPublishedUpdate.version_name,
              version_code: latestPublishedUpdate.version_code,
              published_at: toIso(latestPublishedUpdate.published_at),
            }
          : null,
      },
      // Honest metrics: return null when an upstream source is not connected (never invent stats).
      metrics: {
        total_users: hasDirectoryData ? totalDirectoryUsers : null,
        premium_subscribers: hasDirectoryData ? numberOrNull(userStats?.premium_count) : null,
        users_source_note: hasDirectoryData
          ? "Synced from admin user directory."
          : "No user directory synced yet. Configure USERS_API_BASE_URL + USERS_READ_TOKEN to sync live counts.",
        indexed_pages: numberOrNull(submissionStats?.indexed_count) ?? 0,
        pending_submissions: numberOrNull(submissionStats?.pending_count) ?? 0,
        failed_submissions: numberOrNull(submissionStats?.failed_count) ?? 0,
        total_submissions: numberOrNull(submissionStats?.total) ?? 0,
        published_updates: numberOrNull(updateStats?.published_count) ?? 0,
        draft_updates: numberOrNull(updateStats?.draft_count) ?? 0,
        published_notifications: numberOrNull(notificationStats?.published_count) ?? 0,
        draft_notifications: numberOrNull(notificationStats?.draft_count) ?? 0,
      },
      services: [
        {
          service: "veyra-admin-api",
          base_url: "https://veyra-admin-api.auralearning.workers.dev",
          status: "ONLINE",
          http_status: 200,
          detail: "Active D1-backed Super Admin API",
        },
        webmasterHealth,
        paymentsHealth,
      ],
      integrations: {
        webmaster_override_configured: Boolean(
          env.WEBMASTER_ADMIN_SECRET && String(env.WEBMASTER_ADMIN_SECRET).trim()
        ),
        fcm_configured: Boolean(
          env.FCM_PROJECT_ID &&
            String(env.FCM_PROJECT_ID).trim() &&
            env.FCM_SERVICE_ACCOUNT_JSON &&
            String(env.FCM_SERVICE_ACCOUNT_JSON).trim()
        ),
        users_directory_sync_configured: Boolean(
          env.USERS_API_BASE_URL &&
            String(env.USERS_API_BASE_URL).trim() &&
            env.USERS_READ_TOKEN &&
            String(env.USERS_READ_TOKEN).trim()
        ),
        invoicing_admin_configured: Boolean(
          env.PAYMENTS_ADMIN_SECRET && String(env.PAYMENTS_ADMIN_SECRET).trim()
        ),
      },
      recent_notifications: (recentNotificationsRes.results || []).map(mapNotificationRow),
      recent_activity: (recentLogsRes.results || []).map(mapAuditLogRow),
    },
    200,
    corsHeaders
  );
}

async function handleWebmasterList(url, env, corsHeaders) {
  const limit = Math.min(parsePositiveInt(url.searchParams.get("limit"), 50), 200);
  const statusFilter = String(url.searchParams.get("status") || "").trim().toUpperCase();

  let sitesRes;
  if (statusFilter) {
    sitesRes = await env.ADMIN_DB.prepare(
      `SELECT id, target_type, target_value, normalized_domain, status, upstream_status_code,
              upstream_message, last_action, requested_by, created_at, updated_at
       FROM webmaster_submissions
       WHERE status = ?
       ORDER BY updated_at DESC
       LIMIT ?`
    )
      .bind(statusFilter, limit)
      .all();
  } else {
    sitesRes = await env.ADMIN_DB.prepare(
      `SELECT id, target_type, target_value, normalized_domain, status, upstream_status_code,
              upstream_message, last_action, requested_by, created_at, updated_at
       FROM webmaster_submissions
       ORDER BY updated_at DESC
       LIMIT ?`
    )
      .bind(limit)
      .all();
  }

  const historyRes = await env.ADMIN_DB.prepare(
    `SELECT id, submission_id, target_value, action, result_status, upstream_status_code,
            detail, actor_email, created_at
     FROM webmaster_history
     ORDER BY created_at DESC
     LIMIT 30`
  ).all();

  return jsonResponse(
    {
      ok: true,
      webmaster_override_configured: Boolean(
        env.WEBMASTER_ADMIN_SECRET && String(env.WEBMASTER_ADMIN_SECRET).trim()
      ),
      sites: (sitesRes.results || []).map((row) => ({
        id: row.id,
        target_type: row.target_type,
        target_value: row.target_value,
        normalized_domain: row.normalized_domain,
        status: row.status,
        upstream_status_code: row.upstream_status_code ?? null,
        upstream_message: row.upstream_message || null,
        last_action: row.last_action,
        requested_by: row.requested_by,
        created_at: toIso(row.created_at),
        updated_at: toIso(row.updated_at),
      })),
      history: (historyRes.results || []).map((row) => ({
        id: row.id,
        submission_id: row.submission_id || null,
        target_value: row.target_value,
        action: row.action,
        result_status: row.result_status,
        upstream_status_code: row.upstream_status_code ?? null,
        detail: row.detail || null,
        actor_email: row.actor_email,
        created_at: toIso(row.created_at),
      })),
      note:
        "URLs are only marked INDEXED after the Webmaster API explicitly confirms indexing. Without WEBMASTER_ADMIN_SECRET and opt-in override support on veyra-webmaster-api, submissions are tracked safely as WEBMASTER_OVERRIDE_NOT_CONFIGURED.",
    },
    200,
    corsHeaders
  );
}

async function handleWebmasterIndex(request, env, session, corsHeaders) {
  const body = await readJsonBody(request);
  const action = String(body.action || "").trim().toLowerCase();

  if (!ALLOWED_WEBMASTER_ACTIONS.has(action)) {
    return jsonResponse(
      {
        ok: false,
        error: "invalid_action",
        message: "Supported actions: submit_domain, submit_url, bulk_submit, retry_failed, reindex, remove_url.",
      },
      400,
      corsHeaders
    );
  }

  let targets = [];
  if (action === "submit_domain") {
    const domain = validatePublicDomain(body.domain || body.target);
    targets = [{ type: "domain", value: domain, domain }];
  } else if (action === "submit_url" || action === "reindex" || action === "remove_url") {
    const validated = validatePublicUrlOrExistingTarget(body.url || body.target, action === "remove_url");
    targets = [validated];
  } else if (action === "bulk_submit") {
    const rawList = Array.isArray(body.urls) ? body.urls : [];
    if (rawList.length === 0 || rawList.length > MAX_BULK_URLS) {
      return jsonResponse(
        {
          ok: false,
          error: "invalid_bulk_urls",
          message: `Provide between 1 and ${MAX_BULK_URLS} valid public URLs.`,
        },
        400,
        corsHeaders
      );
    }
    const seen = new Set();
    for (const item of rawList) {
      const validated = validatePublicUrl(item);
      if (!seen.has(validated.value)) {
        seen.add(validated.value);
        targets.push(validated);
      }
    }
  } else if (action === "retry_failed") {
    const targetValue = typeof body.target === "string" && body.target.trim()
      ? body.target.trim()
      : null;
    let failedRows;
    if (targetValue) {
      failedRows = await env.ADMIN_DB.prepare(
        `SELECT target_type, target_value, normalized_domain
         FROM webmaster_submissions
         WHERE target_value = ? AND status IN ('FAILED', 'PENDING_SUBMISSION', 'WEBMASTER_OVERRIDE_NOT_CONFIGURED')`
      )
        .bind(targetValue)
        .all();
    } else {
      failedRows = await env.ADMIN_DB.prepare(
        `SELECT target_type, target_value, normalized_domain
         FROM webmaster_submissions
         WHERE status IN ('FAILED', 'PENDING_SUBMISSION', 'WEBMASTER_OVERRIDE_NOT_CONFIGURED')
         ORDER BY updated_at ASC
         LIMIT 25`
      ).all();
    }
    targets = (failedRows.results || []).map((row) => ({
      type: row.target_type,
      value: row.target_value,
      domain: row.normalized_domain,
    }));
    if (targets.length === 0) {
      return jsonResponse(
        {
          ok: true,
          action,
          processed: 0,
          results: [],
          message: "No failed or pending submissions to retry.",
        },
        200,
        corsHeaders
      );
    }
  }

  const now = Math.floor(Date.now() / 1000);
  const results = [];

  for (const target of targets) {
    const upstream = await forwardToWebmasterAdmin(env, action, target, session.email);
    const id = randomId("wbm");

    // Upsert submission state strictly based on upstream confirmation.
    await env.ADMIN_DB.prepare(
      `INSERT INTO webmaster_submissions (
         id, target_type, target_value, normalized_domain, status,
         upstream_status_code, upstream_message, last_action, requested_by, created_at, updated_at
       )
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
       ON CONFLICT(target_value) DO UPDATE SET
         status = excluded.status,
         upstream_status_code = excluded.upstream_status_code,
         upstream_message = excluded.upstream_message,
         last_action = excluded.last_action,
         requested_by = excluded.requested_by,
         updated_at = excluded.updated_at`
    )
      .bind(
        id,
        target.type,
        target.value,
        target.domain,
        upstream.status,
        upstream.httpStatus,
        upstream.message,
        action,
        session.email,
        now,
        now
      )
      .run();

    const stored = await env.ADMIN_DB.prepare(
      `SELECT id FROM webmaster_submissions WHERE target_value = ?`
    )
      .bind(target.value)
      .first();

    await env.ADMIN_DB.prepare(
      `INSERT INTO webmaster_history (
         id, submission_id, target_value, action, result_status,
         upstream_status_code, detail, actor_email, created_at
       ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`
    )
      .bind(
        randomId("wbh"),
        stored?.id || id,
        target.value,
        action,
        upstream.status,
        upstream.httpStatus,
        upstream.message,
        session.email,
        now
      )
      .run();

    results.push({
      id: stored?.id || id,
      target_type: target.type,
      target_value: target.value,
      status: upstream.status,
      upstream_status_code: upstream.httpStatus,
      message: upstream.message,
      confirmed_indexed: upstream.status === "INDEXED",
    });
  }

  await writeAuditLog(env.ADMIN_DB, {
    actorEmail: session.email,
    actorRole: session.role,
    action: `WEBMASTER_${action.toUpperCase()}`,
    targetType: "WEBMASTER",
    targetId: results.length === 1 ? results[0].id : `batch:${results.length}`,
    outcome: results.some((r) => r.status === "FAILED") ? "FAILED" : "SUCCESS",
    summary: `Executed ${action} for ${results.length} target(s).`,
    metadata: {
      count: results.length,
      statuses: results.reduce((acc, r) => {
        acc[r.status] = (acc[r.status] || 0) + 1;
        return acc;
      }, {}),
    },
    clientIpHash: session.client_ip_hash || null,
  });

  return jsonResponse(
    {
      ok: true,
      action,
      processed: results.length,
      results,
    },
    200,
    corsHeaders
  );
}

async function forwardToWebmasterAdmin(env, action, target, actorEmail) {
  const adminSecret = String(env.WEBMASTER_ADMIN_SECRET || "").trim();
  const baseUrl = String(env.WEBMASTER_API_BASE_URL || "").trim().replace(/\/+$/, "");

  if (!adminSecret || !baseUrl) {
    return {
      status: "WEBMASTER_OVERRIDE_NOT_CONFIGURED",
      httpStatus: null,
      message:
        "Queued in Admin DB. Configure WEBMASTER_ADMIN_SECRET and opt-in override route on veyra-webmaster-api to execute live indexing.",
    };
  }

  const endpoint = `${baseUrl}/v1/admin/webmaster/override`;
  const hasServiceBinding = Boolean(
    env && env.WEBMASTER_SERVICE && typeof env.WEBMASTER_SERVICE.fetch === "function"
  );
  const fetcher = hasServiceBinding
    ? (url, init) => env.WEBMASTER_SERVICE.fetch(url, init)
    : (url, init) => fetch(url, init);
  try {
    const resp = await fetcher(endpoint, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Veyra-Admin-Key": adminSecret,
      },
      body: JSON.stringify({
        action,
        target_type: target.type,
        target_value: target.value,
        domain: target.domain,
        requested_by: actorEmail,
      }),
    });

    const rawText = await resp.text();
    let data = null;
    try {
      data = rawText ? JSON.parse(rawText) : null;
    } catch {
      data = null;
    }
    if (!resp.ok) {
      if (/error\s+code:\s*1042/i.test(rawText)) {
        return {
          status: "FAILED",
          httpStatus: resp.status,
          message:
            "Cloudflare blocked Worker-to-Worker fetch (error 1042). Ensure [[services]] WEBMASTER_SERVICE binding is deployed on veyra-admin-api.",
        };
      }
      if (resp.status === 404 || resp.status === 405) {
        return {
          status: "WEBMASTER_OVERRIDE_NOT_CONFIGURED",
          httpStatus: resp.status,
          message:
            "Upstream Webmaster API does not expose /v1/admin/webmaster/override yet. Existing Webmaster Worker was kept untouched.",
        };
      }
      return {
        status: "FAILED",
        httpStatus: resp.status,
        message: String(data?.message || data?.error || `Webmaster API returned HTTP ${resp.status}.`).slice(0, 300),
      };
    }

    // Only report INDEXED when upstream explicitly confirms indexed === true or status === "INDEXED".
    const upstreamStatus = String(data?.status || "").toUpperCase();
    if (action === "remove_url" && (data?.removed === true || upstreamStatus === "REMOVED")) {
      return {
        status: "REMOVED",
        httpStatus: resp.status,
        message: String(data?.message || "URL removed from Webmaster index.").slice(0, 300),
      };
    }
    if (data?.indexed === true || upstreamStatus === "INDEXED") {
      return {
        status: "INDEXED",
        httpStatus: resp.status,
        message: String(data?.message || "Indexing confirmed by Webmaster API.").slice(0, 300),
      };
    }
    return {
      status: "SUBMITTED",
      httpStatus: resp.status,
      message: String(data?.message || "Accepted by Webmaster API and awaiting indexing confirmation.").slice(0, 300),
    };
  } catch (err) {
    return {
      status: "FAILED",
      httpStatus: null,
      message: `Upstream Webmaster request failed: ${err?.name || "NetworkError"}.`,
    };
  }
}

async function handleUpdatesList(url, env, corsHeaders) {
  const limit = Math.min(parsePositiveInt(url.searchParams.get("limit"), 50), 200);
  const rows = await env.ADMIN_DB.prepare(
    `SELECT id, version_name, version_code, release_notes, apk_download_url, sha256_checksum,
            force_update, min_supported_version_code, status, created_by, published_by,
            created_at, updated_at, published_at
     FROM app_updates
     ORDER BY version_code DESC, updated_at DESC
     LIMIT ?`
  )
    .bind(limit)
    .all();

  return jsonResponse(
    {
      ok: true,
      current_app_version_name: String(env.CURRENT_APP_VERSION_NAME || "1.0.0"),
      current_app_version_code: parsePositiveInt(env.CURRENT_APP_VERSION_CODE, 1),
      updates: (rows.results || []).map(mapUpdateRow),
    },
    200,
    corsHeaders
  );
}

async function handleUpdatesAction(request, env, session, corsHeaders) {
  const body = await readJsonBody(request);
  const action = String(body.action || "save_draft").trim().toLowerCase();

  if (!ALLOWED_UPDATE_ACTIONS.has(action)) {
    return jsonResponse(
      { ok: false, error: "invalid_action", message: "Supported actions: save_draft, publish, unpublish." },
      400,
      corsHeaders
    );
  }

  const now = Math.floor(Date.now() / 1000);

  if (action === "unpublish") {
    const updateId = String(body.id || "").trim();
    if (!updateId) {
      return jsonResponse(
        { ok: false, error: "missing_id", message: "Update ID is required to unpublish." },
        400,
        corsHeaders
      );
    }
    const existing = await env.ADMIN_DB.prepare(`SELECT * FROM app_updates WHERE id = ?`).bind(updateId).first();
    if (!existing) {
      return jsonResponse({ ok: false, error: "not_found", message: "Update record not found." }, 404, corsHeaders);
    }
    await env.ADMIN_DB.prepare(
      `UPDATE app_updates SET status = 'UNPUBLISHED', updated_at = ? WHERE id = ?`
    )
      .bind(now, updateId)
      .run();

    await writeAuditLog(env.ADMIN_DB, {
      actorEmail: session.email,
      actorRole: session.role,
      action: "UPDATE_UNPUBLISHED",
      targetType: "APP_UPDATE",
      targetId: updateId,
      outcome: "SUCCESS",
      summary: `Unpublished update v${existing.version_name} (${existing.version_code}).`,
      clientIpHash: session.client_ip_hash || null,
    });

    const updated = await env.ADMIN_DB.prepare(`SELECT * FROM app_updates WHERE id = ?`).bind(updateId).first();
    return jsonResponse({ ok: true, action, update: mapUpdateRow(updated) }, 200, corsHeaders);
  }

  // Publish an existing draft explicitly by ID without recreating.
  if (action === "publish" && body.id && !body.version_name && !body.apk_download_url) {
    const updateId = String(body.id).trim();
    const existing = await env.ADMIN_DB.prepare(`SELECT * FROM app_updates WHERE id = ?`).bind(updateId).first();
    if (!existing) {
      return jsonResponse({ ok: false, error: "not_found", message: "Draft update not found." }, 404, corsHeaders);
    }
    if (body.confirm_publish !== true) {
      return jsonResponse(
        {
          ok: false,
          error: "confirmation_required",
          message: "Explicit publish confirmation (confirm_publish: true) is required.",
        },
        400,
        corsHeaders
      );
    }
    validateHttpsApkUrl(existing.apk_download_url);
    await env.ADMIN_DB.prepare(
      `UPDATE app_updates SET status = 'PUBLISHED', published_by = ?, published_at = ?, updated_at = ? WHERE id = ?`
    )
      .bind(session.email, now, now, updateId)
      .run();

    await writeAuditLog(env.ADMIN_DB, {
      actorEmail: session.email,
      actorRole: session.role,
      action: "UPDATE_PUBLISHED",
      targetType: "APP_UPDATE",
      targetId: updateId,
      outcome: "SUCCESS",
      summary: `Published update v${existing.version_name} (${existing.version_code}).`,
      metadata: { force_update: Boolean(existing.force_update) },
      clientIpHash: session.client_ip_hash || null,
    });

    const published = await env.ADMIN_DB.prepare(`SELECT * FROM app_updates WHERE id = ?`).bind(updateId).first();
    return jsonResponse({ ok: true, action, update: mapUpdateRow(published) }, 200, corsHeaders);
  }

  // Save draft (never auto-publish).
  const versionName = String(body.version_name || "").trim();
  const versionCode = Number.parseInt(String(body.version_code ?? ""), 10);
  const releaseNotes = String(body.release_notes || "").trim();
  const apkDownloadUrl = String(body.apk_download_url || "").trim();
  const sha256 = body.sha256_checksum ? String(body.sha256_checksum).trim().toLowerCase() : null;
  const forceUpdate = body.force_update === true ? 1 : 0;
  const minSupported =
    body.min_supported_version_code !== undefined && body.min_supported_version_code !== null && body.min_supported_version_code !== ""
      ? Number.parseInt(String(body.min_supported_version_code), 10)
      : null;

  if (!/^\d+\.\d+\.\d+(-[a-zA-Z0-9.-]+)?$/.test(versionName)) {
    return jsonResponse(
      { ok: false, error: "invalid_version_name", message: "Version name must follow semver format (e.g., 1.1.0)." },
      400,
      corsHeaders
    );
  }
  if (!Number.isFinite(versionCode) || versionCode < 1 || versionCode > 999999999) {
    return jsonResponse(
      { ok: false, error: "invalid_version_code", message: "Version code must be a positive integer." },
      400,
      corsHeaders
    );
  }
  if (!releaseNotes || releaseNotes.length > 4000) {
    return jsonResponse(
      { ok: false, error: "invalid_release_notes", message: "Release notes are required (max 4000 characters)." },
      400,
      corsHeaders
    );
  }
  const normalizedApkUrl = validateHttpsApkUrl(apkDownloadUrl);
  if (sha256 && !/^[a-f0-9]{64}$/.test(sha256)) {
    return jsonResponse(
      { ok: false, error: "invalid_sha256", message: "SHA-256 checksum must be 64 hexadecimal characters." },
      400,
      corsHeaders
    );
  }
  if (minSupported !== null && (!Number.isFinite(minSupported) || minSupported < 1 || minSupported > versionCode)) {
    return jsonResponse(
      {
        ok: false,
        error: "invalid_min_supported_version",
        message: "Minimum supported version code must be between 1 and version_code.",
      },
      400,
      corsHeaders
    );
  }

  if (action === "publish" && body.confirm_publish !== true) {
    return jsonResponse(
      {
        ok: false,
        error: "confirmation_required",
        message: "Explicit publish confirmation (confirm_publish: true) is required.",
      },
      400,
      corsHeaders
    );
  }

  // Never auto-publish when action is save_draft.
  const status = action === "publish" ? "PUBLISHED" : "DRAFT";
  const id = typeof body.id === "string" && body.id.trim() ? body.id.trim() : randomId("upd");

  const existingById = await env.ADMIN_DB.prepare(`SELECT id FROM app_updates WHERE id = ?`).bind(id).first();
  if (existingById) {
    await env.ADMIN_DB.prepare(
      `UPDATE app_updates
       SET version_name = ?, version_code = ?, release_notes = ?, apk_download_url = ?,
           sha256_checksum = ?, force_update = ?, min_supported_version_code = ?,
           status = ?, published_by = ?, published_at = ?, updated_at = ?
       WHERE id = ?`
    )
      .bind(
        versionName,
        versionCode,
        releaseNotes,
        normalizedApkUrl,
        sha256,
        forceUpdate,
        minSupported,
        status,
        status === "PUBLISHED" ? session.email : null,
        status === "PUBLISHED" ? now : null,
        now,
        id
      )
      .run();
  } else {
    await env.ADMIN_DB.prepare(
      `INSERT INTO app_updates (
         id, version_name, version_code, release_notes, apk_download_url, sha256_checksum,
         force_update, min_supported_version_code, status, created_by, published_by,
         created_at, updated_at, published_at
       ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
    )
      .bind(
        id,
        versionName,
        versionCode,
        releaseNotes,
        normalizedApkUrl,
        sha256,
        forceUpdate,
        minSupported,
        status,
        session.email,
        status === "PUBLISHED" ? session.email : null,
        now,
        now,
        status === "PUBLISHED" ? now : null
      )
      .run();
  }

  await writeAuditLog(env.ADMIN_DB, {
    actorEmail: session.email,
    actorRole: session.role,
    action: status === "PUBLISHED" ? "UPDATE_PUBLISHED" : "UPDATE_DRAFT_SAVED",
    targetType: "APP_UPDATE",
    targetId: id,
    outcome: "SUCCESS",
    summary:
      status === "PUBLISHED"
        ? `Published update v${versionName} (${versionCode}).`
        : `Saved draft update v${versionName} (${versionCode}).`,
    metadata: { force_update: Boolean(forceUpdate) },
    clientIpHash: session.client_ip_hash || null,
  });

  const row = await env.ADMIN_DB.prepare(`SELECT * FROM app_updates WHERE id = ?`).bind(id).first();
  return jsonResponse({ ok: true, action, update: mapUpdateRow(row) }, 200, corsHeaders);
}

async function handleNotificationsList(url, env, corsHeaders) {
  const limit = Math.min(parsePositiveInt(url.searchParams.get("limit"), 50), 200);
  const notifsRes = await env.ADMIN_DB.prepare(
    `SELECT * FROM notifications ORDER BY created_at DESC LIMIT ?`
  )
    .bind(limit)
    .all();

  const deliveriesRes = await env.ADMIN_DB.prepare(
    `SELECT id, notification_id, channel, audience, status, provider_message_id, error_message, attempted_at
     FROM notification_deliveries
     ORDER BY attempted_at DESC
     LIMIT 50`
  ).all();

  return jsonResponse(
    {
      ok: true,
      fcm_configured: Boolean(
        env.FCM_PROJECT_ID &&
          String(env.FCM_PROJECT_ID).trim() &&
          env.FCM_SERVICE_ACCOUNT_JSON &&
          String(env.FCM_SERVICE_ACCOUNT_JSON).trim()
      ),
      notifications: (notifsRes.results || []).map(mapNotificationRow),
      deliveries: (deliveriesRes.results || []).map((row) => ({
        id: row.id,
        notification_id: row.notification_id,
        channel: row.channel,
        audience: row.audience,
        status: row.status,
        provider_message_id: row.provider_message_id || null,
        error_message: row.error_message || null,
        attempted_at: toIso(row.attempted_at),
      })),
    },
    200,
    corsHeaders
  );
}

async function handleNotificationsAction(request, env, session, corsHeaders) {
  const body = await readJsonBody(request);
  const action = String(body.action || "save_draft").trim().toLowerCase();

  if (!ALLOWED_NOTIFICATION_ACTIONS.has(action)) {
    return jsonResponse(
      { ok: false, error: "invalid_action", message: "Supported actions: save_draft, publish." },
      400,
      corsHeaders
    );
  }

  const now = Math.floor(Date.now() / 1000);

  // Explicit publish of an existing draft by ID.
  if (action === "publish" && body.id && !body.title && !body.message) {
    const notifId = String(body.id).trim();
    if (body.confirm_publish !== true) {
      return jsonResponse(
        {
          ok: false,
          error: "confirmation_required",
          message: "Explicit publish confirmation (confirm_publish: true) is required.",
        },
        400,
        corsHeaders
      );
    }
    const existing = await env.ADMIN_DB.prepare(`SELECT * FROM notifications WHERE id = ?`).bind(notifId).first();
    if (!existing) {
      return jsonResponse({ ok: false, error: "not_found", message: "Draft notification not found." }, 404, corsHeaders);
    }
    if (existing.status === "PUBLISHED") {
      return jsonResponse(
        { ok: true, action, deduplicated: true, notification: mapNotificationRow(existing) },
        200,
        corsHeaders
      );
    }
    const delivery = await dispatchNotificationFcm(env, existing);
    await env.ADMIN_DB.prepare(
      `UPDATE notifications
       SET status = 'PUBLISHED', delivery_status = ?, delivery_detail = ?,
           published_by = ?, published_at = ?, updated_at = ?
       WHERE id = ?`
    )
      .bind(delivery.status, delivery.detail, session.email, now, now, notifId)
      .run();

    await recordDeliveryLog(env.ADMIN_DB, notifId, existing.audience, delivery, now);
    await writeAuditLog(env.ADMIN_DB, {
      actorEmail: session.email,
      actorRole: session.role,
      action: "NOTIFICATION_PUBLISHED",
      targetType: "NOTIFICATION",
      targetId: notifId,
      outcome: delivery.status === "FCM_FAILED" ? "FAILED" : "SUCCESS",
      summary: `Published ${existing.category} notification to ${existing.audience} (${delivery.status}).`,
      clientIpHash: session.client_ip_hash || null,
    });

    const updated = await env.ADMIN_DB.prepare(`SELECT * FROM notifications WHERE id = ?`).bind(notifId).first();
    return jsonResponse(
      { ok: true, action, delivery, notification: mapNotificationRow(updated) },
      200,
      corsHeaders
    );
  }

  const title = String(body.title || "").trim();
  const message = String(body.message || "").trim();
  const category = String(body.category || "").trim().toUpperCase();
  const audience = String(body.audience || "").trim().toUpperCase();
  const actionUrl = body.action_url ? String(body.action_url).trim() : null;
  const idempotencyKey = body.idempotency_key ? String(body.idempotency_key).trim().slice(0, 128) : null;

  if (!title || title.length > 120) {
    return jsonResponse(
      { ok: false, error: "invalid_title", message: "Notification title is required (max 120 characters)." },
      400,
      corsHeaders
    );
  }
  if (!message || message.length > 1000) {
    return jsonResponse(
      { ok: false, error: "invalid_message", message: "Notification message is required (max 1000 characters)." },
      400,
      corsHeaders
    );
  }
  if (!ALLOWED_NOTIFICATION_CATEGORIES.has(category)) {
    return jsonResponse(
      {
        ok: false,
        error: "invalid_category",
        message: "Category must be one of ANNOUNCEMENT, UPDATE, SECURITY, SUBSCRIPTION, FEATURE, MAINTENANCE.",
      },
      400,
      corsHeaders
    );
  }
  if (!ALLOWED_NOTIFICATION_AUDIENCES.has(audience)) {
    return jsonResponse(
      {
        ok: false,
        error: "invalid_audience",
        message: "Audience must be one of ALL, PREMIUM, FREE, ADMINS.",
      },
      400,
      corsHeaders
    );
  }
  const validatedActionUrl = actionUrl ? validatePublicUrl(actionUrl).value : null;

  if (action === "publish" && body.confirm_publish !== true) {
    return jsonResponse(
      {
        ok: false,
        error: "confirmation_required",
        message: "Explicit publish confirmation (confirm_publish: true) is required.",
      },
      400,
      corsHeaders
    );
  }

  // Deduplication check.
  if (idempotencyKey) {
    const dup = await env.ADMIN_DB.prepare(
      `SELECT * FROM notifications WHERE idempotency_key = ?`
    )
      .bind(idempotencyKey)
      .first();
    if (dup) {
      return jsonResponse(
        {
          ok: true,
          action,
          deduplicated: true,
          notification: mapNotificationRow(dup),
        },
        200,
        corsHeaders
      );
    }
  }

  const id = randomId("ntf");
  const status = action === "publish" ? "PUBLISHED" : "DRAFT";
  let delivery = {
    status: "NOT_SENT",
    logStatus: null,
    detail: "Saved as draft. Not delivered.",
    providerMessageId: null,
  };

  if (status === "PUBLISHED") {
    delivery = await dispatchNotificationFcm(env, {
      id,
      title,
      message,
      category,
      audience,
      action_url: validatedActionUrl,
    });
  }

  await env.ADMIN_DB.prepare(
    `INSERT INTO notifications (
       id, idempotency_key, title, message, category, audience, action_url,
       status, delivery_status, delivery_detail, created_by, published_by,
       created_at, updated_at, published_at
     ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
  )
    .bind(
      id,
      idempotencyKey,
      title,
      message,
      category,
      audience,
      validatedActionUrl,
      status,
      delivery.status,
      delivery.detail,
      session.email,
      status === "PUBLISHED" ? session.email : null,
      now,
      now,
      status === "PUBLISHED" ? now : null
    )
    .run();

  if (status === "PUBLISHED") {
    await recordDeliveryLog(env.ADMIN_DB, id, audience, delivery, now);
  }

  await writeAuditLog(env.ADMIN_DB, {
    actorEmail: session.email,
    actorRole: session.role,
    action: status === "PUBLISHED" ? "NOTIFICATION_PUBLISHED" : "NOTIFICATION_DRAFT_SAVED",
    targetType: "NOTIFICATION",
    targetId: id,
    outcome: delivery.status === "FCM_FAILED" ? "FAILED" : "SUCCESS",
    summary:
      status === "PUBLISHED"
        ? `Published ${category} notification to ${audience} (${delivery.status}).`
        : `Saved draft ${category} notification for ${audience}.`,
    clientIpHash: session.client_ip_hash || null,
  });

  const saved = await env.ADMIN_DB.prepare(`SELECT * FROM notifications WHERE id = ?`).bind(id).first();
  return jsonResponse(
    {
      ok: true,
      action,
      deduplicated: false,
      delivery: status === "PUBLISHED" ? delivery : undefined,
      notification: mapNotificationRow(saved),
    },
    200,
    corsHeaders
  );
}

async function dispatchNotificationFcm(env, notification) {
  const projectId = String(env.FCM_PROJECT_ID || "").trim();
  const serviceAccountRaw = String(env.FCM_SERVICE_ACCOUNT_JSON || "").trim();

  // Never fake delivery when FCM isn't configured.
  if (!projectId || !serviceAccountRaw) {
    return {
      status: "PENDING_FCM_CONFIG",
      logStatus: "PENDING_FCM_CONFIG",
      detail:
        "Published in Admin DB. Configure FCM_PROJECT_ID and FCM_SERVICE_ACCOUNT_JSON secrets plus firebase-messaging in Android to dispatch push notifications.",
      providerMessageId: null,
    };
  }

  try {
    const serviceAccount = JSON.parse(serviceAccountRaw);
    const accessToken = await getGoogleServiceAccountAccessToken(
      serviceAccount,
      "https://www.googleapis.com/auth/firebase.messaging"
    );
    const topic = `veyra_${String(notification.audience || "ALL").toLowerCase()}`;
    const fcmUrl = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/messages:send`;

    const resp = await fetch(fcmUrl, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        message: {
          topic,
          notification: {
            title: notification.title,
            body: notification.message,
          },
          data: {
            notification_id: String(notification.id),
            category: String(notification.category),
            audience: String(notification.audience),
            ...(notification.action_url ? { action_url: String(notification.action_url) } : {}),
          },
        },
      }),
    });

    const data = await safeReadJson(resp);
    if (!resp.ok) {
      return {
        status: "FCM_FAILED",
        logStatus: "FAILED",
        detail: `FCM HTTP v1 returned ${resp.status}.`,
        providerMessageId: null,
      };
    }

    return {
      status: "SENT_FCM",
      logStatus: "SENT",
      detail: `Dispatched to FCM topic "${topic}".`,
      providerMessageId: typeof data?.name === "string" ? data.name : null,
    };
  } catch (err) {
    return {
      status: "FCM_FAILED",
      logStatus: "FAILED",
      detail: `FCM dispatch failed: ${err?.name || "Error"}.`,
      providerMessageId: null,
    };
  }
}

async function recordDeliveryLog(db, notificationId, audience, delivery, attemptedAt) {
  await db
    .prepare(
      `INSERT INTO notification_deliveries (
         id, notification_id, channel, audience, status, provider_message_id, error_message, attempted_at
       ) VALUES (?, ?, 'FCM_HTTP_V1', ?, ?, ?, ?, ?)`
    )
    .bind(
      randomId("dlv"),
      notificationId,
      audience,
      delivery.logStatus || "PENDING_FCM_CONFIG",
      delivery.providerMessageId || null,
      delivery.status === "SENT_FCM" ? null : delivery.detail,
      attemptedAt
    )
    .run();
}

async function handleUsersList(url, env, corsHeaders) {
  const query = String(url.searchParams.get("q") || "").trim().toLowerCase();
  const limit = Math.min(parsePositiveInt(url.searchParams.get("limit"), 50), 200);

  let rowsRes;
  if (query) {
    const likePattern = `%${query}%`;
    rowsRes = await env.ADMIN_DB.prepare(
      `SELECT user_id, email, display_name, account_status, is_premium,
              subscription_plan, subscription_status, registered_at, last_seen_at
       FROM admin_users_directory
       WHERE LOWER(email) LIKE ? OR LOWER(COALESCE(display_name, '')) LIKE ? OR LOWER(user_id) LIKE ?
       ORDER BY updated_at DESC
       LIMIT ?`
    )
      .bind(likePattern, likePattern, likePattern, limit)
      .all();
  } else {
    rowsRes = await env.ADMIN_DB.prepare(
      `SELECT user_id, email, display_name, account_status, is_premium,
              subscription_plan, subscription_status, registered_at, last_seen_at
       FROM admin_users_directory
       ORDER BY updated_at DESC
       LIMIT ?`
    )
      .bind(limit)
      .all();
  }

  // Strictly project non-sensitive fields only (zero passwords, tokens, or payment secrets).
  const users = (rowsRes.results || []).map((row) => ({
    user_id: row.user_id,
    email: row.email,
    display_name: row.display_name || null,
    account_status: row.account_status || "ACTIVE",
    is_premium: Boolean(row.is_premium),
    subscription_plan: row.subscription_plan || null,
    subscription_status: row.subscription_status || null,
    registered_at: row.registered_at ? toIso(row.registered_at) : null,
    last_seen_at: row.last_seen_at ? toIso(row.last_seen_at) : null,
  }));

  return jsonResponse(
    {
      ok: true,
      query: query || null,
      count: users.length,
      read_only: true,
      source: users.length > 0 ? "admin_users_directory" : "empty",
      note:
        users.length === 0
          ? "No user records in admin_users_directory yet. Sync user summaries from a trusted backend job without credentials or tokens."
          : "Read-only view. Passwords, tokens, and arbitrary user deletion are disabled by policy.",
      users,
    },
    200,
    corsHeaders
  );
}

async function handleAuditLogsList(url, env, corsHeaders) {
  const limit = Math.min(parsePositiveInt(url.searchParams.get("limit"), 100), 250);
  const actionFilter = String(url.searchParams.get("action") || "").trim().toUpperCase();

  let rowsRes;
  if (actionFilter) {
    rowsRes = await env.ADMIN_DB.prepare(
      `SELECT id, actor_email, actor_role, action, target_type, target_id,
              outcome, summary, metadata_json, created_at
       FROM admin_audit_logs
       WHERE action = ?
       ORDER BY created_at DESC
       LIMIT ?`
    )
      .bind(actionFilter, limit)
      .all();
  } else {
    rowsRes = await env.ADMIN_DB.prepare(
      `SELECT id, actor_email, actor_role, action, target_type, target_id,
              outcome, summary, metadata_json, created_at
       FROM admin_audit_logs
       ORDER BY created_at DESC
       LIMIT ?`
    )
      .bind(limit)
      .all();
  }

  return jsonResponse(
    {
      ok: true,
      immutable: true,
      count: (rowsRes.results || []).length,
      logs: (rowsRes.results || []).map(mapAuditLogRow),
    },
    200,
    corsHeaders
  );
}

// ============================================================================
// Admin Billing / Invoices Proxy Handlers (`veyra-payments-api`)
// ============================================================================

async function callPaymentsAdmin(env, pathWithQuery, init = {}) {
  const adminSecret = String(env.PAYMENTS_ADMIN_SECRET || "").trim();
  if (!adminSecret) {
    throw new HttpError(
      503,
      "invoices_unconfigured",
      "PAYMENTS_ADMIN_SECRET is not configured on veyra-admin-api."
    );
  }
  const baseUrl = String(env.PAYMENTS_API_BASE_URL || "https://veyra-payments-api.auralearning.workers.dev")
    .trim()
    .replace(/\/+$/, "");
  const headers = {
    "X-Internal-Admin-Secret": adminSecret,
    ...(init.headers || {}),
  };
  const fetcher =
    env.PAYMENTS_SERVICE && typeof env.PAYMENTS_SERVICE.fetch === "function"
      ? (u, opts) => env.PAYMENTS_SERVICE.fetch(u, opts)
      : (u, opts) => fetch(u, opts);

  return await fetcher(`${baseUrl}${pathWithQuery}`, {
    ...init,
    headers,
  });
}

async function handleInvoicesList(url, env, corsHeaders) {
  const params = new URLSearchParams();
  const q = url.searchParams.get("q");
  const status = url.searchParams.get("status");
  const limit = url.searchParams.get("limit");
  if (q) params.set("q", q);
  if (status) params.set("status", status);
  if (limit) params.set("limit", limit);
  const qs = params.toString();

  const upstream = await callPaymentsAdmin(env, `/api/admin/invoices${qs ? `?${qs}` : ""}`, {
    method: "GET",
  });
  const data = await safeReadJson(upstream);
  return jsonResponse(
    data || { ok: false, error: "upstream_error", message: "Invalid response from payments service." },
    upstream.status,
    corsHeaders
  );
}

async function handleInvoiceDetail(invoiceId, env, corsHeaders) {
  const upstream = await callPaymentsAdmin(
    env,
    `/api/admin/invoices/${encodeURIComponent(invoiceId)}`,
    { method: "GET" }
  );
  const data = await safeReadJson(upstream);
  return jsonResponse(
    data || { ok: false, error: "upstream_error", message: "Invalid response from payments service." },
    upstream.status,
    corsHeaders
  );
}

async function handleInvoicePdf(request, invoiceId, env, session, corsHeaders) {
  const upstream = await callPaymentsAdmin(
    env,
    `/api/admin/invoices/${encodeURIComponent(invoiceId)}/pdf`,
    { method: "GET" }
  );
  if (!upstream.ok) {
    const errBody = await safeReadJson(upstream);
    return jsonResponse(
      errBody || { ok: false, error: "invoice_pdf_error", message: "Failed to fetch invoice PDF." },
      upstream.status,
      corsHeaders
    );
  }
  const pdfBytes = await upstream.arrayBuffer();
  await writeAuditLog(env.ADMIN_DB, {
    actorEmail: session.email,
    actorRole: session.role,
    action: "INVOICE_PDF_DOWNLOAD",
    targetType: "INVOICE",
    targetId: invoiceId,
    outcome: "SUCCESS",
    summary: `Downloaded invoice PDF ${invoiceId}.`,
    clientIpHash: await hashClientIp(request, env.ADMIN_SESSION_SECRET),
  });
  return new Response(pdfBytes, {
    status: 200,
    headers: {
      "Content-Type": "application/pdf",
      "Content-Disposition":
        upstream.headers.get("Content-Disposition") ||
        `attachment; filename="VEYRA-Invoice-${invoiceId}.pdf"`,
      "Cache-Control": "private, no-store",
      "X-Content-Type-Options": "nosniff",
      "X-Frame-Options": "DENY",
      "Referrer-Policy": "no-referrer",
      ...corsHeaders,
    },
  });
}

async function handleInvoiceRefundPdf(request, invoiceId, refundId, env, session, corsHeaders) {
  const upstream = await callPaymentsAdmin(
    env,
    `/api/admin/invoices/${encodeURIComponent(invoiceId)}/refunds/${encodeURIComponent(refundId)}/pdf`,
    { method: "GET" }
  );
  if (!upstream.ok) {
    const errBody = await safeReadJson(upstream);
    return jsonResponse(
      errBody || { ok: false, error: "refund_pdf_error", message: "Failed to fetch refund receipt PDF." },
      upstream.status,
      corsHeaders
    );
  }
  const pdfBytes = await upstream.arrayBuffer();
  await writeAuditLog(env.ADMIN_DB, {
    actorEmail: session.email,
    actorRole: session.role,
    action: "REFUND_PDF_DOWNLOAD",
    targetType: "INVOICE_REFUND",
    targetId: `${invoiceId}:${refundId}`,
    outcome: "SUCCESS",
    summary: `Downloaded refund receipt PDF ${refundId} for ${invoiceId}.`,
    clientIpHash: await hashClientIp(request, env.ADMIN_SESSION_SECRET),
  });
  return new Response(pdfBytes, {
    status: 200,
    headers: {
      "Content-Type": "application/pdf",
      "Content-Disposition":
        upstream.headers.get("Content-Disposition") ||
        `attachment; filename="VEYRA-Refund-${refundId}.pdf"`,
      "Cache-Control": "private, no-store",
      "X-Content-Type-Options": "nosniff",
      "X-Frame-Options": "DENY",
      "Referrer-Policy": "no-referrer",
      ...corsHeaders,
    },
  });
}

async function handleInvoiceResend(request, invoiceId, env, session, corsHeaders) {
  const upstream = await callPaymentsAdmin(
    env,
    `/api/admin/invoices/${encodeURIComponent(invoiceId)}/resend`,
    { method: "POST" }
  );
  const data = await safeReadJson(upstream);
  await writeAuditLog(env.ADMIN_DB, {
    actorEmail: session.email,
    actorRole: session.role,
    action: "INVOICE_EMAIL_RESEND",
    targetType: "INVOICE",
    targetId: invoiceId,
    outcome: data?.ok ? "SUCCESS" : "PENDING",
    summary: `Resend invoice email requested for ${invoiceId} (${data?.email_delivery_status || "UNKNOWN"}).`,
    metadata: { email_delivery_status: data?.email_delivery_status || null },
    clientIpHash: await hashClientIp(request, env.ADMIN_SESSION_SECRET),
  });
  return jsonResponse(
    data || { ok: false, error: "upstream_error", message: "Invalid response from payments service." },
    upstream.status,
    corsHeaders
  );
}

// ============================================================================
// Authentication, JWT/JWKS Verification, HMAC Sessions & Rate Limiting
// ============================================================================

async function requireSuperAdminSession(request, env) {
  const authHeader = request.headers.get("Authorization") || "";
  if (!authHeader.startsWith("Bearer ")) {
    return {
      ok: false,
      status: 401,
      body: { ok: false, error: "missing_session_token", message: "Authorization Bearer token is required." },
    };
  }
  const token = authHeader.slice(7).trim();
  if (!token) {
    return {
      ok: false,
      status: 401,
      body: { ok: false, error: "missing_session_token", message: "Authorization Bearer token is empty." },
    };
  }

  const verified = await verifyAdminSessionToken(token, env.ADMIN_SESSION_SECRET);
  if (!verified.ok) {
    return {
      ok: false,
      status: 401,
      body: { ok: false, error: verified.code, message: verified.message },
    };
  }

  const payload = verified.payload;
  const nowSec = Math.floor(Date.now() / 1000);
  if (!payload.sid || !payload.email || payload.role !== DEFAULT_ROLE) {
    return {
      ok: false,
      status: 403,
      body: { ok: false, error: "forbidden", message: "Insufficient role for Admin API access." },
    };
  }
  if (String(payload.email).toLowerCase() !== getSuperAdminEmail(env)) {
    return {
      ok: false,
      status: 403,
      body: { ok: false, error: "forbidden", message: "Session account is not authorized as Super Admin." },
    };
  }

  const session = await env.ADMIN_DB.prepare(
    `SELECT session_id, email, uid, role, auth_provider, issued_at, expires_at, revoked_at, client_ip_hash
     FROM admin_sessions
     WHERE session_id = ?`
  )
    .bind(String(payload.sid))
    .first();

  if (!session) {
    return {
      ok: false,
      status: 401,
      body: { ok: false, error: "session_not_found", message: "Admin session does not exist or has expired." },
    };
  }
  if (session.revoked_at !== null && session.revoked_at !== undefined) {
    return {
      ok: false,
      status: 401,
      body: { ok: false, error: "session_revoked", message: "Admin session has been revoked." },
    };
  }
  if (Number(session.expires_at) <= nowSec) {
    return {
      ok: false,
      status: 401,
      body: { ok: false, error: "session_expired", message: "Admin session has expired. Please sign in again." },
    };
  }
  if (
    String(session.email).toLowerCase() !== getSuperAdminEmail(env) ||
    session.role !== DEFAULT_ROLE
  ) {
    return {
      ok: false,
      status: 403,
      body: { ok: false, error: "forbidden", message: "Session role mismatch." },
    };
  }

  return { ok: true, session };
}

async function verifyGoogleOrFirebaseIdToken(idToken, env) {
  const parts = idToken.split(".");
  if (parts.length !== 3) {
    return { ok: false, status: 401, code: "malformed_token", message: "Invalid JWT structure." };
  }

  let header;
  let claims;
  try {
    header = JSON.parse(textDecoder.decode(base64UrlDecode(parts[0])));
    claims = JSON.parse(textDecoder.decode(base64UrlDecode(parts[1])));
  } catch {
    return { ok: false, status: 401, code: "malformed_token", message: "Unable to parse JWT payload." };
  }

  if (header.alg !== "RS256" || typeof header.kid !== "string" || !header.kid) {
    return {
      ok: false,
      status: 401,
      code: "unsupported_algorithm",
      message: "Token must use RS256 signing with a valid key ID.",
    };
  }

  const attemptedEmail = typeof claims.email === "string" ? claims.email.trim().toLowerCase() : null;
  const firebaseProjectId = String(env.FIREBASE_PROJECT_ID || "").trim();
  const googleClientId = String(env.GOOGLE_CLIENT_ID || "").trim();
  const expectedFirebaseIssuer = firebaseProjectId
    ? `https://securetoken.google.com/${firebaseProjectId}`
    : "";

  let provider = null;
  let jwksUrl = null;
  let expectedAuds = [];

  if (claims.iss === expectedFirebaseIssuer && firebaseProjectId) {
    provider = "firebase_id_token";
    jwksUrl = FIREBASE_JWKS_URL;
    expectedAuds = [firebaseProjectId];
  } else if (claims.iss === "https://accounts.google.com" || claims.iss === "accounts.google.com") {
    if (!googleClientId) {
      return {
        ok: false,
        status: 401,
        code: "google_client_id_unconfigured",
        attemptedEmail,
        message: "GOOGLE_CLIENT_ID is not configured on the Admin Worker. Send a Firebase ID token or configure GOOGLE_CLIENT_ID.",
      };
    }
    provider = "google_id_token";
    jwksUrl = GOOGLE_JWKS_URL;
    expectedAuds = parseCsvList(googleClientId);
  } else {
    return {
      ok: false,
      status: 401,
      code: "invalid_issuer",
      attemptedEmail,
      message: "Token issuer is not trusted.",
    };
  }

  const audClaim = String(claims.aud || "");
  if (!expectedAuds.includes(audClaim)) {
    return {
      ok: false,
      status: 401,
      code: "invalid_audience",
      attemptedEmail,
      message: "Token audience does not match this application.",
    };
  }

  const nowSec = Math.floor(Date.now() / 1000);
  const skew = 60;
  if (!Number.isFinite(claims.exp) || claims.exp <= nowSec - skew) {
    return { ok: false, status: 401, code: "token_expired", attemptedEmail, message: "Token has expired." };
  }
  if (!Number.isFinite(claims.iat) || claims.iat > nowSec + skew) {
    return { ok: false, status: 401, code: "invalid_iat", attemptedEmail, message: "Token issued-at timestamp is invalid." };
  }
  if (typeof claims.sub !== "string" || !claims.sub.trim()) {
    return { ok: false, status: 401, code: "invalid_subject", attemptedEmail, message: "Token subject is missing." };
  }

  const jwk = await findJwkByKid(jwksUrl, header.kid);
  if (!jwk) {
    return {
      ok: false,
      status: 401,
      code: "signing_key_not_found",
      attemptedEmail,
      message: "Signing key could not be verified.",
    };
  }

  const key = await crypto.subtle.importKey(
    "jwk",
    jwk,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"]
  );
  const signingInput = textEncoder.encode(`${parts[0]}.${parts[1]}`);
  const signatureBytes = base64UrlDecode(parts[2]);
  const validSig = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", key, signatureBytes, signingInput);
  if (!validSig) {
    return {
      ok: false,
      status: 401,
      code: "invalid_signature",
      attemptedEmail,
      message: "Token signature verification failed.",
    };
  }

  return { ok: true, provider, claims };
}

function parseCsvList(raw) {
  return String(raw || "")
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
}

async function findJwkByKid(jwksUrl, kid) {
  const now = Date.now();
  const cached = jwksCache.get(jwksUrl);
  if (cached && cached.expiresAt > now) {
    const match = cached.keys.find((k) => k.kid === kid);
    if (match) return match;
  }

  const resp = await fetch(jwksUrl, { cf: { cacheTtl: 300 } });
  if (!resp.ok) {
    throw new HttpError(503, "jwks_unavailable", "Unable to fetch Google signing keys.");
  }
  const data = await resp.json();
  const keys = Array.isArray(data?.keys) ? data.keys : [];
  const cacheControl = resp.headers.get("Cache-Control") || "";
  const maxAgeMatch = cacheControl.match(/max-age=(\d+)/i);
  const maxAgeSec = maxAgeMatch ? Math.min(Number.parseInt(maxAgeMatch[1], 10), 3600) : 300;
  jwksCache.set(jwksUrl, { keys, expiresAt: now + maxAgeSec * 1000 });
  return keys.find((k) => k.kid === kid) || null;
}

async function signAdminSessionToken(payload, secret) {
  const headerB64 = base64UrlEncode(textEncoder.encode(JSON.stringify({ alg: "HS256", typ: "JWT" })));
  const payloadB64 = base64UrlEncode(textEncoder.encode(JSON.stringify(payload)));
  const signingInput = `${headerB64}.${payloadB64}`;
  const hmacKey = await importHmacKey(secret);
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", hmacKey, textEncoder.encode(signingInput)));
  return `${signingInput}.${base64UrlEncode(sig)}`;
}

async function verifyAdminSessionToken(token, secret) {
  const parts = String(token || "").split(".");
  if (parts.length !== 3) {
    return { ok: false, code: "malformed_session_token", message: "Invalid session token format." };
  }
  const signingInput = `${parts[0]}.${parts[1]}`;
  const hmacKey = await importHmacKey(secret);
  const expectedSig = new Uint8Array(
    await crypto.subtle.sign("HMAC", hmacKey, textEncoder.encode(signingInput))
  );
  let actualSig;
  try {
    actualSig = base64UrlDecode(parts[2]);
  } catch {
    return { ok: false, code: "malformed_session_token", message: "Invalid session token encoding." };
  }
  if (!timingSafeEqualBytes(expectedSig, actualSig)) {
    return { ok: false, code: "invalid_session_signature", message: "Invalid session token signature." };
  }
  let payload;
  try {
    payload = JSON.parse(textDecoder.decode(base64UrlDecode(parts[1])));
  } catch {
    return { ok: false, code: "malformed_session_token", message: "Invalid session token payload." };
  }
  const nowSec = Math.floor(Date.now() / 1000);
  if (!Number.isFinite(payload.exp) || payload.exp <= nowSec) {
    return { ok: false, code: "session_expired", message: "Admin session has expired." };
  }
  return { ok: true, payload };
}

async function importHmacKey(secret) {
  return crypto.subtle.importKey(
    "raw",
    textEncoder.encode(String(secret)),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign", "verify"]
  );
}

function timingSafeEqualBytes(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a[i] ^ b[i];
  }
  return diff === 0;
}

async function registerUsedToken(db, tokenHash, nowSec, expiresAt) {
  await db.prepare(`DELETE FROM admin_used_tokens WHERE expires_at <= ?`).bind(nowSec).run();
  const existing = await db
    .prepare(`SELECT token_hash FROM admin_used_tokens WHERE token_hash = ?`)
    .bind(tokenHash)
    .first();
  if (existing) {
    return { ok: false };
  }
  try {
    await db
      .prepare(`INSERT INTO admin_used_tokens (token_hash, used_at, expires_at) VALUES (?, ?, ?)`)
      .bind(tokenHash, nowSec, Math.max(expiresAt, nowSec + 60))
      .run();
    return { ok: true };
  } catch {
    return { ok: false };
  }
}

async function enforceRateLimit(db, bucketKey, maxRequests, windowSeconds) {
  const nowSec = Math.floor(Date.now() / 1000);
  const windowStart = Math.floor(nowSec / windowSeconds) * windowSeconds;
  const expiresAt = windowStart + windowSeconds;
  const key = `${bucketKey}:${windowStart}`;

  await db.prepare(`DELETE FROM admin_rate_limits WHERE expires_at <= ?`).bind(nowSec).run();
  const existing = await db
    .prepare(`SELECT count FROM admin_rate_limits WHERE bucket_key = ?`)
    .bind(key)
    .first();

  if (!existing) {
    await db
      .prepare(`INSERT INTO admin_rate_limits (bucket_key, count, window_start, expires_at) VALUES (?, 1, ?, ?)`)
      .bind(key, windowStart, expiresAt)
      .run();
    return { allowed: true, retryAfterSeconds: 0 };
  }

  const nextCount = Number(existing.count) + 1;
  await db
    .prepare(`UPDATE admin_rate_limits SET count = ? WHERE bucket_key = ?`)
    .bind(nextCount, key)
    .run();

  if (nextCount > maxRequests) {
    return { allowed: false, retryAfterSeconds: Math.max(1, expiresAt - nowSec) };
  }
  return { allowed: true, retryAfterSeconds: 0 };
}

async function writeAuditLog(db, entry) {
  const now = Math.floor(Date.now() / 1000);
  await db
    .prepare(
      `INSERT INTO admin_audit_logs (
         id, actor_email, actor_role, action, target_type, target_id,
         outcome, summary, metadata_json, client_ip_hash, created_at
       ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
    )
      .bind(
        randomId("log"),
        String(entry.actorEmail || "unknown"),
        String(entry.actorRole || "NONE"),
        String(entry.action || "UNKNOWN"),
        entry.targetType ? String(entry.targetType) : null,
        entry.targetId ? String(entry.targetId) : null,
        String(entry.outcome || "SUCCESS"),
        String(entry.summary || "").slice(0, 500),
        entry.metadata ? JSON.stringify(entry.metadata) : null,
        entry.clientIpHash ? String(entry.clientIpHash) : null,
        now
      )
      .run();
}

// ============================================================================
// URL, Domain & Body Validation Helpers (SSRF-safe)
// ============================================================================

function validatePublicDomain(raw) {
  const cleaned = String(raw || "")
    .trim()
    .toLowerCase()
    .replace(/^https?:\/\//, "")
    .replace(/\/.*$/, "")
    .replace(/\.+$/, "");

  if (!cleaned || cleaned.length > 253) {
    throw new HttpError(400, "invalid_domain", "Enter a valid public domain name (e.g., example.com).");
  }
  if (isDisallowedHost(cleaned)) {
    throw new HttpError(400, "disallowed_host", "Private, loopback, and local hostnames are not permitted.");
  }
  if (!/^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,}$/.test(cleaned)) {
    throw new HttpError(400, "invalid_domain", "Enter a valid public domain name (e.g., example.com).");
  }
  return cleaned;
}

function validatePublicUrl(raw) {
  let parsed;
  try {
    parsed = new URL(String(raw || "").trim());
  } catch {
    throw new HttpError(400, "invalid_url", "Enter a valid http/https URL.");
  }
  if (parsed.protocol !== "https:" && parsed.protocol !== "http:") {
    throw new HttpError(400, "invalid_url_scheme", "Only https:// and http:// URLs are permitted.");
  }
  const hostname = parsed.hostname.toLowerCase();
  if (isDisallowedHost(hostname)) {
    throw new HttpError(400, "disallowed_host", "Private, loopback, and local URLs are not permitted.");
  }
  return { type: "url", value: parsed.toString(), domain: hostname };
}

function validatePublicUrlOrExistingTarget(raw, allowDomain) {
  const trimmed = String(raw || "").trim();
  if (allowDomain && !trimmed.includes("://")) {
    const domain = validatePublicDomain(trimmed);
    return { type: "domain", value: domain, domain };
  }
  return validatePublicUrl(trimmed);
}

function validateHttpsApkUrl(raw) {
  let parsed;
  try {
    parsed = new URL(String(raw || "").trim());
  } catch {
    throw new HttpError(400, "invalid_apk_url", "Enter a valid HTTPS APK download URL.");
  }
  if (parsed.protocol !== "https:") {
    throw new HttpError(400, "insecure_apk_url", "APK download URL must use https://.");
  }
  if (isDisallowedHost(parsed.hostname.toLowerCase())) {
    throw new HttpError(400, "disallowed_host", "Private or local APK download hosts are not permitted.");
  }
  return parsed.toString();
}

function isDisallowedHost(hostname) {
  const host = hostname.toLowerCase().replace(/^\[|\]$/g, "");
  if (
    host === "localhost" ||
    host.endsWith(".localhost") ||
    host.endsWith(".local") ||
    host.endsWith(".internal") ||
    host === "0.0.0.0" ||
    host === "::1" ||
    host.startsWith("fc") ||
    host.startsWith("fd") ||
    host.startsWith("fe80:")
  ) {
    return true;
  }
  const ipv4 = host.match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/);
  if (ipv4) {
    const [a, b] = [Number(ipv4[1]), Number(ipv4[2])];
    if (a === 10 || a === 127 || a === 0) return true;
    if (a === 169 && b === 254) return true;
    if (a === 172 && b >= 16 && b <= 31) return true;
    if (a === 192 && b === 168) return true;
    if (a === 100 && b >= 64 && b <= 127) return true;
  }
  return false;
}

async function readJsonBody(request) {
  const raw = await request.text();
  if (raw.length > MAX_BODY_BYTES) {
    throw new HttpError(413, "payload_too_large", "Request body exceeds maximum allowed size.");
  }
  if (!raw.trim()) return {};
  try {
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
      throw new HttpError(400, "invalid_json", "Request body must be a JSON object.");
    }
    return parsed;
  } catch (err) {
    if (err instanceof HttpError) throw err;
    throw new HttpError(400, "invalid_json", "Request body contains invalid JSON.");
  }
}

async function safeReadJson(response) {
  try {
    return await response.json();
  } catch {
    return null;
  }
}

async function probeExternalHealth(baseUrl, serviceName, serviceBinding = null) {
  const cleaned = String(baseUrl || "").trim().replace(/\/+$/, "");
  if (!cleaned) {
    return { service: serviceName, base_url: null, status: "UNCONFIGURED", http_status: null, detail: null };
  }
  const hasServiceBinding = Boolean(serviceBinding && typeof serviceBinding.fetch === "function");
  const fetcher = hasServiceBinding
    ? (url, init) => serviceBinding.fetch(url, init)
    : (url, init) => fetch(url, init);
  try {
    const resp = await fetcher(`${cleaned}/health`, { method: "GET" });
    return {
      service: serviceName,
      base_url: cleaned,
      status: resp.ok ? "ONLINE" : "DEGRADED",
      http_status: resp.status,
      detail: resp.ok ? "Health check passed" : `Health endpoint returned HTTP ${resp.status}`,
    };
  } catch {
    return {
      service: serviceName,
      base_url: cleaned,
      status: "UNREACHABLE",
      http_status: null,
      detail: "Unable to reach health endpoint",
    };
  }
}

// ============================================================================
// Optional FCM HTTP v1 Service Account OAuth2 Token Helper
// ============================================================================

async function getGoogleServiceAccountAccessToken(serviceAccount, scope) {
  if (!serviceAccount?.client_email || !serviceAccount?.private_key) {
    throw new Error("Invalid service account JSON");
  }
  const nowSec = Math.floor(Date.now() / 1000);
  const headerB64 = base64UrlEncode(textEncoder.encode(JSON.stringify({ alg: "RS256", typ: "JWT" })));
  const claimB64 = base64UrlEncode(
    textEncoder.encode(
      JSON.stringify({
        iss: serviceAccount.client_email,
        scope,
        aud: "https://oauth2.googleapis.com/token",
        iat: nowSec,
        exp: nowSec + 3600,
      })
    )
  );
  const unsigned = `${headerB64}.${claimB64}`;
  const pkcs8Bytes = pemToArrayBuffer(serviceAccount.private_key);
  const cryptoKey = await crypto.subtle.importKey(
    "pkcs8",
    pkcs8Bytes,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const signature = new Uint8Array(
    await crypto.subtle.sign("RSASSA-PKCS1-v1_5", cryptoKey, textEncoder.encode(unsigned))
  );
  const assertion = `${unsigned}.${base64UrlEncode(signature)}`;

  const tokenResp = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  if (!tokenResp.ok) {
    throw new Error(`OAuth token exchange failed (${tokenResp.status})`);
  }
  const tokenData = await tokenResp.json();
  if (!tokenData?.access_token) {
    throw new Error("Missing access token in OAuth response");
  }
  return tokenData.access_token;
}

function pemToArrayBuffer(pem) {
  const b64 = String(pem)
    .replace(/-----BEGIN [A-Z ]+-----/g, "")
    .replace(/-----END [A-Z ]+-----/g, "")
    .replace(/\s+/g, "");
  const bin = atob(b64);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return bytes.buffer;
}

// ============================================================================
// Mapping & Encoding Utilities
// ============================================================================

function mapUpdateRow(row) {
  if (!row) return null;
  return {
    id: row.id,
    version_name: row.version_name,
    version_code: Number(row.version_code),
    release_notes: row.release_notes,
    apk_download_url: row.apk_download_url,
    sha256_checksum: row.sha256_checksum || null,
    force_update: Boolean(row.force_update),
    min_supported_version_code:
      row.min_supported_version_code !== null && row.min_supported_version_code !== undefined
        ? Number(row.min_supported_version_code)
        : null,
    status: row.status,
    created_by: row.created_by,
    published_by: row.published_by || null,
    created_at: toIso(row.created_at),
    updated_at: toIso(row.updated_at),
    published_at: row.published_at ? toIso(row.published_at) : null,
  };
}

function mapNotificationRow(row) {
  if (!row) return null;
  return {
    id: row.id,
    title: row.title,
    message: row.message,
    category: row.category,
    audience: row.audience,
    action_url: row.action_url || null,
    status: row.status,
    delivery_status: row.delivery_status,
    delivery_detail: row.delivery_detail || null,
    created_by: row.created_by || null,
    published_by: row.published_by || null,
    created_at: toIso(row.created_at),
    updated_at: row.updated_at ? toIso(row.updated_at) : toIso(row.created_at),
    published_at: row.published_at ? toIso(row.published_at) : null,
  };
}

function mapAuditLogRow(row) {
  if (!row) return null;
  let metadata = null;
  if (row.metadata_json) {
    try {
      metadata = JSON.parse(row.metadata_json);
    } catch {
      metadata = null;
    }
  }
  return {
    id: row.id,
    actor_email: row.actor_email,
    actor_role: row.actor_role || DEFAULT_ROLE,
    action: row.action,
    target_type: row.target_type || null,
    target_id: row.target_id || null,
    outcome: row.outcome,
    summary: row.summary,
    metadata,
    created_at: toIso(row.created_at),
  };
}

function toIso(epochSeconds) {
  if (!epochSeconds) return null;
  return new Date(Number(epochSeconds) * 1000).toISOString();
}

function numberOrNull(value) {
  if (value === null || value === undefined) return null;
  const num = Number(value);
  return Number.isFinite(num) ? num : null;
}

function randomId(prefix) {
  const bytes = new Uint8Array(8);
  crypto.getRandomValues(bytes);
  return `${prefix}_${Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("")}`;
}

async function sha256Hex(input) {
  const digest = await crypto.subtle.digest("SHA-256", textEncoder.encode(String(input)));
  return Array.from(new Uint8Array(digest), (b) => b.toString(16).padStart(2, "0")).join("");
}

async function hashClientIp(request, salt) {
  const ip = request.headers.get("CF-Connecting-IP") || "unknown";
  return (await sha256Hex(`${salt}:${ip}`)).slice(0, 16);
}

function base64UrlEncode(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function base64UrlDecode(str) {
  const normalized = str.replace(/-/g, "+").replace(/_/g, "/");
  const pad = normalized.length % 4 === 0 ? "" : "=".repeat(4 - (normalized.length % 4));
  const binary = atob(normalized + pad);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}
