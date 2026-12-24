import test from "node:test";
import assert from "node:assert/strict";
import worker from "../src/index.js";

const textEncoder = new TextEncoder();

function base64UrlEncode(bytes) {
  const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let binary = "";
  for (let i = 0; i < arr.length; i++) binary += String.fromCharCode(arr[i]);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

async function generateTestKeyPair() {
  const pair = await crypto.subtle.generateKey(
    {
      name: "RSASSA-PKCS1-v1_5",
      modulusLength: 2048,
      publicExponent: new Uint8Array([1, 0, 1]),
      hash: "SHA-256",
    },
    true,
    ["sign", "verify"]
  );
  const publicJwk = await crypto.subtle.exportKey("jwk", pair.publicKey);
  publicJwk.kid = "test-kid-1";
  publicJwk.alg = "RS256";
  publicJwk.use = "sig";
  return { privateKey: pair.privateKey, publicJwk };
}

async function signTestJwt(privateKey, header, claims) {
  const h = base64UrlEncode(textEncoder.encode(JSON.stringify(header)));
  const p = base64UrlEncode(textEncoder.encode(JSON.stringify(claims)));
  const input = `${h}.${p}`;
  const sig = new Uint8Array(
    await crypto.subtle.sign("RSASSA-PKCS1-v1_5", privateKey, textEncoder.encode(input))
  );
  return `${input}.${base64UrlEncode(sig)}`;
}

/**
 * Lightweight in-memory D1 mock enforcing parameterized SQL semantics
 * and append-only audit log protections matching schema.sql triggers.
 */
function createMockD1() {
  const state = {
    admin_sessions: new Map(),
    admin_used_tokens: new Map(),
    admin_rate_limits: new Map(),
    webmaster_submissions: new Map(), // keyed by target_value
    webmaster_history: [],
    app_updates: new Map(),
    notifications: new Map(),
    notification_deliveries: [],
    admin_users_directory: new Map(),
    admin_audit_logs: [],
  };

  function makeStatement(sql, params = []) {
    const normalized = sql.replace(/\s+/g, " ").trim();

    async function first() {
      if (normalized.startsWith("SELECT 1 AS ok")) return { ok: 1 };

      if (normalized.includes("FROM admin_sessions WHERE session_id = ?")) {
        return state.admin_sessions.get(params[0]) || null;
      }

      if (normalized.includes("FROM admin_used_tokens WHERE token_hash = ?")) {
        return state.admin_used_tokens.get(params[0]) || null;
      }

      if (normalized.includes("SELECT count FROM admin_rate_limits WHERE bucket_key = ?")) {
        return state.admin_rate_limits.get(params[0]) || null;
      }

      if (normalized.includes("FROM webmaster_submissions") && normalized.includes("SUM(")) {
        const rows = Array.from(state.webmaster_submissions.values());
        return {
          total: rows.length,
          indexed_count: rows.filter((r) => r.status === "INDEXED").length,
          pending_count: rows.filter((r) =>
            ["PENDING_SUBMISSION", "WEBMASTER_OVERRIDE_NOT_CONFIGURED", "SUBMITTED"].includes(r.status)
          ).length,
          failed_count: rows.filter((r) => r.status === "FAILED").length,
        };
      }

      if (normalized.includes("SELECT id FROM webmaster_submissions WHERE target_value = ?")) {
        const row = state.webmaster_submissions.get(params[0]);
        return row ? { id: row.id } : null;
      }

      if (normalized.includes("FROM app_updates") && normalized.includes("SUM(")) {
        const rows = Array.from(state.app_updates.values());
        return {
          total: rows.length,
          published_count: rows.filter((r) => r.status === "PUBLISHED").length,
          draft_count: rows.filter((r) => r.status === "DRAFT").length,
        };
      }

      if (normalized.includes("FROM app_updates WHERE status = 'PUBLISHED'")) {
        const published = Array.from(state.app_updates.values())
          .filter((r) => r.status === "PUBLISHED")
          .sort((a, b) => b.version_code - a.version_code);
        return published[0] || null;
      }

      if (normalized.includes("SELECT * FROM app_updates WHERE id = ?") || normalized.includes("SELECT id FROM app_updates WHERE id = ?")) {
        return state.app_updates.get(params[0]) || null;
      }

      if (normalized.includes("FROM notifications") && normalized.includes("SUM(")) {
        const rows = Array.from(state.notifications.values());
        return {
          total: rows.length,
          published_count: rows.filter((r) => r.status === "PUBLISHED").length,
          draft_count: rows.filter((r) => r.status === "DRAFT").length,
        };
      }

      if (normalized.includes("FROM notifications WHERE id = ?")) {
        return state.notifications.get(params[0]) || null;
      }

      if (normalized.includes("FROM notifications WHERE idempotency_key = ?")) {
        for (const row of state.notifications.values()) {
          if (row.idempotency_key === params[0]) return row;
        }
        return null;
      }

      if (normalized.includes("FROM admin_users_directory") && normalized.includes("SUM(")) {
        const rows = Array.from(state.admin_users_directory.values());
        return {
          total: rows.length,
          premium_count: rows.filter((r) => r.is_premium === 1).length,
        };
      }

      return null;
    }

    async function all() {
      if (normalized.includes("FROM webmaster_submissions")) {
        let rows = Array.from(state.webmaster_submissions.values());
        if (normalized.includes("WHERE target_value = ?")) {
          rows = rows.filter(
            (r) =>
              r.target_value === params[0] &&
              ["FAILED", "PENDING_SUBMISSION", "WEBMASTER_OVERRIDE_NOT_CONFIGURED"].includes(r.status)
          );
        } else if (normalized.includes("WHERE status IN")) {
          rows = rows.filter((r) =>
            ["FAILED", "PENDING_SUBMISSION", "WEBMASTER_OVERRIDE_NOT_CONFIGURED"].includes(r.status)
          );
        } else if (normalized.includes("WHERE status = ?")) {
          rows = rows.filter((r) => r.status === params[0]);
        }
        rows.sort((a, b) => b.updated_at - a.updated_at);
        return { results: rows };
      }

      if (normalized.includes("FROM webmaster_history")) {
        return { results: [...state.webmaster_history].sort((a, b) => b.created_at - a.created_at) };
      }

      if (normalized.includes("FROM app_updates")) {
        const rows = Array.from(state.app_updates.values()).sort(
          (a, b) => b.version_code - a.version_code || b.updated_at - a.updated_at
        );
        return { results: rows };
      }

      if (normalized.includes("FROM notifications")) {
        const rows = Array.from(state.notifications.values()).sort((a, b) => b.created_at - a.created_at);
        const limit = typeof params[0] === "number" ? params[0] : rows.length;
        return { results: rows.slice(0, limit) };
      }

      if (normalized.includes("FROM notification_deliveries")) {
        return { results: [...state.notification_deliveries].sort((a, b) => b.attempted_at - a.attempted_at) };
      }

      if (normalized.includes("FROM admin_users_directory")) {
        let rows = Array.from(state.admin_users_directory.values());
        if (normalized.includes("LIKE ?")) {
          const q = String(params[0]).replace(/%/g, "").toLowerCase();
          rows = rows.filter(
            (r) =>
              r.email.toLowerCase().includes(q) ||
              String(r.display_name || "").toLowerCase().includes(q) ||
              r.user_id.toLowerCase().includes(q)
          );
        }
        return { results: rows };
      }

      if (normalized.includes("FROM admin_audit_logs")) {
        let rows = [...state.admin_audit_logs];
        if (normalized.includes("WHERE action = ?")) {
          rows = rows.filter((r) => r.action === params[0]);
        }
        rows.sort((a, b) => b.created_at - a.created_at);
        return { results: rows };
      }

      return { results: [] };
    }

    async function run() {
      if (normalized.startsWith("UPDATE admin_audit_logs") || normalized.startsWith("DELETE FROM admin_audit_logs")) {
        throw new Error("admin_audit_logs is append-only");
      }

      if (normalized.startsWith("INSERT INTO admin_sessions")) {
        const [session_id, email, uid, role, auth_provider, issued_at, expires_at, client_ip_hash] = params;
        state.admin_sessions.set(session_id, {
          session_id,
          email,
          uid,
          role,
          auth_provider,
          issued_at,
          expires_at,
          revoked_at: null,
          client_ip_hash,
        });
        return { success: true };
      }

      if (normalized.startsWith("DELETE FROM admin_used_tokens")) {
        for (const [k, v] of state.admin_used_tokens.entries()) {
          if (v.expires_at <= params[0]) state.admin_used_tokens.delete(k);
        }
        return { success: true };
      }

      if (normalized.startsWith("INSERT INTO admin_used_tokens")) {
        const [token_hash, used_at, expires_at] = params;
        state.admin_used_tokens.set(token_hash, { token_hash, used_at, expires_at });
        return { success: true };
      }

      if (normalized.startsWith("DELETE FROM admin_rate_limits")) {
        for (const [k, v] of state.admin_rate_limits.entries()) {
          if (v.expires_at <= params[0]) state.admin_rate_limits.delete(k);
        }
        return { success: true };
      }

      if (normalized.startsWith("INSERT INTO admin_rate_limits")) {
        const [bucket_key, window_start, expires_at] = params;
        state.admin_rate_limits.set(bucket_key, { bucket_key, count: 1, window_start, expires_at });
        return { success: true };
      }

      if (normalized.startsWith("UPDATE admin_rate_limits SET count = ?")) {
        const [count, key] = params;
        const entry = state.admin_rate_limits.get(key);
        if (entry) entry.count = count;
        return { success: true };
      }

      if (normalized.startsWith("INSERT INTO webmaster_submissions")) {
        const [
          id,
          target_type,
          target_value,
          normalized_domain,
          status,
          upstream_status_code,
          upstream_message,
          last_action,
          requested_by,
          created_at,
          updated_at,
        ] = params;
        const existing = state.webmaster_submissions.get(target_value);
        state.webmaster_submissions.set(target_value, {
          id: existing ? existing.id : id,
          target_type,
          target_value,
          normalized_domain,
          status,
          upstream_status_code,
          upstream_message,
          last_action,
          requested_by,
          created_at: existing ? existing.created_at : created_at,
          updated_at,
        });
        return { success: true };
      }

      if (normalized.startsWith("INSERT INTO webmaster_history")) {
        const [id, submission_id, target_value, action, result_status, upstream_status_code, detail, actor_email, created_at] = params;
        state.webmaster_history.push({
          id,
          submission_id,
          target_value,
          action,
          result_status,
          upstream_status_code,
          detail,
          actor_email,
          created_at,
        });
        return { success: true };
      }

      if (normalized.startsWith("INSERT INTO app_updates")) {
        const [
          id,
          version_name,
          version_code,
          release_notes,
          apk_download_url,
          sha256_checksum,
          force_update,
          min_supported_version_code,
          status,
          created_by,
          published_by,
          created_at,
          updated_at,
          published_at,
        ] = params;
        state.app_updates.set(id, {
          id,
          version_name,
          version_code,
          release_notes,
          apk_download_url,
          sha256_checksum,
          force_update,
          min_supported_version_code,
          status,
          created_by,
          published_by,
          created_at,
          updated_at,
          published_at,
        });
        return { success: true };
      }

      if (normalized.startsWith("UPDATE app_updates SET status = 'UNPUBLISHED'")) {
        const [updated_at, id] = params;
        const row = state.app_updates.get(id);
        if (row) {
          row.status = "UNPUBLISHED";
          row.updated_at = updated_at;
        }
        return { success: true };
      }

      if (normalized.startsWith("UPDATE app_updates SET status = 'PUBLISHED'")) {
        const [published_by, published_at, updated_at, id] = params;
        const row = state.app_updates.get(id);
        if (row) {
          row.status = "PUBLISHED";
          row.published_by = published_by;
          row.published_at = published_at;
          row.updated_at = updated_at;
        }
        return { success: true };
      }

      if (normalized.startsWith("INSERT INTO notifications")) {
        const [
          id,
          idempotency_key,
          title,
          message,
          category,
          audience,
          action_url,
          status,
          delivery_status,
          delivery_detail,
          created_by,
          published_by,
          created_at,
          updated_at,
          published_at,
        ] = params;
        state.notifications.set(id, {
          id,
          idempotency_key,
          title,
          message,
          category,
          audience,
          action_url,
          status,
          delivery_status,
          delivery_detail,
          created_by,
          published_by,
          created_at,
          updated_at,
          published_at,
        });
        return { success: true };
      }

      if (normalized.startsWith("UPDATE notifications")) {
        const [delivery_status, delivery_detail, published_by, published_at, updated_at, id] = params;
        const row = state.notifications.get(id);
        if (row) {
          row.status = "PUBLISHED";
          row.delivery_status = delivery_status;
          row.delivery_detail = delivery_detail;
          row.published_by = published_by;
          row.published_at = published_at;
          row.updated_at = updated_at;
        }
        return { success: true };
      }

      if (normalized.startsWith("INSERT INTO notification_deliveries")) {
        const [id, notification_id, audience, status, provider_message_id, error_message, attempted_at] = params;
        state.notification_deliveries.push({
          id,
          notification_id,
          channel: "FCM_HTTP_V1",
          audience,
          status,
          provider_message_id,
          error_message,
          attempted_at,
        });
        return { success: true };
      }

      if (normalized.startsWith("INSERT INTO admin_audit_logs")) {
        const [
          id,
          actor_email,
          actor_role,
          action,
          target_type,
          target_id,
          outcome,
          summary,
          metadata_json,
          client_ip_hash,
          created_at,
        ] = params;
        state.admin_audit_logs.push({
          id,
          actor_email,
          actor_role,
          action,
          target_type,
          target_id,
          outcome,
          summary,
          metadata_json,
          client_ip_hash,
          created_at,
        });
        return { success: true };
      }

      return { success: true };
    }

    return {
      bind: (...nextParams) => makeStatement(sql, nextParams),
      first,
      all,
      run,
    };
  }

  return {
    state,
    prepare: (sql) => makeStatement(sql),
  };
}

let sharedKeyPair;
const originalFetch = globalThis.fetch;

test.before(async () => {
  sharedKeyPair = await generateTestKeyPair();
});

test.afterEach(() => {
  globalThis.fetch = originalFetch;
});

function installFetchMock(customHandler) {
  globalThis.fetch = async (input, init) => {
    const urlStr = typeof input === "string" ? input : input.url;
    if (
      urlStr.includes("securetoken@system.gserviceaccount.com") ||
      urlStr.includes("oauth2/v3/certs")
    ) {
      return new Response(JSON.stringify({ keys: [sharedKeyPair.publicJwk] }), {
        status: 200,
        headers: { "Content-Type": "application/json", "Cache-Control": "max-age=300" },
      });
    }
    if (customHandler) {
      const handled = await customHandler(urlStr, init);
      if (handled) return handled;
    }
    if (urlStr.endsWith("/health")) {
      return new Response(JSON.stringify({ ok: true }), { status: 200 });
    }
    return new Response(JSON.stringify({ error: "not_found" }), { status: 404 });
  };
}

function createBaseEnv(db) {
  return {
    ADMIN_DB: db,
    ADMIN_SESSION_SECRET: "super-strong-test-secret-key-at-least-32-chars",
    SUPER_ADMIN_EMAIL: "auracommunityact@gmail.com",
    ORG_NAME: "AURA COMMUNITY ACT",
    FIREBASE_PROJECT_ID: "gen-lang-client-0843144820",
    GOOGLE_CLIENT_ID: "test-web-client-id.apps.googleusercontent.com",
    WEBMASTER_API_BASE_URL: "https://veyra-webmaster-api.auralearning.workers.dev",
    PAYMENTS_API_BASE_URL: "https://veyra-payments-api.auralearning.workers.dev",
    ALLOWED_ORIGINS: "https://veyra.auracommunityact.me",
    CURRENT_APP_VERSION_NAME: "1.0.0",
    CURRENT_APP_VERSION_CODE: "1",
    RATE_LIMIT_AUTH_PER_MINUTE: "10",
    RATE_LIMIT_ADMIN_PER_MINUTE: "120",
  };
}

async function createFirebaseToken({ email, verified = true, jti = crypto.randomUUID(), expOffset = 3600 }) {
  const now = Math.floor(Date.now() / 1000);
  return signTestJwt(
    sharedKeyPair.privateKey,
    { alg: "RS256", typ: "JWT", kid: "test-kid-1" },
    {
      iss: "https://securetoken.google.com/gen-lang-client-0843144820",
      aud: "gen-lang-client-0843144820",
      sub: "uid_" + email,
      user_id: "uid_" + email,
      email,
      email_verified: verified,
      iat: now - 5,
      exp: now + expOffset,
      jti,
    }
  );
}

async function authenticateSuperAdmin(env) {
  const idToken = await createFirebaseToken({ email: "auracommunityact@gmail.com", verified: true });
  const req = new Request("https://veyra-admin-api.auralearning.workers.dev/v1/auth/google", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ id_token: idToken }),
  });
  const resp = await worker.fetch(req, env);
  const body = await resp.json();
  assert.equal(resp.status, 200);
  return { sessionToken: body.session_token, idToken, body };
}

