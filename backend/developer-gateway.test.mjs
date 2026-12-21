import assert from "node:assert/strict";
import test from "node:test";
import {
  DEFAULT_RATE_LIMIT_PER_MINUTE,
  DEVELOPER_KEY_COLLECTION,
  DEVELOPER_LOGS_COLLECTION,
  DEVELOPER_USAGE_COLLECTION,
  MAX_ACTIVE_KEYS_PER_USER,
  handleCreateDeveloperKey,
  handleDeveloperDocs,
  handleDeveloperOpenSearchXml,
  handleDeveloperSearch,
  handleDeveloperSuggest,
  handleDeveloperUsage,
  handleListDeveloperKeys,
  handleRegenerateDeveloperKey,
  handleRevokeDeveloperKey,
} from "./developer-gateway.js";
import {
  handlePublicSearch,
  handleSearchSuggest,
  sha256Hex,
  timingSafeEqualHex,
} from "./veyra-webmaster-worker.js";

function createInMemoryDb() {
  const store = new Map();
  const key = (col, id) => `${col}/${id}`;
  return {
    store,
    async getDoc(col, id) {
      const val = store.get(key(col, id));
      return val ? structuredClone(val) : null;
    },
    async listCollection(col) {
      const prefix = `${col}/`;
      const docs = [];
      for (const [k, v] of store.entries()) {
        if (k.startsWith(prefix)) docs.push(structuredClone(v));
      }
      return { documents: docs };
    },
    async createDocIfAbsent(col, id, data) {
      const k = key(col, id);
      if (store.has(k)) {
        const err = new Error("Already exists");
        err.code = "ALREADY_EXISTS";
        throw err;
      }
      store.set(k, structuredClone(data));
      return structuredClone(data);
    },
    async setDoc(col, id, data) {
      const k = key(col, id);
      store.set(k, structuredClone(data));
      return structuredClone(data);
    },
    async patchDoc(col, id, updates) {
      const k = key(col, id);
      const prev = store.get(k);
      if (!prev) throw new Error(`Missing ${k}`);
      const next = { ...prev, ...structuredClone(updates) };
      store.set(k, next);
      return structuredClone(next);
    },
  };
}

function seedIndexedPage(db) {
  db.store.set("indexed_pages/page_1", {
    pageId: "page_1",
    url: "https://auracommunityact.me/privacy",
    canonicalUrl: "https://auracommunityact.me/privacy",
    domain: "auracommunityact.me",
    title: "VEYRA Privacy Architecture",
    description: "Independent privacy-first search engine built by AURA COMMUNITY ACT.",
    bodyText: "VEYRA Browser and Search operate without cross-site tracking.",
    h1: ["Privacy Architecture"],
    wordCount: 95,
    status: "INDEXED",
    lastCrawledAt: "2026-12-20T12:00:00Z",
  });
}

function buildDeps(db, { nowRef = { value: Date.parse("2026-12-20T15:00:10Z") } } = {}) {
  const users = new Map([
    ["tok-alice", { uid: "uid_alice", email: "alice@example.com", emailVerified: true }],
    ["tok-bob", { uid: "uid_bob", email: "bob@example.com", emailVerified: true }],
  ]);

  return {
    getDb: () => db,
    verifyFirebaseIdToken: async (req) => {
      const auth = req.headers.get("Authorization") || "";
      if (!auth.startsWith("Bearer ")) return null;
      return users.get(auth.slice(7).trim()) || null;
    },
    sha256Hex,
    timingSafeEqualHex,
    nowMs: () => nowRef.value,
    handlePublicSearch: (req, env) => handlePublicSearch(req, env, { firestore: db }),
    handleSearchSuggest: (req, env) => handleSearchSuggest(req, env, { firestore: db }),
  };
}

