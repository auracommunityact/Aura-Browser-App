import test from "node:test";
import assert from "node:assert/strict";
import crypto from "node:crypto";
import {
  handleAdminDashboard,
  handleAdminListApiKeys,
  handleAdminListAuditLogs,
  handleAdminRevokeApiKey,
  handleAdminSetUserStatus,
  handleCreateDeveloperAccount,
  handleGetDeveloperAccount,
  handleGetMyAccount,
  handleListRegisteredServices,
} from "./account-admin-gateway.js";

function createFakeDb(seed = {}) {
  const store = new Map();
  for (const [col, docs] of Object.entries(seed)) {
    const colMap = new Map();
    for (const [id, data] of Object.entries(docs)) {
      colMap.set(id, structuredClone(data));
    }
    store.set(col, colMap);
  }
  return {
    store,
    async getDoc(col, id) {
      return store.get(col)?.get(id) ?? null;
    },
    async setDoc(col, id, data) {
      if (!store.has(col)) store.set(col, new Map());
      store.get(col).set(id, structuredClone(data));
    },
    async listCollection(col) {
      return [...(store.get(col)?.values() ?? [])].map((d) => structuredClone(d));
    },
  };
}

function makeDeps(db, tokenMap) {
  return {
    getDb: () => db,
    verifyFirebaseIdToken: async (token) => {
      if (!tokenMap[token]) throw new Error("invalid token");
      return tokenMap[token];
    },
    sha256Hex: async (v) => crypto.createHash("sha256").update(String(v)).digest("hex"),
  };
}

function authedRequest(url, token, { method = "GET", body = null } = {}) {
  const headers = token ? { Authorization: `Bearer ${token}` } : {};
  if (body) headers["Content-Type"] = "application/json";
  return new Request(url, {
    method,
    headers,
    body: body ? JSON.stringify(body) : undefined,
  });
}

test("unauthenticated requests return 401", async () => {
  const db = createFakeDb();
  const deps = makeDeps(db, {});
  const res = await handleGetMyAccount(authedRequest("https://x/v1/account/me", null), {}, deps);
  assert.equal(res.status, 401);
});

test("admin email alone NEVER grants admin privileges", async () => {
  const db = createFakeDb();
  const deps = makeDeps(db, {
    tok_fake_admin: {
      user_id: "uid_normal_1",
      email: "admin@auracommunityact.me",
      name: "Normal User",
      email_verified: true,
    },
  });
  const meRes = await handleGetMyAccount(authedRequest("https://x/v1/account/me", "tok_fake_admin"), {}, deps);
  const meBody = await meRes.json();
  assert.equal(meRes.status, 200);
  assert.equal(meBody.account.role, "NORMAL_USER");
  assert.deepEqual(meBody.account.permissions, []);

  const dashRes = await handleAdminDashboard(authedRequest("https://x/v1/admin/dashboard", "tok_fake_admin"), {}, deps);
  assert.equal(dashRes.status, 403);
});

test("creates separate developer account and prevents duplicates with 409", async () => {
  const db = createFakeDb();
  const deps = makeDeps(db, {
    tok_dev: {
      user_id: "uid_dev_1",
      email: "builder@example.com",
      name: "Builder",
      email_verified: true,
    },
  });

  const createRes = await handleCreateDeveloperAccount(
    authedRequest("https://x/v1/developer/account", "tok_dev", {
      method: "POST",
      body: { developerName: "Builder Studio" },
    }),
    {},
    deps
  );
  assert.equal(createRes.status, 201);
  const created = await createRes.json();
  assert.ok(created.developerAccount.developerId.startsWith("dev_"));
  assert.equal(created.developerAccount.verificationStatus, "VERIFIED");

  const dupRes = await handleCreateDeveloperAccount(
    authedRequest("https://x/v1/developer/account", "tok_dev", {
      method: "POST",
      body: { developerName: "Duplicate" },
    }),
    {},
    deps
  );
  assert.equal(dupRes.status, 409);

  const getRes = await handleGetDeveloperAccount(
    authedRequest("https://x/v1/developer/account", "tok_dev"),
    {},
    deps
  );
  assert.equal(getRes.status, 200);
  const fetched = await getRes.json();
  assert.equal(fetched.developerAccount.developerName, "Builder Studio");
});

test("extensible services list returns active services only", async () => {
  const db = createFakeDb({
    veyra_services: {
      sdk: { serviceId: "veyra-sdk", name: "VEYRA SDK", description: "SDK", status: "ACTIVE", category: "SDK", available: true },
      hidden: { serviceId: "veyra-draft", name: "Draft", description: "Draft", status: "DRAFT", category: "SDK", available: false },
    },
  });
  const deps = makeDeps(db, {
    tok_u: { user_id: "uid_u", email: "u@example.com", email_verified: true },
  });
  const res = await handleListRegisteredServices(authedRequest("https://x/v1/developer/services", "tok_u"), {}, deps);
  const data = await res.json();
  assert.equal(res.status, 200);
  assert.ok(data.services.some((s) => s.serviceId === "veyra-webmaster"));
  assert.ok(data.services.some((s) => s.serviceId === "veyra-search-api"));
  assert.ok(data.services.some((s) => s.serviceId === "veyra-sdk"));
  assert.ok(!data.services.some((s) => s.serviceId === "veyra-draft"));
});