test("GET /health reports readiness without leaking secrets", async () => {
  const db = createMockD1();
  const env = createBaseEnv(db);
  const resp = await worker.fetch(new Request("https://veyra-admin-api.auralearning.workers.dev/health"), env);
  assert.equal(resp.status, 200);
  const data = await resp.json();
  assert.equal(data.ok, true);
  assert.equal(data.service, "veyra-admin-api");
  assert.equal(JSON.stringify(data).includes(env.ADMIN_SESSION_SECRET), false);
});

test("Missing ADMIN_SESSION_SECRET returns 503 on auth endpoint", async () => {
  const db = createMockD1();
  const env = { ...createBaseEnv(db), ADMIN_SESSION_SECRET: "" };
  const resp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/auth/google", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ id_token: "abc" }),
    }),
    env
  );
  assert.equal(resp.status, 503);
});

test("Authorizes Super Admin via Firebase ID token and supports Google OAuth2 ID token", async () => {
  installFetchMock();
  const db = createMockD1();
  const env = createBaseEnv(db);

  const fbAuth = await authenticateSuperAdmin(env);
  assert.equal(fbAuth.body.admin.email, "auracommunityact@gmail.com");
  assert.equal(fbAuth.body.admin.role, "SUPER_ADMIN");
  assert.equal(fbAuth.body.admin.organization, "AURA COMMUNITY ACT");

  const now = Math.floor(Date.now() / 1000);
  const googleToken = await signTestJwt(
    sharedKeyPair.privateKey,
    { alg: "RS256", typ: "JWT", kid: "test-kid-1" },
    {
      iss: "https://accounts.google.com",
      aud: "test-web-client-id.apps.googleusercontent.com",
      sub: "google-sub-1",
      email: "auracommunityact@gmail.com",
      email_verified: true,
      iat: now - 5,
      exp: now + 3600,
    }
  );
  const gResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/auth/google", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ id_token: googleToken }),
    }),
    env
  );
  assert.equal(gResp.status, 200);
  const gBody = await gResp.json();
  assert.equal(gBody.admin.auth_provider, "google_id_token");
});