test("developer API key lifecycle stores only SHA-256 hash and enforces account isolation", async () => {
  const db = createInMemoryDb();
  const deps = buildDeps(db);

  // Unauthenticated create -> 401
  const unauthRes = await handleCreateDeveloperKey(
    new Request("https://veyra.test/v1/developer/keys", {
      method: "POST",
      body: JSON.stringify({ label: "Test Key" }),
    }),
    {},
    deps
  );
  assert.equal(unauthRes.status, 401);

  // Invalid label -> 400
  const badLabelRes = await handleCreateDeveloperKey(
    new Request("https://veyra.test/v1/developer/keys", {
      method: "POST",
      headers: { Authorization: "Bearer tok-alice" },
      body: JSON.stringify({ label: "x" }),
    }),
    {},
    deps
  );
  assert.equal(badLabelRes.status, 400);

  // Valid create -> 201 with one-time plaintext apiKey
  const createRes = await handleCreateDeveloperKey(
    new Request("https://veyra.test/v1/developer/keys", {
      method: "POST",
      headers: { Authorization: "Bearer tok-alice" },
      body: JSON.stringify({ label: "  Production   App  " }),
    }),
    {},
    deps
  );
  assert.equal(createRes.status, 201);
  const created = await createRes.json();
  assert.equal(created.ok, true);
  assert.match(created.apiKey, /^veyra_live_[a-f0-9]{16}_[A-Za-z0-9_-]{32,64}$/);
  assert.equal(created.key.label, "Production App");
  assert.equal(created.key.status, "ACTIVE");
  assert.equal("secretHash" in created.key, false);

  // Confirm Firestore stores ONLY SHA-256 hash, never plaintext key
  const stored = await db.getDoc(DEVELOPER_KEY_COLLECTION, created.key.keyId);
  assert.equal(stored.secretHash, await sha256Hex(created.apiKey));
  assert.equal(JSON.stringify(stored).includes(created.apiKey), false);

  // Bob cannot list Alice's key
  const bobListRes = await handleListDeveloperKeys(
    new Request("https://veyra.test/v1/developer/keys", {
      headers: { Authorization: "Bearer tok-bob" },
    }),
    {},
    deps
  );
  const bobList = await bobListRes.json();
  assert.equal(bobList.keys.length, 0);

  // Bob cannot revoke or regenerate Alice's key -> 403
  const bobRevoke = await handleRevokeDeveloperKey(
    new Request(`https://veyra.test/v1/developer/keys/${created.key.keyId}/revoke`, {
      method: "POST",
      headers: { Authorization: "Bearer tok-bob" },
    }),
    {},
    created.key.keyId,
    deps
  );
  assert.equal(bobRevoke.status, 403);

  const bobRegen = await handleRegenerateDeveloperKey(
    new Request(`https://veyra.test/v1/developer/keys/${created.key.keyId}/regenerate`, {
      method: "POST",
      headers: { Authorization: "Bearer tok-bob" },
    }),
    {},
    created.key.keyId,
    deps
  );
  assert.equal(bobRegen.status, 403);

  // Alice lists her key without secretHash
  const aliceListRes = await handleListDeveloperKeys(
    new Request("https://veyra.test/v1/developer/keys", {
      headers: { Authorization: "Bearer tok-alice" },
    }),
    {},
    deps
  );
  const aliceList = await aliceListRes.json();
  assert.equal(aliceList.keys.length, 1);
  assert.equal(aliceList.keys[0].keyId, created.key.keyId);
  assert.equal("secretHash" in aliceList.keys[0], false);
});

