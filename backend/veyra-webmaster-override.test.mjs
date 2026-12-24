import test from "node:test";
import assert from "node:assert/strict";
import {
  handleAdminWebmasterOverride,
  handlePublicSearch,
  deterministicWebsiteId,
  deterministicPageId,
  normalizeCrawlUrl,
} from "./veyra-webmaster-worker.js";

function createMemoryFirestore(initial = {}) {
  const store = {
    websites: new Map(Object.entries(initial.websites || {})),
    website_verifications: new Map(Object.entries(initial.website_verifications || {})),
    sitemaps: new Map(Object.entries(initial.sitemaps || {})),
    indexed_pages: new Map(Object.entries(initial.indexed_pages || {})),
    crawl_jobs: new Map(Object.entries(initial.crawl_jobs || {})),
    crawl_logs: new Map(Object.entries(initial.crawl_logs || {})),
  };
  return {
    store,
    async getDoc(col, id) {
      return store[col]?.get(id) || null;
    },
    async createDocIfAbsent(col, id, data) {
      if (!store[col]) store[col] = new Map();
      if (store[col].has(id)) {
        const err = new Error(`Document ${col}/${id} already exists.`);
        err.code = "ALREADY_EXISTS";
        throw err;
      }
      store[col].set(id, { ...data });
      return store[col].get(id);
    },
    async setDoc(col, id, data) {
      if (!store[col]) store[col] = new Map();
      store[col].set(id, { ...data });
      return store[col].get(id);
    },
    async patchDoc(col, id, updates) {
      const prev = store[col]?.get(id);
      if (!prev) throw new Error(`Missing doc ${col}/${id}`);
      const next = { ...prev, ...updates };
      store[col].set(id, next);
      return next;
    },
    async listCollection(col) {
      const map = store[col] || new Map();
      const documents = [...map.entries()].map(([id, data]) => ({
        name: `projects/p/databases/d/documents/${col}/${id}`,
        ...data,
      }));
      return { documents };
    },
  };
}

const VALID_SECRET = "veyra-test-admin-override-secret-32chars";
const BASE_ENV = { WEBMASTER_ADMIN_SECRET: VALID_SECRET };

function makeOverrideRequest(body, adminKey = VALID_SECRET) {
  const headers = { "Content-Type": "application/json" };
  if (adminKey !== null) headers["X-Veyra-Admin-Key"] = adminKey;
  return new Request("https://veyra-webmaster-api.auralearning.workers.dev/v1/admin/webmaster/override", {
    method: "POST",
    headers,
    body: JSON.stringify(body),
  });
}

function makeFakeFetch({ robotsTxt = "User-agent: *\nAllow: /\n", html = null, status = 200 } = {}) {
  const defaultHtml = `<!doctype html><html><head><title>Aura Docs</title><meta name="description" content="Official Aura browser docs"></head><body><h1>Aura Docs</h1><p>Welcome to Aura Community Act documentation for VEYRA browser.</p></body></html>`;
  return async (url) => {
    const urlStr = String(url);
    if (urlStr.endsWith("/robots.txt")) {
      return new Response(robotsTxt, { status: 200, headers: { "Content-Type": "text/plain" } });
    }
    return new Response(html ?? defaultHtml, {
      status,
      headers: { "Content-Type": "text/html; charset=utf-8" },
    });
  };
}

test("override fails closed when WEBMASTER_ADMIN_SECRET is unset or too short", async () => {
  const db = createMemoryFirestore();
  const r1 = await handleAdminWebmasterOverride(
    makeOverrideRequest({ action: "submit_domain", domain: "example.org" }),
    {},
    { firestore: db, skipDnsCheck: true }
  );
  assert.equal(r1.status, 503);

  const r2 = await handleAdminWebmasterOverride(
    makeOverrideRequest({ action: "submit_domain", domain: "example.org" }, "short"),
    { WEBMASTER_ADMIN_SECRET: "short" },
    { firestore: db, skipDnsCheck: true }
  );
  assert.equal(r2.status, 503);
});

test("override requires exact X-Veyra-Admin-Key header", async () => {
  const db = createMemoryFirestore();
  const missing = await handleAdminWebmasterOverride(
    makeOverrideRequest({ action: "submit_domain", domain: "example.org" }, null),
    BASE_ENV,
    { firestore: db, skipDnsCheck: true }
  );
  assert.equal(missing.status, 401);

  const wrong = await handleAdminWebmasterOverride(
    makeOverrideRequest({ action: "submit_domain", domain: "example.org" }, "wrong-key-value-123456"),
    BASE_ENV,
    { firestore: db, skipDnsCheck: true }
  );
  assert.equal(wrong.status, 403);
});

test("override rejects invalid actions and SSRF loopback/private domains", async () => {
  const db = createMemoryFirestore();
  const badAction = await handleAdminWebmasterOverride(
    makeOverrideRequest({ action: "delete_everything", domain: "example.org" }),
    BASE_ENV,
    { firestore: db, skipDnsCheck: true }
  );
  assert.equal(badAction.status, 400);

  const ssrf = await handleAdminWebmasterOverride(
    makeOverrideRequest({ action: "submit_domain", domain: "127.0.0.1" }),
    BASE_ENV,
    { firestore: db, skipDnsCheck: true }
  );
  assert.equal(ssrf.status, 400);

  const local = await handleAdminWebmasterOverride(
    makeOverrideRequest({ action: "submit_url", target_value: "http://localhost:8080/admin", domain: "localhost" }),
    BASE_ENV,
    { firestore: db, skipDnsCheck: true }
  );
  assert.equal(local.status, 400);
});