test("Rejects unauthorized email even when client supplies role SUPER_ADMIN", async () => {
  installFetchMock();
  const db = createMockD1();
  const env = createBaseEnv(db);
  const token = await createFirebaseToken({ email: "ordinary.user@gmail.com", verified: true });
  const resp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/auth/google", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ id_token: token, role: "SUPER_ADMIN", isAdmin: true }),
    }),
    env
  );
  assert.equal(resp.status, 403);
  const body = await resp.json();
  assert.equal(body.error, "forbidden_not_super_admin");
});

test("Rejects unverified email and replayed ID tokens", async () => {
  installFetchMock();
  const db = createMockD1();
  const env = createBaseEnv(db);

  const unverified = await createFirebaseToken({ email: "auracommunityact@gmail.com", verified: false });
  const r1 = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/auth/google", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ id_token: unverified }),
    }),
    env
  );
  assert.equal(r1.status, 403);

  const { idToken } = await authenticateSuperAdmin(env);
  const replayResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/auth/google", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ id_token: idToken }),
    }),
    env
  );
  assert.equal(replayResp.status, 401);
  assert.equal((await replayResp.json()).error, "token_replayed");
});

test("Blocks disallowed CORS origins and enforces rate limits", async () => {
  installFetchMock();
  const db = createMockD1();
  const env = { ...createBaseEnv(db), RATE_LIMIT_AUTH_PER_MINUTE: "1" };

  const corsResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/me", {
      headers: { Origin: "https://evil.example.com" },
    }),
    env
  );
  assert.equal(corsResp.status, 403);

  await authenticateSuperAdmin(env);
  const token2 = await createFirebaseToken({ email: "auracommunityact@gmail.com", verified: true });
  const rateResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/auth/google", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ id_token: token2 }),
    }),
    env
  );
  assert.equal(rateResp.status, 429);
});