test("developer search and suggest authenticate via header, reuse live index, log privacy-safely, regenerate, and revoke", async () => {
  const db = createInMemoryDb();
  seedIndexedPage(db);
  const deps = buildDeps(db);

  const createRes = await handleCreateDeveloperKey(
    new Request("https://veyra.test/v1/developer/keys", {
      method: "POST",
      headers: { Authorization: "Bearer tok-alice" },
      body: JSON.stringify({ label: "Android Client" }),
    }),
    {},
    deps
  );
  const { apiKey, key } = await createRes.json();

  // Reject API key in query string -> 400
  const qsRes = await handleDeveloperSearch(
    new Request(`https://veyra.test/v1/developer/search?q=privacy&api_key=${apiKey}`),
    {},
    deps
  );
  assert.equal(qsRes.status, 400);

  // Reject missing API key -> 401
  const missingRes = await handleDeveloperSearch(
    new Request("https://veyra.test/v1/developer/search?q=privacy"),
    {},
    deps
  );
  assert.equal(missingRes.status, 401);

  // Valid X-API-Key search -> 200 with rate limit headers & real index results
  const searchRes = await handleDeveloperSearch(
    new Request("https://veyra.test/v1/developer/search?q=privacy&limit=5", {
      headers: { "X-API-Key": apiKey },
    }),
    {},
    deps
  );
  assert.equal(searchRes.status, 200);
  assert.equal(searchRes.headers.get("X-RateLimit-Limit-Minute"), String(DEFAULT_RATE_LIMIT_PER_MINUTE));
  assert.equal(searchRes.headers.get("X-RateLimit-Remaining-Minute"), String(DEFAULT_RATE_LIMIT_PER_MINUTE - 1));
  const searchJson = await searchRes.json();
  assert.equal(searchJson.ok, true);
  assert.equal(searchJson.apiVersion, "v1");
  assert.equal(searchJson.totalResults, 1);
  assert.equal(searchJson.results[0].url, "https://auracommunityact.me/privacy");

  // Valid Authorization: ApiKey suggest -> 200
  const suggestRes = await handleDeveloperSuggest(
    new Request("https://veyra.test/v1/developer/search/suggest?q=priv", {
      headers: { Authorization: `ApiKey ${apiKey}` },
    }),
    {},
    deps
  );
  assert.equal(suggestRes.status, 200);
  const suggestJson = await suggestRes.json();
  assert.equal(suggestJson.suggestions.includes("VEYRA Privacy Architecture"), true);

  // Verify access logs contain NO plaintext key and NO raw query string
  const logs = (await db.listCollection(DEVELOPER_LOGS_COLLECTION)).documents;
  assert.equal(logs.length, 2);
  assert.equal(JSON.stringify(logs).includes(apiKey), false);
  assert.equal(JSON.stringify(logs).includes("privacy"), false);

  // Usage endpoint aggregates counts and recentLogs
  const usageRes = await handleDeveloperUsage(
    new Request("https://veyra.test/v1/developer/usage", {
      headers: { Authorization: "Bearer tok-alice" },
    }),
    {},
    deps
  );
  assert.equal(usageRes.status, 200);
  const usageJson = await usageRes.json();
  assert.equal(usageJson.summary.totalRequests, 2);
  assert.equal(usageJson.summary.activeKeysCount, 1);
  assert.equal(usageJson.recentLogs.length, 2);

  // Regenerate key -> old secret fails immediately with 401, new secret succeeds
  const regenRes = await handleRegenerateDeveloperKey(
    new Request(`https://veyra.test/v1/developer/keys/${key.keyId}/regenerate`, {
      method: "POST",
      headers: { Authorization: "Bearer tok-alice" },
    }),
    {},
    key.keyId,
    deps
  );
  assert.equal(regenRes.status, 200);
  const regen = await regenRes.json();
  assert.notEqual(regen.apiKey, apiKey);
  assert.equal(regen.key.secretVersion, 2);

  const oldKeyRes = await handleDeveloperSearch(
    new Request("https://veyra.test/v1/developer/search?q=privacy", {
      headers: { "X-API-Key": apiKey },
    }),
    {},
    deps
  );
  assert.equal(oldKeyRes.status, 401);

  const newKeyRes = await handleDeveloperSearch(
    new Request("https://veyra.test/v1/developer/search?q=privacy", {
      headers: { "X-API-Key": regen.apiKey },
    }),
    {},
    deps
  );
  assert.equal(newKeyRes.status, 200);

  // Revoke key -> subsequent calls fail with 403 KEY_REVOKED
  const revokeRes = await handleRevokeDeveloperKey(
    new Request(`https://veyra.test/v1/developer/keys/${key.keyId}/revoke`, {
      method: "POST",
      headers: { Authorization: "Bearer tok-alice" },
    }),
    {},
    key.keyId,
    deps
  );
  assert.equal(revokeRes.status, 200);
  assert.equal((await revokeRes.json()).key.status, "REVOKED");

  const afterRevokeRes = await handleDeveloperSearch(
    new Request("https://veyra.test/v1/developer/search?q=privacy", {
      headers: { "X-API-Key": regen.apiKey },
    }),
    {},
    deps
  );
  assert.equal(afterRevokeRes.status, 403);
  assert.equal((await afterRevokeRes.json()).code, "KEY_REVOKED");
});