test("RBAC enforces moderator vs admin vs super-admin and masks API key secrets", async () => {
  const db = createFakeDb({
    veyra_accounts: {
      uid_mod: { uid: "uid_mod", email: "m@x.com", displayName: "Mod", role: "MODERATOR", status: "ACTIVE", emailVerified: true },
      uid_admin: { uid: "uid_admin", email: "a@x.com", displayName: "Admin", role: "ADMIN", status: "ACTIVE", emailVerified: true },
      uid_super: { uid: "uid_super", email: "s@x.com", displayName: "Super", role: "SUPER_ADMIN", status: "ACTIVE", emailVerified: true },
      uid_target: { uid: "uid_target", email: "t@x.com", displayName: "Target", role: "NORMAL_USER", status: "ACTIVE", emailVerified: true },
    },
    developer_api_keys: {
      key1234567890abc: {
        keyId: "key1234567890abc",
        ownerUid: "uid_target",
        label: "Prod Key",
        keyPrefix: "vy_live_ab12",
        secretHash: "deadbeef_MUST_NOT_LEAK",
        status: "ACTIVE",
      },
    },
  });
  const env = { SUPER_ADMIN_UIDS: "uid_super" };
  const deps = makeDeps(db, {
    tok_mod: { user_id: "uid_mod", email: "m@x.com", email_verified: true },
    tok_admin: { user_id: "uid_admin", email: "a@x.com", email_verified: true },
    tok_super: { user_id: "uid_super", email: "s@x.com", email_verified: true },
  });

  // Moderator can view API keys (without secretHash) but cannot suspend users or revoke keys
  const modKeysRes = await handleAdminListApiKeys(authedRequest("https://x/v1/admin/api-keys", "tok_mod"), env, deps);
  const modKeysBody = await modKeysRes.json();
  assert.equal(modKeysRes.status, 200);
  assert.equal(modKeysBody.apiKeys[0].keyPrefix, "vy_live_ab12");
  assert.equal("secretHash" in modKeysBody.apiKeys[0], false);

  const modSuspendRes = await handleAdminSetUserStatus(
    authedRequest("https://x/v1/admin/users/uid_target/status", "tok_mod", { method: "POST", body: { status: "SUSPENDED" } }),
    env,
    "uid_target",
    deps
  );
  assert.equal(modSuspendRes.status, 403);

  const modRevokeRes = await handleAdminRevokeApiKey(
    authedRequest("https://x/v1/admin/api-keys/key1234567890abc/revoke", "tok_mod", { method: "POST" }),
    env,
    "key1234567890abc",
    deps
  );
  assert.equal(modRevokeRes.status, 403);

  // Ordinary admin cannot suspend SUPER_ADMIN or self
  const adminSuspendSuper = await handleAdminSetUserStatus(
    authedRequest("https://x/v1/admin/users/uid_super/status", "tok_admin", { method: "POST", body: { status: "SUSPENDED" } }),
    env,
    "uid_super",
    deps
  );
  assert.equal(adminSuspendSuper.status, 403);

  const adminSuspendSelf = await handleAdminSetUserStatus(
    authedRequest("https://x/v1/admin/users/uid_admin/status", "tok_admin", { method: "POST", body: { status: "SUSPENDED" } }),
    env,
    "uid_admin",
    deps
  );
  assert.equal(adminSuspendSelf.status, 409);

  // Admin can suspend normal user and revoke API key, producing audit logs
  const adminSuspendUser = await handleAdminSetUserStatus(
    authedRequest("https://x/v1/admin/users/uid_target/status", "tok_admin", { method: "POST", body: { status: "SUSPENDED" } }),
    env,
    "uid_target",
    deps
  );
  assert.equal(adminSuspendUser.status, 200);

  const adminRevoke = await handleAdminRevokeApiKey(
    authedRequest("https://x/v1/admin/api-keys/key1234567890abc/revoke", "tok_admin", { method: "POST" }),
    env,
    "key1234567890abc",
    deps
  );
  assert.equal(adminRevoke.status, 200);

  const logsRes = await handleAdminListAuditLogs(authedRequest("https://x/v1/admin/audit-logs", "tok_super"), env, deps);
  const logsBody = await logsRes.json();
  assert.equal(logsRes.status, 200);
  assert.ok(logsBody.auditLogs.some((l) => l.action === "USER_SUSPENDED"));
  assert.ok(logsBody.auditLogs.some((l) => l.action === "API_KEY_REVOKED_BY_ADMIN"));
});