test("Rejects expired or revoked admin sessions", async () => {
  installFetchMock();
  const db = createMockD1();
  const env = createBaseEnv(db);
  const { sessionToken, body } = await authenticateSuperAdmin(env);

  // Revoke session in D1.
  db.state.admin_sessions.get(body.admin.session_id).revoked_at = Math.floor(Date.now() / 1000);
  const resp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/me", {
      headers: { Authorization: `Bearer ${sessionToken}` },
    }),
    env
  );
  assert.equal(resp.status, 401);
  assert.equal((await resp.json()).error, "session_revoked");
});

test("Dashboard returns honest null user counts when directory is empty", async () => {
  installFetchMock();
  const db = createMockD1();
  const env = createBaseEnv(db);
  const { sessionToken } = await authenticateSuperAdmin(env);

  const resp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/dashboard", {
      headers: { Authorization: `Bearer ${sessionToken}` },
    }),
    env
  );
  assert.equal(resp.status, 200);
  const data = await resp.json();
  assert.equal(data.metrics.total_users, null);
  assert.equal(data.metrics.premium_subscribers, null);
  assert.equal(data.services.length, 3);
});

test("Webmaster never claims INDEXED without upstream confirmation and blocks SSRF", async () => {
  installFetchMock();
  const db = createMockD1();
  const env = createBaseEnv(db);
  const { sessionToken } = await authenticateSuperAdmin(env);

  // Without WEBMASTER_ADMIN_SECRET -> honest WEBMASTER_OVERRIDE_NOT_CONFIGURED.
  const subResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/webmaster/index", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionToken}` },
      body: JSON.stringify({ action: "submit_domain", domain: "auracommunityact.me" }),
    }),
    env
  );
  assert.equal(subResp.status, 200);
  const subData = await subResp.json();
  assert.equal(subData.results[0].status, "WEBMASTER_OVERRIDE_NOT_CONFIGURED");
  assert.equal(subData.results[0].confirmed_indexed, false);

  // Block localhost / private IP SSRF attempts.
  const ssrfResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/webmaster/index", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionToken}` },
      body: JSON.stringify({ action: "submit_url", url: "http://127.0.0.1:8080/secret" }),
    }),
    env
  );
  assert.equal(ssrfResp.status, 400);

  // With upstream confirmation -> INDEXED.
  const envWithSecret = { ...env, WEBMASTER_ADMIN_SECRET: "shared-key-123" };
  installFetchMock(async (urlStr) => {
    if (urlStr.endsWith("/v1/admin/webmaster/override")) {
      return new Response(
        JSON.stringify({ indexed: true, status: "INDEXED", message: "Indexed ok" }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    }
    return null;
  });
  const okResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/webmaster/index", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionToken}` },
      body: JSON.stringify({
        action: "bulk_submit",
        urls: ["https://auracommunityact.me/docs", "https://auracommunityact.me/help"],
      }),
    }),
    envWithSecret
  );
  const okData = await okResp.json();
  assert.equal(okResp.status, 200);
  assert.equal(okData.processed, 2);
  assert.equal(okData.results[0].status, "INDEXED");
  assert.equal(okData.results[0].confirmed_indexed, true);
});