test("enforces per-key minute rate limits, daily quotas, and max active keys per account", async () => {
  const db = createInMemoryDb();
  seedIndexedPage(db);
  const nowRef = { value: Date.parse("2026-12-20T15:00:10Z") };
  const deps = buildDeps(db, { nowRef });

  // Create max active keys -> next fails with 429 KEY_LIMIT_REACHED
  let firstKey = null;
  for (let i = 0; i < MAX_ACTIVE_KEYS_PER_USER; i++) {
    const res = await handleCreateDeveloperKey(
      new Request("https://veyra.test/v1/developer/keys", {
        method: "POST",
        headers: { Authorization: "Bearer tok-alice" },
        body: JSON.stringify({ label: `Key ${i + 1}` }),
      }),
      {},
      deps
    );
    assert.equal(res.status, 201);
    if (i === 0) firstKey = await res.json();
  }
  const overLimitRes = await handleCreateDeveloperKey(
    new Request("https://veyra.test/v1/developer/keys", {
      method: "POST",
      headers: { Authorization: "Bearer tok-alice" },
      body: JSON.stringify({ label: "Overflow Key" }),
    }),
    {},
    deps
  );
  assert.equal(overLimitRes.status, 429);
  assert.equal((await overLimitRes.json()).code, "KEY_LIMIT_REACHED");

  // Seed minute limit exhausted -> 429 RATE_LIMIT_EXCEEDED with Retry-After
  await db.setDoc(DEVELOPER_USAGE_COLLECTION, firstKey.key.keyId, {
    keyId: firstKey.key.keyId,
    ownerUid: "uid_alice",
    minuteBucket: "2026-12-20T15:00",
    minuteCount: DEFAULT_RATE_LIMIT_PER_MINUTE,
    dayBucket: "2026-12-20",
    dayCount: DEFAULT_RATE_LIMIT_PER_MINUTE,
    totalRequests: DEFAULT_RATE_LIMIT_PER_MINUTE,
  });
  const rlRes = await handleDeveloperSearch(
    new Request("https://veyra.test/v1/developer/search?q=privacy", {
      headers: { "X-API-Key": firstKey.apiKey },
    }),
    {},
    deps
  );
  assert.equal(rlRes.status, 429);
  assert.equal((await rlRes.json()).code, "RATE_LIMIT_EXCEEDED");
  assert.ok(Number(rlRes.headers.get("Retry-After")) >= 1);

  // Seed daily quota exhausted -> 429 QUOTA_EXCEEDED
  await db.setDoc(DEVELOPER_USAGE_COLLECTION, firstKey.key.keyId, {
    keyId: firstKey.key.keyId,
    ownerUid: "uid_alice",
    minuteBucket: "2026-12-20T15:00",
    minuteCount: 0,
    dayBucket: "2026-12-20",
    dayCount: 1000,
    totalRequests: 1000,
  });
  const quotaRes = await handleDeveloperSearch(
    new Request("https://veyra.test/v1/developer/search?q=privacy", {
      headers: { "X-API-Key": firstKey.apiKey },
    }),
    {},
    deps
  );
  assert.equal(quotaRes.status, 429);
  assert.equal((await quotaRes.json()).code, "QUOTA_EXCEEDED");
});

test("developer docs and OpenSearch XML endpoints expose stable contracts", async () => {
  const docsRes = handleDeveloperDocs(
    new Request("https://veyra-webmaster-api.auralearning.workers.dev/v1/developer/docs")
  );
  assert.equal(docsRes.status, 200);
  const docs = await docsRes.json();
  assert.equal(docs.ok, true);
  assert.equal(docs.apiVersion, "v1");
  assert.equal(docs.endpoints.search.path, "/v1/developer/search");
  assert.equal(docs.endpoints.suggest.path, "/v1/developer/search/suggest");
  assert.ok(docs.browserIntegration.openSearchDescriptorUrl.endsWith("/v1/developer/opensearch.xml"));

  const xmlRes = handleDeveloperOpenSearchXml(
    new Request("https://veyra-webmaster-api.auralearning.workers.dev/v1/developer/opensearch.xml")
  );
  assert.equal(xmlRes.status, 200);
  assert.ok(xmlRes.headers.get("Content-Type")?.includes("opensearchdescription+xml"));
  const xml = await xmlRes.text();
  assert.ok(xml.includes("<ShortName>VEYRA Search</ShortName>"));
  assert.ok(xml.includes("searchTerms"));
});