test("ADMIN_EMAILS grants ADMIN only when email_verified is true and never downgrades SUPER_ADMIN", async () => {
  const db = createFakeDb({
    veyra_accounts: {
      uid_super_email: {
        uid: "uid_super_email",
        email: "support@auracommunityact.me",
        displayName: "Aura Super",
        role: "SUPER_ADMIN",
        status: "ACTIVE",
        emailVerified: true,
      },
    },
  });
  const envWithAllowlist = { ADMIN_EMAILS: "support@auracommunityact.me" };
  const deps = makeDeps(db, {
    tok_verified: {
      user_id: "uid_support_verified",
      email: "Support@AuraCommunityAct.me",
      name: "Support",
      email_verified: true,
    },
    tok_unverified: {
      user_id: "uid_support_unverified",
      email: "support@auracommunityact.me",
      name: "Unverified",
      email_verified: false,
    },
    tok_super: {
      user_id: "uid_super_email",
      email: "support@auracommunityact.me",
      name: "Aura Super",
      email_verified: true,
    },
  });

  // Verified email matching ADMIN_EMAILS -> ADMIN (200 on dashboard)
  const verifiedMe = await (
    await handleGetMyAccount(authedRequest("https://x/v1/account/me", "tok_verified"), envWithAllowlist, deps)
  ).json();
  assert.equal(verifiedMe.account.role, "ADMIN");
  assert.ok(verifiedMe.account.permissions.includes("admin.dashboard.view"));
  const verifiedDash = await handleAdminDashboard(
    authedRequest("https://x/v1/admin/dashboard", "tok_verified"),
    envWithAllowlist,
    deps
  );
  assert.equal(verifiedDash.status, 200);

  // Unverified email matching ADMIN_EMAILS -> NORMAL_USER (403 on dashboard)
  const unverifiedMe = await (
    await handleGetMyAccount(authedRequest("https://x/v1/account/me", "tok_unverified"), envWithAllowlist, deps)
  ).json();
  assert.equal(unverifiedMe.account.role, "NORMAL_USER");
  const unverifiedDash = await handleAdminDashboard(
    authedRequest("https://x/v1/admin/dashboard", "tok_unverified"),
    envWithAllowlist,
    deps
  );
  assert.equal(unverifiedDash.status, 403);

  // Without ADMIN_EMAILS env configured -> NORMAL_USER (403 on dashboard)
  const freshDbDeps = makeDeps(createFakeDb(), {
    tok_verified: {
      user_id: "uid_support_fresh",
      email: "support@auracommunityact.me",
      name: "Support",
      email_verified: true,
    },
  });
  const noEnvMe = await (
    await handleGetMyAccount(authedRequest("https://x/v1/account/me", "tok_verified"), {}, freshDbDeps)
  ).json();
  assert.equal(noEnvMe.account.role, "NORMAL_USER");

  // Existing SUPER_ADMIN whose email is in ADMIN_EMAILS stays SUPER_ADMIN
  const superMe = await (
    await handleGetMyAccount(authedRequest("https://x/v1/account/me", "tok_super"), envWithAllowlist, deps)
  ).json();
  assert.equal(superMe.account.role, "SUPER_ADMIN");
});

test("null verifier result returns 401 Invalid or expired authentication token", async () => {
  const db = createFakeDb();
  const deps = {
    getDb: () => db,
    verifyFirebaseIdToken: async () => null,
    sha256Hex: async (v) => crypto.createHash("sha256").update(String(v)).digest("hex"),
  };
  const res = await handleGetMyAccount(authedRequest("https://x/v1/account/me", "tok_expired"), {}, deps);
  const body = await res.json();
  assert.equal(res.status, 401);
  assert.equal(body.error, "Invalid or expired authentication token.");
});

test("Request-based verifyFirebaseIdToken works through worker adapter", async () => {
  const db = createFakeDb();
  const requestBasedVerifier = async (request) => {
    const auth = request.headers.get("Authorization") || "";
    if (auth !== "Bearer tok_valid_req") return null;
    return { uid: "uid_req_1", email: "user@example.com", emailVerified: true };
  };
  const deps = {
    getDb: () => db,
    verifyFirebaseIdToken: async (tokenOrRequest, runtimeEnv) => {
      const authRequest =
        tokenOrRequest instanceof Request
          ? tokenOrRequest
          : new Request("https://internal.veyra.invalid/verify", {
              headers: { Authorization: `Bearer ${String(tokenOrRequest || "").trim()}` },
            });
      return await requestBasedVerifier(authRequest, runtimeEnv);
    },
    sha256Hex: async (v) => crypto.createHash("sha256").update(String(v)).digest("hex"),
  };

  const res = await handleGetMyAccount(authedRequest("https://x/v1/account/me", "tok_valid_req"), {}, deps);
  const body = await res.json();
  assert.equal(res.status, 200);
  assert.equal(body.account.uid, "uid_req_1");
});