test("App updates separate draft save from explicit publish and reject http APK URLs", async () => {
  installFetchMock();
  const db = createMockD1();
  const env = createBaseEnv(db);
  const { sessionToken } = await authenticateSuperAdmin(env);

  // Reject insecure http:// APK URL.
  const badResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/updates", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionToken}` },
      body: JSON.stringify({
        action: "save_draft",
        version_name: "1.1.0",
        version_code: 2,
        release_notes: "Initial test notes",
        apk_download_url: "http://example.com/veyra.apk",
      }),
    }),
    env
  );
  assert.equal(badResp.status, 400);

  // Save draft -> must remain DRAFT (never auto-publish).
  const draftResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/updates", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionToken}` },
      body: JSON.stringify({
        action: "save_draft",
        version_name: "1.1.0",
        version_code: 2,
        release_notes: "Performance improvements",
        apk_download_url: "https://veyra.auracommunityact.me/releases/veyra-1.1.0.apk",
      }),
    }),
    env
  );
  assert.equal(draftResp.status, 200);
  const draftData = await draftResp.json();
  assert.equal(draftData.update.status, "DRAFT");

  // Publish without confirm_publish -> rejected.
  const noConfirm = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/updates", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionToken}` },
      body: JSON.stringify({ action: "publish", id: draftData.update.id }),
    }),
    env
  );
  assert.equal(noConfirm.status, 400);

  // Publish with explicit confirmation -> PUBLISHED.
  const pubResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/updates", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionToken}` },
      body: JSON.stringify({ action: "publish", id: draftData.update.id, confirm_publish: true }),
    }),
    env
  );
  assert.equal(pubResp.status, 200);
  assert.equal((await pubResp.json()).update.status, "PUBLISHED");
});