test("submit_domain creates verified site, crawls via queue, and confirms INDEXED", async () => {
  const db = createMemoryFirestore();
  const resp = await handleAdminWebmasterOverride(
    makeOverrideRequest({
      action: "submit_domain",
      target_type: "domain",
      target_value: "auracommunityact.me",
      domain: "auracommunityact.me",
      requested_by: "auracommunityact@gmail.com",
    }),
    BASE_ENV,
    { firestore: db, fetchImpl: makeFakeFetch(), skipDnsCheck: true }
  );

  assert.equal(resp.status, 200);
  const data = await resp.json();
  assert.equal(data.ok, true);
  assert.equal(data.indexed, true);
  assert.equal(data.status, "INDEXED");

  const websiteId = await deterministicWebsiteId("auracommunityact.me");
  const siteDoc = await db.getDoc("websites", websiteId);
  assert.equal(siteDoc.verificationStatus, "VERIFIED");

  const searchResp = await handlePublicSearch(
    new Request("https://veyra-webmaster-api.auralearning.workers.dev/v1/search?q=Aura+Docs"),
    BASE_ENV,
    { firestore: db, fetchImpl: makeFakeFetch() }
  );
  const searchData = await searchResp.json();
  assert.equal(searchData.totalResults, 1);
});

test("submit_url respects robots.txt and noindex without falsely claiming INDEXED", async () => {
  const db = createMemoryFirestore();
  const blockedResp = await handleAdminWebmasterOverride(
    makeOverrideRequest({
      action: "submit_url",
      target_type: "url",
      target_value: "https://auracommunityact.me/private",
      domain: "auracommunityact.me",
    }),
    BASE_ENV,
    {
      firestore: db,
      fetchImpl: makeFakeFetch({ robotsTxt: "User-agent: *\nDisallow: /private\n" }),
      skipDnsCheck: true,
    }
  );
  assert.equal(blockedResp.status, 422);
  const blocked = await blockedResp.json();
  assert.equal(blocked.indexed, false);
  assert.equal(blocked.status, "BLOCKED_ROBOTS");

  const noindexResp = await handleAdminWebmasterOverride(
    makeOverrideRequest({
      action: "submit_url",
      target_type: "url",
      target_value: "https://auracommunityact.me/draft",
      domain: "auracommunityact.me",
    }),
    BASE_ENV,
    {
      firestore: db,
      fetchImpl: makeFakeFetch({
        html: `<html><head><title>Draft</title><meta name="robots" content="noindex"></head><body>Hidden</body></html>`,
      }),
      skipDnsCheck: true,
    }
  );
  assert.equal(noindexResp.status, 422);
  const noindex = await noindexResp.json();
  assert.equal(noindex.indexed, false);
  assert.equal(noindex.status, "NOINDEX");
});

test("reindex preserves existing ownerUid and remove_url hides page from public search", async () => {
  const websiteId = await deterministicWebsiteId("auracommunityact.me");
  const targetUrl = normalizeCrawlUrl("https://auracommunityact.me/guide");
  const db = createMemoryFirestore({
    websites: {
      [websiteId]: {
        websiteId,
        ownerUid: "original_owner_uid",
        domain: "auracommunityact.me",
        normalizedDomain: "auracommunityact.me",
        verificationStatus: "VERIFIED",
        verificationMethod: "HTML_META_TAG",
        verificationTokenHash: "abc123",
      },
    },
  });

  const reindexResp = await handleAdminWebmasterOverride(
    makeOverrideRequest({
      action: "reindex",
      target_type: "url",
      target_value: targetUrl,
      domain: "auracommunityact.me",
      requested_by: "auracommunityact@gmail.com",
    }),
    BASE_ENV,
    { firestore: db, fetchImpl: makeFakeFetch(), skipDnsCheck: true }
  );
  assert.equal(reindexResp.status, 200);
  assert.equal((await reindexResp.json()).status, "INDEXED");
  assert.equal((await db.getDoc("websites", websiteId)).ownerUid, "original_owner_uid");

  const pageId = await deterministicPageId(websiteId, targetUrl);
  assert.equal((await db.getDoc("indexed_pages", pageId)).status, "INDEXED");

  const removeResp = await handleAdminWebmasterOverride(
    makeOverrideRequest({
      action: "remove_url",
      target_type: "url",
      target_value: targetUrl,
      domain: "auracommunityact.me",
      requested_by: "auracommunityact@gmail.com",
    }),
    BASE_ENV,
    { firestore: db, fetchImpl: makeFakeFetch(), skipDnsCheck: true }
  );
  assert.equal(removeResp.status, 200);
  const removed = await removeResp.json();
  assert.equal(removed.removed, true);
  assert.equal(removed.status, "REMOVED");
  assert.equal((await db.getDoc("indexed_pages", pageId)).status, "REMOVED");

  const searchAfter = await handlePublicSearch(
    new Request("https://veyra-webmaster-api.auralearning.workers.dev/v1/search?q=Aura+Docs"),
    BASE_ENV,
    { firestore: db, fetchImpl: makeFakeFetch() }
  );
  assert.equal((await searchAfter.json()).totalResults, 0);
});