test("Notifications support draft, explicit publish, deduplication, and honest FCM status", async () => {
  installFetchMock();
  const db = createMockD1();
  const env = createBaseEnv(db);
  const { sessionToken } = await authenticateSuperAdmin(env);

  const draftResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/notifications", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionToken}` },
      body: JSON.stringify({
        action: "save_draft",
        title: "Security Notice",
        message: "We rotated our edge certificates.",
        category: "SECURITY",
        audience: "ALL",
        idempotency_key: "sec-notice-001",
      }),
    }),
    env
  );
  assert.equal(draftResp.status, 200);
  const draft = await draftResp.json();
  assert.equal(draft.notification.status, "DRAFT");
  assert.equal(draft.notification.delivery_status, "NOT_SENT");

  // Duplicate idempotency key returns existing record.
  const dupResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/notifications", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionToken}` },
      body: JSON.stringify({
        action: "save_draft",
        title: "Security Notice",
        message: "We rotated our edge certificates.",
        category: "SECURITY",
        audience: "ALL",
        idempotency_key: "sec-notice-001",
      }),
    }),
    env
  );
  assert.equal((await dupResp.json()).deduplicated, true);

  // Explicit publish without FCM config -> honest PENDING_FCM_CONFIG (never fakes SENT).
  const pubResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/notifications", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionToken}` },
      body: JSON.stringify({ action: "publish", id: draft.notification.id, confirm_publish: true }),
    }),
    env
  );
  const pubData = await pubResp.json();
  assert.equal(pubResp.status, 200);
  assert.equal(pubData.notification.status, "PUBLISHED");
  assert.equal(pubData.notification.delivery_status, "PENDING_FCM_CONFIG");
  assert.equal(db.state.notification_deliveries.length, 1);
});

test("User search exposes safe fields only and audit logs remain append-only", async () => {
  installFetchMock();
  const db = createMockD1();
  db.state.admin_users_directory.set("u1", {
    user_id: "u1",
    email: "member@example.com",
    display_name: "Asha",
    account_status: "ACTIVE",
    is_premium: 1,
    subscription_plan: "monthly",
    subscription_status: "ACTIVE",
    registered_at: 1730000000,
    last_seen_at: 1735000000,
    password_hash: "SHOULD_NEVER_BE_RETURNED",
  });
  const env = createBaseEnv(db);
  const { sessionToken } = await authenticateSuperAdmin(env);

  const usersResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/users?q=asha", {
      headers: { Authorization: `Bearer ${sessionToken}` },
    }),
    env
  );
  const usersData = await usersResp.json();
  assert.equal(usersResp.status, 200);
  assert.equal(usersData.count, 1);
  assert.equal(usersData.users[0].is_premium, true);
  assert.equal(JSON.stringify(usersData).includes("SHOULD_NEVER_BE_RETURNED"), false);

  const logsResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/logs", {
      headers: { Authorization: `Bearer ${sessionToken}` },
    }),
    env
  );
  const logsData = await logsResp.json();
  assert.equal(logsResp.status, 200);
  assert.equal(logsData.immutable, true);
  assert.ok(logsData.logs.length >= 1);

  await assert.rejects(() => db.prepare("DELETE FROM admin_audit_logs").run(), /append-only/);
  await assert.rejects(() => db.prepare("UPDATE admin_audit_logs SET summary = 'x'").run(), /append-only/);
});

test("Webmaster override prefers WEBMASTER_SERVICE binding and does not misreport error 1042", async () => {
  installFetchMock(async (urlStr) => {
    if (urlStr.endsWith("/v1/admin/webmaster/override")) {
      return new Response("error code: 1042", { status: 404 });
    }
    return null;
  });

  // 1. Without service binding, Cloudflare Error 1042 is reported honestly as FAILED (not WEBMASTER_OVERRIDE_NOT_CONFIGURED).
  const db1 = createMockD1();
  const envNoBinding = {
    ...createBaseEnv(db1),
    WEBMASTER_ADMIN_SECRET: "webmaster-override-secret-32-characters-long",
  };
  const { sessionToken: tok1 } = await authenticateSuperAdmin(envNoBinding);

  const err1042Resp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/webmaster/index", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${tok1}` },
      body: JSON.stringify({ action: "submit_domain", domain: "auracommunityact.me" }),
    }),
    envNoBinding
  );
  const err1042Data = await err1042Resp.json();
  assert.equal(err1042Resp.status, 200);
  assert.equal(err1042Data.results[0].status, "FAILED");
  assert.match(err1042Data.results[0].message, /1042/);

  // 2. With WEBMASTER_SERVICE binding, override routes directly through binding and avoids global fetch.
  const db2 = createMockD1();
  let bindingCalled = false;
  const envWithBinding = {
    ...createBaseEnv(db2),
    WEBMASTER_ADMIN_SECRET: "webmaster-override-secret-32-characters-long",
    WEBMASTER_SERVICE: {
      fetch: async (url, init) => {
        bindingCalled = true;
        assert.match(String(url), /\/v1\/admin\/webmaster\/override$/);
        assert.equal(init.headers["X-Veyra-Admin-Key"], envWithBinding.WEBMASTER_ADMIN_SECRET);
        return new Response(
          JSON.stringify({ ok: true, status: "INDEXED", indexed: true, message: "Indexed via binding" }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      },
    },
  };
  const { sessionToken: tok2 } = await authenticateSuperAdmin(envWithBinding);

  const healthResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/health"),
    envWithBinding
  );
  assert.equal((await healthResp.json()).readiness.webmaster_service_bound, true);

  const okResp = await worker.fetch(
    new Request("https://veyra-admin-api.auralearning.workers.dev/v1/admin/webmaster/index", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${tok2}` },
      body: JSON.stringify({ action: "submit_domain", domain: "auracommunityact.me" }),
    }),
    envWithBinding
  );
  const okData = await okResp.json();
  assert.equal(bindingCalled, true);
  assert.equal(okData.results[0].status, "INDEXED");
  assert.equal(okData.results[0].confirmed_indexed, true);
});

