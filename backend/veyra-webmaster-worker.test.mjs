import test from "node:test";
import assert from "node:assert/strict";
import worker, {
  normalizeDomain,
  sha256Hex,
  isBlockedIpAddress,
  safeFetchText,
  parseRobotsTxt,
  isUrlAllowedByRobots,
  parseSitemapXml,
  verifyHtmlFileContent,
  verifyHtmlMetaTag,
  verifyDnsTxtAnswers,
  createFirestoreRestClient,
  handleVerifyWebsite,
  handleRegisterWebsite,
  handleDiscoverSitemaps,
  handleRequestCrawlOrInspect,
  extractHtmlContent,
  handlePublicSearch,
  handleSearchSuggest,
  handleIndexStats,
  processCrawlQueue,
  handleRunCrawl,
  handleRetryFailedJobs,
  handleWebsiteStats,
  normalizeCrawlUrl,
  deterministicPageId,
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

const aliceAuth = async () => ({ uid: "alice_1", email: "alice@example.org", emailVerified: true });

test("domain normalization rejects localhost, IP literals, schemes with spaces, trailing dots, and strips www", () => {
  assert.equal(normalizeDomain("https://www.Docs.Example.ORG/path?a=1"), "docs.example.org");
  assert.equal(normalizeDomain("HTTPS://www.Example.org./foo?x=1#frag"), "example.org");
  assert.equal(normalizeDomain("example.org.."), "example.org");
  assert.equal(normalizeDomain("example.org"), "example.org");
  assert.equal(normalizeDomain("localhost"), null);
  assert.equal(normalizeDomain("127.0.0.1"), null);
  assert.equal(normalizeDomain("192.168.1.5"), null);
  assert.equal(normalizeDomain("internal.local"), null);
  assert.equal(normalizeDomain("metadata.google.internal"), null);
  assert.equal(normalizeDomain("not a domain"), null);
});

test("SSRF IP guard blocks RFC1918, loopback, link-local, CGNAT, ULA, and IPv4-mapped IPv6", () => {
  for (const blocked of [
    "127.0.0.1",
    "10.0.0.5",
    "172.16.4.2",
    "192.168.0.1",
    "169.254.169.254",
    "100.64.12.1",
    "0.0.0.0",
    "::1",
    "fe80::1",
    "fc00::1",
    "::ffff:127.0.0.1",
    "::ffff:169.254.169.254",
    "::ffff:7f00:1",
  ]) {
    assert.equal(isBlockedIpAddress(blocked), true, `Expected ${blocked} to be blocked`);
  }
  assert.equal(isBlockedIpAddress("93.184.216.34"), false);
  assert.equal(isBlockedIpAddress("2606:2800:220:1:248:1893:25c8:1946"), false);
});

test("SSRF redirect guard blocks cross-domain and private-IP redirects", async () => {
  const fetchMock = async (url) => {
    if (String(url).startsWith("https://cloudflare-dns.com/dns-query")) {
      return new Response(
        JSON.stringify({ Answer: [{ type: 1, data: "93.184.216.34" }] }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    }
    if (url === "https://example.org/veyra-site-verification.html") {
      return new Response(null, {
        status: 302,
        headers: { Location: "https://evil-attacker.com/steal" },
      });
    }
    return new Response("ok", { status: 200 });
  };

  await assert.rejects(
    () =>
      safeFetchText("https://example.org/veyra-site-verification.html", {
        allowedRootDomain: "example.org",
        fetchImpl: fetchMock,
      }),
    /escapes verified domain scope/
  );
});

test("DNS rebinding protection blocks public domain resolving to 169.254.169.254 or 10.0.0.1", async () => {
  const rebindFetch = async (url) => {
    if (String(url).includes("type=A&") || String(url).includes("type=A")) {
      return new Response(
        JSON.stringify({ Answer: [{ type: 1, data: "169.254.169.254" }] }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    }
    return new Response(JSON.stringify({ Answer: [] }), { status: 200 });
  };

  await assert.rejects(
    () =>
      safeFetchText("https://rebind.example.org/", {
        allowedRootDomain: "rebind.example.org",
        fetchImpl: rebindFetch,
      }),
    /Blocked private or reserved DNS resolution/
  );
});

test("HTML file, Meta tag, and DNS TXT verification helpers validate exact tokens", () => {
  const token = "veyra-verify-abc123def4567890";
  assert.equal(verifyHtmlFileContent(`veyra-site-verification: ${token}`, token), true);
  assert.equal(verifyHtmlFileContent(`veyra-site-verification: wrong`, token), false);

  assert.equal(
    verifyHtmlMetaTag(
      `<head><meta content="${token}" name="veyra-site-verification" /></head>`,
      token
    ),
    true
  );
  assert.equal(
    verifyHtmlMetaTag(`<head><meta name="veyra-site-verification" content="other" /></head>`, token),
    false
  );

  assert.equal(
    verifyDnsTxtAnswers([{ type: 16, data: `"veyra-verification=" "${token}"` }], token),
    true
  );
  assert.equal(
    verifyDnsTxtAnswers([{ type: 16, data: `"veyra-verification=wrong"` }], token),
    false
  );
});

test("robots.txt parser handles VEYRABot precedence, Allow/Disallow specificity, Crawl-delay, and Sitemap", () => {
  const robots = `
    User-agent: *
    Disallow: /

    User-agent: VEYRABot
    Disallow: /private/
    Allow: /private/public-faq.html
    Crawl-delay: 5
    Sitemap: https://example.org/sitemap.xml
    Sitemap: https://other-site.com/evil-sitemap.xml
  `;
  const policy = parseRobotsTxt(robots, "example.org");
  assert.equal(policy.matchedAgent, "VEYRABot");
  assert.equal(policy.crawlDelaySeconds, 5);
  assert.deepEqual(policy.sitemaps, ["https://example.org/sitemap.xml"]);
  assert.equal(isUrlAllowedByRobots(policy, "https://example.org/docs/intro"), true);
  assert.equal(isUrlAllowedByRobots(policy, "https://example.org/private/secret"), false);
  assert.equal(isUrlAllowedByRobots(policy, "https://example.org/private/public-faq.html"), true);
});

test("XML sitemap parser rejects XXE/DOCTYPE, parses urlset & sitemapindex, and filters external domains", () => {
  assert.throws(
    () => parseSitemapXml(`<!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><urlset/>`, "example.org"),
    /DOCTYPE and ENTITY declarations are forbidden/
  );

  const indexXml = `<?xml version="1.0" encoding="UTF-8"?>
    <sitemapindex xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
      <sitemap><loc>https://example.org/sitemap-docs.xml</loc><lastmod>2026-12-01</lastmod></sitemap>
      <sitemap><loc>https://evil.com/sitemap.xml</loc></sitemap>
    </sitemapindex>`;
  const parsedIdx = parseSitemapXml(indexXml, "example.org");
  assert.equal(parsedIdx.kind, "SITEMAP_INDEX");
  assert.equal(parsedIdx.childSitemaps.length, 1);
  assert.equal(parsedIdx.childSitemaps[0].loc, "https://example.org/sitemap-docs.xml");

  const urlsetXml = `<?xml version="1.0" encoding="UTF-8"?>
    <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
      <url><loc>https://example.org/docs</loc><lastmod>2026-12-10</lastmod></url>
      <url><loc>https://blog.example.org/post-1</loc></url>
      <url><loc>https://thirdparty.net/spam</loc></url>
    </urlset>`;
  const parsedUrls = parseSitemapXml(urlsetXml, "example.org");
  assert.equal(parsedUrls.kind, "URLSET");
  assert.equal(parsedUrls.urls.length, 2);
});

test("Worker end-to-end: verify website via Meta tag & DNS TXT, then discover sitemapindex & queue CRAWL_PENDING without marking INDEXED", async () => {
  const token = "veyra-verify-9f8e7d6c5b4a3210";
  const tokenHash = await sha256Hex(token);
  const db = createMemoryFirestore({
    websites: {
      site_example: {
        websiteId: "site_example",
        ownerUid: "alice_1",
        domain: "example.org",
        normalizedDomain: "example.org",
        verificationStatus: "PENDING_VERIFICATION",
        verificationMethod: "HTML_META_TAG",
        verificationTokenHash: tokenHash,
        robotsUrl: "https://example.org/robots.txt",
      },
    },
  });

  const fetchMock = async (url) => {
    const u = String(url);
    if (u.startsWith("https://cloudflare-dns.com/dns-query")) {
      if (u.includes("type=TXT")) {
        return new Response(
          JSON.stringify({ Answer: [{ type: 16, data: `"veyra-verification=${token}"` }] }),
          { status: 200 }
        );
      }
      if (u.includes("type=A")) {
        return new Response(
          JSON.stringify({ Answer: [{ type: 1, data: "93.184.216.34" }] }),
          { status: 200 }
        );
      }
      return new Response(JSON.stringify({ Answer: [] }), { status: 200 });
    }
    if (u === "https://example.org/") {
      return new Response(
        `<html><head><title>Example Home</title><meta name="veyra-site-verification" content="${token}" /></head></html>`,
        { status: 200 }
      );
    }
    if (u === "https://example.org/robots.txt") {
      return new Response(
        `User-agent: VEYRABot\nDisallow: /admin/\nCrawl-delay: 2\nSitemap: https://example.org/sitemap-index.xml\n`,
        { status: 200 }
      );
    }
    if (u === "https://example.org/sitemap-index.xml") {
      return new Response(
        `<sitemapindex><sitemap><loc>https://example.org/sitemap-pages.xml</loc></sitemap></sitemapindex>`,
        { status: 200 }
      );
    }
    if (u === "https://example.org/sitemap-pages.xml") {
      return new Response(
        `<urlset>
          <url><loc>https://example.org/</loc></url>
          <url><loc>https://example.org/about</loc></url>
          <url><loc>https://example.org/admin/panel</loc></url>
        </urlset>`,
        { status: 200 }
      );
    }
    return new Response("Not Found", { status: 404 });
  };

  // 1. Verify via HTML Meta Tag
  const verifyRes = await handleVerifyWebsite(
    new Request("https://worker.test/v1/webmaster/verify", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        websiteId: "site_example",
        method: "HTML_META_TAG",
        verificationToken: token,
      }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: db, fetchImpl: fetchMock }
  );
  assert.equal(verifyRes.status, 200);
  const verifyJson = await verifyRes.json();
  assert.equal(verifyJson.verified, true);
  assert.equal(db.store.websites.get("site_example").verificationStatus, "VERIFIED");
  assert.equal(db.store.website_verifications.size, 1);

  // 2. Also verify DNS TXT fails cleanly when wrong token submitted (token hash mismatch -> 403)
  const wrongTokenRes = await handleVerifyWebsite(
    new Request("https://worker.test/v1/webmaster/verify", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        websiteId: "site_example",
        method: "DNS_TXT",
        verificationToken: "veyra-verify-wrong-token-value",
      }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: db, fetchImpl: fetchMock }
  );
  assert.equal(wrongTokenRes.status, 403);

  // 3. Discover sitemaps (index + child urlset) -> 2 eligible URLs queued as CRAWL_PENDING, /admin/panel blocked by robots
  const smRes = await handleDiscoverSitemaps(
    new Request("https://worker.test/v1/webmaster/discover-sitemaps", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ websiteId: "site_example" }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: db, fetchImpl: fetchMock }
  );
  assert.equal(smRes.status, 200);
  const smJson = await smRes.json();
  assert.equal(smJson.queuedCrawlJobs, 2);
  assert.equal(smJson.blockedByRobotsCount, 1);
  assert.equal(db.store.sitemaps.size, 2);
  assert.equal(db.store.crawl_jobs.size, 2);
  assert.equal(db.store.indexed_pages.size, 0); // Must NEVER mark indexed from sitemap alone

  // 4. Inspect URL checks live robots + HTTP status honestly
  const inspectBlocked = await handleRequestCrawlOrInspect(
    new Request("https://worker.test/v1/webmaster/inspect-url", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        websiteId: "site_example",
        targetUrl: "https://example.org/admin/panel",
      }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: db, fetchImpl: fetchMock, mode: "inspect" }
  );
  const inspectJson = await inspectBlocked.json();
  assert.equal(inspectJson.robotsAllowed, false);
  assert.equal(inspectJson.indexStatus, "BLOCKED_ROBOTS");
});

test("extractHtmlContent extracts title, description, canonical, headings, body text, and noindex", () => {
  const html = `
    <html>
      <head>
        <title>Veyra Independent Search Engine</title>
        <meta name="description" content="Open web crawling and indexing." />
        <link rel="canonical" href="https://veyra.search/about" />
        <meta name="robots" content="index, follow" />
      </head>
      <body>
        <nav>Menu links</nav>
        <h1>Independent Search</h1>
        <p>Veyra indexes the open web independently.</p>
        <footer>Footer info</footer>
      </body>
    </html>
  `;
  const extracted = extractHtmlContent(html, "https://veyra.search/about");
  assert.equal(extracted.title, "Veyra Independent Search Engine");
  assert.equal(extracted.description, "Open web crawling and indexing.");
  assert.equal(extracted.canonicalUrl, "https://veyra.search/about");
  assert.deepEqual(extracted.h1, ["Independent Search"]);
  assert.equal(extracted.noindex, false);
  assert.equal(extracted.wordCount > 0, true);
});

const bobAuth = async () => ({ uid: "bob_2", email: "bob@example.org", emailVerified: true });

test("registerWebsite: new registration ignores spoofed ownerUid, handles www normalization, and stores hashed token only", async () => {
  const db = createMemoryFirestore();
  const tokHash = await sha256Hex("veyra-verify-client-secret-token");

  const res = await handleRegisterWebsite(
    new Request("https://worker.test/v1/webmaster/register", {
      method: "POST",
      headers: {
        Authorization: "Bearer alice-token",
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        domain: "HTTPS://WWW.Example.ORG./docs?q=1#top",
        ownerUid: "spoofed_other_uid",
        verificationMethod: "DNS_TXT",
        verificationTokenHash: tokHash,
      }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: db }
  );

  assert.equal(res.status, 201);
  const body = await res.json();
  assert.equal(body.code, "REGISTERED");
  assert.equal(body.existing, false);
  assert.equal(body.website.normalizedDomain, "example.org");
  assert.equal(body.website.verificationMethod, "DNS_TXT");
  assert.equal(body.website.ownerUid, undefined); // Never trust or echo internal ownerUid

  const stored = [...db.store.websites.values()][0];
  assert.equal(stored.ownerUid, "alice_1"); // Always uses verified Firebase UID
  assert.equal(stored.verificationTokenHash, tokHash);
});

test("registerWebsite: same user registering domain twice or continuing pending with www/non-www preserves & rotates safely", async () => {
  const db = createMemoryFirestore();
  const tokHash1 = await sha256Hex("veyra-verify-first-token-123456");
  const tokHash2 = await sha256Hex("veyra-verify-second-token-789012");

  // 1. Initial registration
  const first = await handleRegisterWebsite(
    new Request("https://worker.test/v1/webmaster/register", {
      method: "POST",
      headers: { Authorization: "Bearer alice-token", "Content-Type": "application/json" },
      body: JSON.stringify({
        domain: "example.org",
        verificationMethod: "HTML_META_TAG",
        verificationTokenHash: tokHash1,
      }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: db }
  );
  assert.equal(first.status, 201);

  // 2. Registering same domain via www.example.org with matching existingTokenHash continues without rotation
  const second = await handleRegisterWebsite(
    new Request("https://worker.test/v1/webmaster/register", {
      method: "POST",
      headers: { Authorization: "Bearer alice-token", "Content-Type": "application/json" },
      body: JSON.stringify({
        domain: "www.example.org",
        verificationMethod: "HTML_META_TAG",
        existingTokenHash: tokHash1,
        verificationTokenHash: tokHash2,
      }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: db }
  );
  assert.equal(second.status, 200);
  const secondJson = await second.json();
  assert.equal(secondJson.code, "PENDING_VERIFICATION_EXISTS");
  assert.equal(secondJson.existing, true);
  assert.equal(secondJson.tokenRotated, false);
  const storedAfterSecond = [...db.store.websites.values()][0];
  assert.equal(storedAfterSecond.verificationTokenHash, tokHash1);

  // 3. Continuing pending on a new device without local token (no existingTokenHash) safely rotates hash
  const third = await handleRegisterWebsite(
    new Request("https://worker.test/v1/webmaster/register", {
      method: "POST",
      headers: { Authorization: "Bearer alice-token", "Content-Type": "application/json" },
      body: JSON.stringify({
        domain: "https://example.org/",
        verificationMethod: "HTML_FILE",
        verificationTokenHash: tokHash2,
      }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: db }
  );
  assert.equal(third.status, 200);
  const thirdJson = await third.json();
  assert.equal(thirdJson.code, "PENDING_VERIFICATION_EXISTS");
  assert.equal(thirdJson.tokenRotated, true);
  assert.equal(thirdJson.website.verificationMethod, "HTML_FILE");
  const storedAfterThird = [...db.store.websites.values()][0];
  assert.equal(storedAfterThird.verificationTokenHash, tokHash2);
});

test("registerWebsite: same user registering an already verified domain returns DOMAIN_ALREADY_VERIFIED_BY_YOU without modification", async () => {
  const siteId = `site_${(await sha256Hex("veyra-site:verified.org")).slice(0, 32)}`;
  const existingHash = await sha256Hex("veyra-verify-existing-verified");
  const db = createMemoryFirestore({
    websites: {
      [siteId]: {
        websiteId: siteId,
        ownerUid: "alice_1",
        domain: "verified.org",
        normalizedDomain: "verified.org",
        verificationStatus: "VERIFIED",
        verificationMethod: "DNS_TXT",
        verificationTokenHash: existingHash,
        robotsUrl: "https://verified.org/robots.txt",
        verifiedAt: "2026-12-10T00:00:00.000Z",
      },
    },
  });

  const res = await handleRegisterWebsite(
    new Request("https://worker.test/v1/webmaster/register", {
      method: "POST",
      headers: { Authorization: "Bearer alice-token", "Content-Type": "application/json" },
      body: JSON.stringify({
        domain: "www.verified.org",
        verificationMethod: "HTML_META_TAG",
        verificationTokenHash: await sha256Hex("should-not-overwrite"),
      }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: db }
  );

  assert.equal(res.status, 200);
  const json = await res.json();
  assert.equal(json.code, "DOMAIN_ALREADY_VERIFIED_BY_YOU");
  assert.equal(json.existing, true);
  assert.equal(json.tokenRotated, false);
  assert.equal(json.website.verificationStatus, "VERIFIED");
  assert.equal(db.store.websites.get(siteId).verificationTokenHash, existingHash);
});

test("registerWebsite: another user registering a claimed domain returns 409 DOMAIN_ALREADY_CLAIMED without leaking ownerUid or tokenHash", async () => {
  const siteId = `site_${(await sha256Hex("veyra-site:claimed.org")).slice(0, 32)}`;
  const db = createMemoryFirestore({
    websites: {
      [siteId]: {
        websiteId: siteId,
        ownerUid: "alice_secret_uid_999",
        domain: "claimed.org",
        normalizedDomain: "claimed.org",
        verificationStatus: "VERIFIED",
        verificationMethod: "HTML_FILE",
        verificationTokenHash: await sha256Hex("alice-secret-token"),
        robotsUrl: "https://claimed.org/robots.txt",
      },
    },
  });

  const res = await handleRegisterWebsite(
    new Request("https://worker.test/v1/webmaster/register", {
      method: "POST",
      headers: { Authorization: "Bearer bob-token", "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "https://www.claimed.org/" }),
    }),
    {},
    { authVerifier: bobAuth, firestore: db }
  );

  assert.equal(res.status, 409);
  const rawText = await res.text();
  assert.equal(rawText.includes("alice_secret_uid_999"), false);
  assert.equal(rawText.includes("verificationTokenHash"), false);
  const json = JSON.parse(rawText);
  assert.equal(json.code, "DOMAIN_ALREADY_CLAIMED");
  assert.equal(json.website, undefined);
  // Original owner record remains untouched
  assert.equal(db.store.websites.get(siteId).ownerUid, "alice_secret_uid_999");
});

test("registerWebsite: missing or invalid Firebase auth returns 401 AUTH_REQUIRED and invalid domain returns 400 INVALID_DOMAIN", async () => {
  const db = createMemoryFirestore();

  // Missing Authorization header
  const missingAuthRes = await handleRegisterWebsite(
    new Request("https://worker.test/v1/webmaster/register", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "example.org" }),
    }),
    {},
    { firestore: db }
  );
  assert.equal(missingAuthRes.status, 401);
  assert.equal((await missingAuthRes.json()).code, "AUTH_REQUIRED");

  // Invalid/rejected token
  const invalidAuthRes = await handleRegisterWebsite(
    new Request("https://worker.test/v1/webmaster/register", {
      method: "POST",
      headers: { Authorization: "Bearer bad.jwt.token", "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "example.org" }),
    }),
    {},
    { authVerifier: async () => null, firestore: db }
  );
  assert.equal(invalidAuthRes.status, 401);
  assert.equal((await invalidAuthRes.json()).code, "AUTH_REQUIRED");

  // Invalid domain
  const invalidDomainRes = await handleRegisterWebsite(
    new Request("https://worker.test/v1/webmaster/register", {
      method: "POST",
      headers: { Authorization: "Bearer alice-token", "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "127.0.0.1" }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: db }
  );
  assert.equal(invalidDomainRes.status, 400);
  assert.equal((await invalidDomainRes.json()).code, "INVALID_DOMAIN");
});

test("registerWebsite: concurrent duplicate registration attempts safely resolve same-owner continuation and cross-owner claim", async () => {
  const db = createMemoryFirestore();
  // Simulate race where getDoc initially returns null for both callers before createDocIfAbsent runs
  let gateResolve;
  const raceGate = new Promise((r) => { gateResolve = r; });
  let getCalls = 0;
  const racingDb = {
    async getDoc(col, id) {
      getCalls++;
      if (getCalls <= 2) {
        if (getCalls === 2) gateResolve();
        await raceGate;
        return null;
      }
      return db.getDoc(col, id);
    },
    createDocIfAbsent: (...args) => db.createDocIfAbsent(...args),
    patchDoc: (...args) => db.patchDoc(...args),
  };

  // Same user submits twice concurrently
  const tokHash = await sha256Hex("veyra-verify-race-token-123456");
  const [r1, r2] = await Promise.all([
    handleRegisterWebsite(
      new Request("https://worker.test/v1/webmaster/register", {
        method: "POST",
        headers: { Authorization: "Bearer alice-token", "Content-Type": "application/json" },
        body: JSON.stringify({ domain: "race-same.org", verificationTokenHash: tokHash }),
      }),
      {},
      { authVerifier: aliceAuth, firestore: racingDb }
    ),
    handleRegisterWebsite(
      new Request("https://worker.test/v1/webmaster/register", {
        method: "POST",
        headers: { Authorization: "Bearer alice-token", "Content-Type": "application/json" },
        body: JSON.stringify({ domain: "www.race-same.org", existingTokenHash: tokHash, verificationTokenHash: tokHash }),
      }),
      {},
      { authVerifier: aliceAuth, firestore: racingDb }
    ),
  ]);
  const j1 = await r1.json();
  const j2 = await r2.json();
  assert.deepEqual([j1.code, j2.code].sort(), ["PENDING_VERIFICATION_EXISTS", "REGISTERED"]);
  assert.equal(db.store.websites.size, 1);

  // Two different users race on an unclaimed domain: only one wins, the other gets DOMAIN_ALREADY_CLAIMED
  const crossDb = createMemoryFirestore();
  let crossGateResolve;
  const crossGate = new Promise((r) => { crossGateResolve = r; });
  let crossGetCalls = 0;
  const crossRacingDb = {
    async getDoc(col, id) {
      crossGetCalls++;
      if (crossGetCalls <= 2) {
        if (crossGetCalls === 2) crossGateResolve();
        await crossGate;
        return null;
      }
      return crossDb.getDoc(col, id);
    },
    createDocIfAbsent: (...args) => crossDb.createDocIfAbsent(...args),
    patchDoc: (...args) => crossDb.patchDoc(...args),
  };

  const [aRes, bRes] = await Promise.all([
    handleRegisterWebsite(
      new Request("https://worker.test/v1/webmaster/register", {
        method: "POST",
        headers: { Authorization: "Bearer alice-token", "Content-Type": "application/json" },
        body: JSON.stringify({ domain: "race-cross.org" }),
      }),
      {},
      { authVerifier: aliceAuth, firestore: crossRacingDb }
    ),
    handleRegisterWebsite(
      new Request("https://worker.test/v1/webmaster/register", {
        method: "POST",
        headers: { Authorization: "Bearer bob-token", "Content-Type": "application/json" },
        body: JSON.stringify({ domain: "race-cross.org" }),
      }),
      {},
      { authVerifier: bobAuth, firestore: crossRacingDb }
    ),
  ]);
  const [aJson, bJson] = await Promise.all([aRes.json(), bRes.json()]);
  assert.deepEqual([aJson.code, bJson.code].sort(), ["DOMAIN_ALREADY_CLAIMED", "REGISTERED"]);
});

test("registerWebsite: upstream Firestore 403 and 500 map to PERMISSION_DENIED and REGISTRATION_FAILED", async () => {
  const forbiddenDb = {
    async getDoc() {
      const err = new Error("Forbidden");
      err.httpStatus = 403;
      throw err;
    },
  };
  const r403 = await handleRegisterWebsite(
    new Request("https://worker.test/v1/webmaster/register", {
      method: "POST",
      headers: { Authorization: "Bearer alice-token", "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "example.org" }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: forbiddenDb }
  );
  assert.equal(r403.status, 403);
  assert.equal((await r403.json()).code, "PERMISSION_DENIED");

  const brokenDb = {
    async getDoc() {
      throw new Error("Connection reset");
    },
  };
  const r500 = await handleRegisterWebsite(
    new Request("https://worker.test/v1/webmaster/register", {
      method: "POST",
      headers: { Authorization: "Bearer alice-token", "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "example.org" }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: brokenDb }
  );
  assert.equal(r500.status, 500);
  assert.equal((await r500.json()).code, "REGISTRATION_FAILED");
});

test("createFirestoreRestClient.listCollection uses named database, paginates nextPageToken, handles 404, and propagates httpStatus", async () => {
  const keyPair = await crypto.subtle.generateKey(
    {
      name: "RSASSA-PKCS1-v1_5",
      modulusLength: 2048,
      publicExponent: new Uint8Array([1, 0, 1]),
      hash: "SHA-256",
    },
    true,
    ["sign", "verify"]
  );
  const pkcs8 = new Uint8Array(await crypto.subtle.exportKey("pkcs8", keyPair.privateKey));
  const pemBody = btoa(String.fromCharCode(...pkcs8)).match(/.{1,64}/g).join("\n");
  const ephemeralPem = `-----BEGIN PRIVATE KEY-----\n${pemBody}\n-----END PRIVATE KEY-----`;
  const env = {
    FIREBASE_PROJECT_ID: "gen-lang-client-0843144820",
    FIRESTORE_DATABASE_ID: "ai-studio-android-aurabrow-b7d83bda-7e73-4aac-9987-647730580bf6",
    FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify({
      client_email: "test-list-collection@gen-lang-client-0843144820.iam.gserviceaccount.com",
      private_key: ephemeralPem,
    }),
  };

  const requestedUrls = [];
  const mockFetch = async (url) => {
    const u = String(url);
    requestedUrls.push(u);
    if (u === "https://oauth2.googleapis.com/token") {
      return new Response(JSON.stringify({ access_token: "mock-oauth-token", expires_in: 3600 }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    }
    if (u.includes("/documents/indexed_pages?")) {
      if (u.includes("pageToken=tok_page_2")) {
        return new Response(
          JSON.stringify({
            documents: [
              { name: "projects/p/databases/d/documents/indexed_pages/pg_2", fields: { status: { stringValue: "INDEXED" } } },
            ],
          }),
          { status: 200 }
        );
      }
      return new Response(
        JSON.stringify({
          documents: [
            { name: "projects/p/databases/d/documents/indexed_pages/pg_1", fields: { status: { stringValue: "INDEXED" } } },
          ],
          nextPageToken: "tok_page_2",
        }),
        { status: 200 }
      );
    }
    if (u.includes("/documents/empty_col?")) {
      return new Response("Not Found", { status: 404 });
    }
    if (u.includes("/documents/forbidden_col?")) {
      return new Response("Permission denied", { status: 403 });
    }
    if (u.includes("/documents/websites/site_forbidden")) {
      return new Response("Permission denied", { status: 403 });
    }
    return new Response("Unexpected URL", { status: 500 });
  };

  const client = createFirestoreRestClient(env, mockFetch);
  const res = await client.listCollection("indexed_pages");
  assert.equal(res.documents.length, 2);
  assert.equal(
    requestedUrls.some((u) =>
      u.startsWith(
        "https://firestore.googleapis.com/v1/projects/gen-lang-client-0843144820/databases/ai-studio-android-aurabrow-b7d83bda-7e73-4aac-9987-647730580bf6/documents/indexed_pages?pageSize=300"
      )
    ),
    true
  );

  const emptyRes = await client.listCollection("empty_col");
  assert.deepEqual(emptyRes, { documents: [] });

  await assert.rejects(
    () => client.listCollection("forbidden_col"),
    (err) => err.httpStatus === 403
  );

  await assert.rejects(
    () => client.getDoc("websites", "site_forbidden"),
    (err) => err.httpStatus === 403
  );

  await assert.rejects(
    () => client.listCollection("../bad"),
    /Invalid Firestore collection name/
  );
});

test("handlePublicSearch, handleSearchSuggest, and handleIndexStats work against raw Firestore listCollection documents", async () => {
  const rawCollections = {
    indexed_pages: {
      documents: [
        {
          name: "projects/gen-lang-client-0843144820/databases/db/documents/indexed_pages/pg_1",
          fields: {
            pageId: { stringValue: "pg_1" },
            status: { stringValue: "INDEXED" },
            title: { stringValue: "VEYRA Independent Search" },
            url: { stringValue: "https://www.veyra.example/about" },
            snippet: { stringValue: "Privacy-first independent search engine." },
            bodyText: { stringValue: "VEYRA crawls and indexes the open web." },
          },
        },
        {
          name: "projects/gen-lang-client-0843144820/databases/db/documents/indexed_pages/pg_2",
          fields: {
            pageId: { stringValue: "pg_2" },
            status: { stringValue: "NOT_INDEXED" },
            title: { stringValue: "VEYRA Draft Unindexed" },
            url: { stringValue: "https://www.veyra.example/draft" },
          },
        },
        {
          name: "projects/gen-lang-client-0843144820/databases/db/documents/indexed_pages/pg_3",
          fields: {
            pageId: { stringValue: "pg_3" },
            status: { stringValue: "INDEXED" },
            title: { stringValue: "Aura Community Docs" },
            url: { stringValue: "https://docs.auracommunity.org/start" },
            description: { stringValue: "Documentation for VEYRA developers." },
          },
        },
      ],
    },
    crawl_jobs: {
      documents: [
        { fields: { status: { stringValue: "CRAWL_PENDING" } } },
        { fields: { status: { stringValue: "CRAWL_PENDING" } } },
        { fields: { status: { stringValue: "COMPLETED" } } },
      ],
    },
    sitemaps: {
      documents: [{ fields: { sitemapId: { stringValue: "sm_1" } } }],
    },
  };
  const fakeDb = {
    async listCollection(col) {
      return rawCollections[col] || { documents: [] };
    },
  };

  // Search with multi-word query and invalid page param falls back to page 1
  const searchRes = await handlePublicSearch(
    new Request("https://veyra-webmaster-api.auralearning.workers.dev/v1/search?q=veyra+open&page=abc"),
    {},
    { firestore: fakeDb }
  );
  assert.equal(searchRes.status, 200);
  const searchJson = await searchRes.json();
  assert.equal(searchJson.totalResults, 1);
  assert.equal(searchJson.page, 1);
  assert.equal(searchJson.results[0].id, "pg_1");
  assert.equal(searchJson.results[0].domain, "veyra.example");

  // Suggest only returns INDEXED matches
  const suggestRes = await handleSearchSuggest(
    new Request("https://veyra-webmaster-api.auralearning.workers.dev/v1/search/suggest?q=veyra"),
    {},
    { firestore: fakeDb }
  );
  assert.equal(suggestRes.status, 200);
  const suggestJson = await suggestRes.json();
  assert.deepEqual(suggestJson.suggestions, ["VEYRA Independent Search"]);

  // Stats aggregates INDEXED, CRAWL_PENDING, and sitemaps
  const statsRes = await handleIndexStats(
    new Request("https://veyra-webmaster-api.auralearning.workers.dev/v1/index/stats"),
    {},
    { firestore: fakeDb }
  );
  assert.equal(statsRes.status, 200);
  const statsJson = await statsRes.json();
  assert.equal(statsJson.indexedPagesCount, 2);
  assert.equal(statsJson.queuedCrawlJobs, 2);
  assert.equal(statsJson.sitemapsCount, 1);
  assert.equal(statsJson.status, "operational");
});

test("Worker router /health returns ok JSON and unknown routes return 404 JSON", async () => {
  const healthRes = await worker.fetch(
    new Request("https://veyra-webmaster-api.auralearning.workers.dev/health"),
    {}
  );
  assert.equal(healthRes.status, 200);
  const healthJson = await healthRes.json();
  assert.equal(healthJson.ok, true);
  assert.equal(healthJson.service, "veyra-webmaster-api");

  const notFoundRes = await worker.fetch(
    new Request("https://veyra-webmaster-api.auralearning.workers.dev/does-not-exist"),
    {}
  );
  assert.equal(notFoundRes.status, 404);
  assert.equal((await notFoundRes.json()).error, "Not found");
});

test("Full indexing pipeline: sitemap -> crawl_jobs -> VEYRABot crawler -> indexed_pages -> stats -> ranked search & suggest", async () => {
  const token = "veyra-verify-pipeline-token-001";
  const db = createMemoryFirestore({
    websites: {
      site_pipe: {
        websiteId: "site_pipe",
        ownerUid: "alice_1",
        domain: "veyratest.org",
        normalizedDomain: "veyratest.org",
        verificationStatus: "VERIFIED",
        verificationMethod: "HTML_META_TAG",
        verificationTokenHash: await sha256Hex(token),
        robotsUrl: "https://veyratest.org/robots.txt",
      },
    },
  });

  const fetchMock = async (url) => {
    const u = String(url);
    if (u.startsWith("https://cloudflare-dns.com/dns-query")) {
      if (u.includes("type=A")) {
        return new Response(JSON.stringify({ Answer: [{ type: 1, data: "93.184.216.34" }] }), { status: 200 });
      }
      return new Response(JSON.stringify({ Answer: [] }), { status: 200 });
    }
    if (u === "https://veyratest.org/robots.txt") {
      return new Response(
        "User-agent: VEYRABot\nDisallow: /secret/\nSitemap: https://veyratest.org/sitemap.xml\n",
        { status: 200, headers: { "Content-Type": "text/plain" } }
      );
    }
    if (u === "https://veyratest.org/sitemap.xml") {
      return new Response(
        `<urlset>
          <url><loc>https://veyratest.org/quantum-guide</loc></url>
          <url><loc>https://veyratest.org/overview</loc></url>
          <url><loc>https://veyratest.org/private-noindex</loc></url>
          <url><loc>https://veyratest.org/header-noindex</loc></url>
          <url><loc>https://veyratest.org/brochure.pdf</loc></url>
          <url><loc>https://veyratest.org/missing-page</loc></url>
          <url><loc>https://veyratest.org/secret/blocked</loc></url>
        </urlset>`,
        { status: 200, headers: { "Content-Type": "application/xml" } }
      );
    }
    if (u === "https://veyratest.org/quantum-guide") {
      return new Response(
        `<html><head>
          <title>Quantum Computing Guide</title>
          <meta name="description" content="Complete primer on qubits and quantum gates." />
          <link rel="canonical" href="https://veyratest.org/quantum-guide" />
        </head><body><h1>Quantum Computing Guide</h1><p>Independent quantum computing guide for researchers.</p></body></html>`,
        { status: 200, headers: { "Content-Type": "text/html; charset=utf-8" } }
      );
    }
    if (u === "https://veyratest.org/overview") {
      return new Response(
        `<html><head>
          <title>VEYRA Research Notes</title>
          <meta name="description" content="General science articles." />
        </head><body><h1>Research Archive</h1><p>Mentions quantum briefly once in the body text.</p></body></html>`,
        { status: 200, headers: { "Content-Type": "text/html" } }
      );
    }
    if (u === "https://veyratest.org/private-noindex") {
      return new Response(
        `<html><head><title>Quantum Private Draft</title><meta name="robots" content="noindex, nofollow" /></head><body><p>Should not be indexed.</p></body></html>`,
        { status: 200, headers: { "Content-Type": "text/html" } }
      );
    }
    if (u === "https://veyratest.org/header-noindex") {
      return new Response(
        `<html><head><title>Quantum Header Noindex</title></head><body><p>Blocked by X-Robots-Tag.</p></body></html>`,
        { status: 200, headers: { "Content-Type": "text/html", "X-Robots-Tag": "noindex" } }
      );
    }
    if (u === "https://veyratest.org/brochure.pdf") {
      return new Response("%PDF-1.4 fake", { status: 200, headers: { "Content-Type": "application/pdf" } });
    }
    if (u === "https://veyratest.org/missing-page") {
      return new Response("Not Found", { status: 404, headers: { "Content-Type": "text/html" } });
    }
    return new Response("Not Found", { status: 404 });
  };

  // 1. Discover sitemap -> queues 6 eligible URLs (1 blocked by robots), 0 indexed yet
  const smRes = await handleDiscoverSitemaps(
    new Request("https://worker.test/v1/webmaster/discover-sitemaps", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ websiteId: "site_pipe" }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: db, fetchImpl: fetchMock }
  );
  assert.equal(smRes.status, 200);
  const smJson = await smRes.json();
  assert.equal(smJson.queuedCrawlJobs, 6);
  assert.equal(smJson.blockedByRobotsCount, 1);
  assert.equal(db.store.indexed_pages.size, 0);

  // 2. Rediscovering same sitemap skips pending duplicate jobs
  const smRes2 = await handleDiscoverSitemaps(
    new Request("https://worker.test/v1/webmaster/discover-sitemaps", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ websiteId: "site_pipe" }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: db, fetchImpl: fetchMock }
  );
  const smJson2 = await smRes2.json();
  assert.equal(smJson2.queuedCrawlJobs, 0);
  assert.equal(smJson2.skippedDuplicatesCount, 6);

  // 3. Process crawl queue in batch
  const runSummary = await processCrawlQueue(
    {},
    { websiteId: "site_pipe", maxJobs: 10, firestore: db, fetchImpl: fetchMock }
  );
  assert.equal(runSummary.processed, 6);
  assert.equal(runSummary.indexed, 2);
  assert.equal(runSummary.noindex, 2);
  assert.equal(runSummary.failed, 2); // PDF + 404

  // 4. Global & per-website stats agree
  const globalStats = await (await handleIndexStats(new Request("https://worker.test/v1/index/stats"), {}, { firestore: db })).json();
  const siteStats = await (await handleWebsiteStats(
    new Request("https://worker.test/v1/webmaster/stats?websiteId=site_pipe"),
    {},
    { authVerifier: aliceAuth, firestore: db }
  )).json();
  assert.equal(globalStats.indexedPagesCount, 2);
  assert.equal(siteStats.indexedPagesCount, 2);
  assert.equal(globalStats.queuedCrawlJobs, 0);
  assert.equal(siteStats.pendingJobsCount, 0);
  assert.equal(globalStats.failedJobsCount, 2);
  assert.equal(siteStats.failedJobsCount, 2);
  assert.equal(globalStats.noindexJobsCount, 2);
  assert.equal(siteStats.noindexJobsCount, 2);

  // 5. Search ranks exact/title match above body-only match and excludes noindex pages
  const searchJson = await (await handlePublicSearch(
    new Request("https://worker.test/v1/search?q=quantum"),
    {},
    { firestore: db }
  )).json();
  assert.equal(searchJson.totalResults, 2);
  assert.equal(searchJson.results[0].title, "Quantum Computing Guide");
  assert.equal(searchJson.results[1].title, "VEYRA Research Notes");

  // 6. Search suggest returns indexed title prefix match only (never noindex titles)
  const suggestJson = await (await handleSearchSuggest(
    new Request("https://worker.test/v1/search/suggest?q=quantum"),
    {},
    { firestore: db }
  )).json();
  assert.deepEqual(suggestJson.suggestions, ["Quantum Computing Guide"]);

  // 7. Retry failed requeues the 2 failed jobs back to CRAWL_PENDING
  const retryJson = await (await handleRetryFailedJobs(
    new Request("https://worker.test/v1/webmaster/retry-failed", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ websiteId: "site_pipe" }),
    }),
    {},
    { authVerifier: aliceAuth, firestore: db }
  )).json();
  assert.equal(retryJson.requeuedCount, 2);
});

test("Crawler handles 500/429 bounded retries, robots blocking, canonical dedupe, and preserves valid INDEXED pages", async () => {
  const existingUrl = "https://retry.org/stable";
  const existingPageId = await deterministicPageId("site_retry", existingUrl);
  const db = createMemoryFirestore({
    websites: {
      site_retry: {
        websiteId: "site_retry",
        ownerUid: "alice_1",
        domain: "retry.org",
        normalizedDomain: "retry.org",
        verificationStatus: "VERIFIED",
        verificationMethod: "DNS_TXT",
        verificationTokenHash: await sha256Hex("tok-123"),
        robotsUrl: "https://retry.org/robots.txt",
      },
    },
    indexed_pages: {
      [existingPageId]: {
        pageId: existingPageId,
        websiteId: "site_retry",
        ownerUid: "alice_1",
        domain: "retry.org",
        url: existingUrl,
        canonicalUrl: existingUrl,
        title: "Stable Indexed Page",
        snippet: "Original valid content.",
        bodyText: "Original valid content preserved.",
        status: "INDEXED",
        robotsAllowed: true,
        noindex: false,
      },
    },
    crawl_jobs: {
      job_500: {
        jobId: "job_500",
        websiteId: "site_retry",
        ownerUid: "alice_1",
        normalizedDomain: "retry.org",
        targetUrl: existingUrl,
        status: "CRAWL_PENDING",
        attempts: 0,
        maxAttempts: 2,
      },
      job_robots: {
        jobId: "job_robots",
        websiteId: "site_retry",
        ownerUid: "alice_1",
        normalizedDomain: "retry.org",
        targetUrl: "https://retry.org/blocked/item",
        status: "CRAWL_PENDING",
        attempts: 0,
        maxAttempts: 3,
      },
    },
  });

  const fetchMock = async (url) => {
    const u = String(url);
    if (u.startsWith("https://cloudflare-dns.com/dns-query")) {
      return new Response(
        JSON.stringify({ Answer: u.includes("type=A") ? [{ type: 1, data: "93.184.216.34" }] : [] }),
        { status: 200 }
      );
    }
    if (u === "https://retry.org/robots.txt") {
      return new Response("User-agent: *\nDisallow: /blocked/\n", { status: 200 });
    }
    if (u === existingUrl) {
      return new Response("Server Error", { status: 503, headers: { "Retry-After": "120" } });
    }
    return new Response("Not Found", { status: 404 });
  };

  // First attempt: 503 schedules retry (CRAWL_PENDING), robots blocks /blocked/item, valid INDEXED page preserved
  const s1 = await processCrawlQueue({}, { websiteId: "site_retry", firestore: db, fetchImpl: fetchMock });
  assert.equal(s1.retrying, 1);
  assert.equal(s1.blockedRobots, 1);
  assert.equal(db.store.crawl_jobs.get("job_500").status, "CRAWL_PENDING");
  assert.equal(db.store.crawl_jobs.get("job_500").attempts, 1);
  assert.equal(db.store.crawl_jobs.get("job_robots").status, "BLOCKED_ROBOTS");
  assert.equal(db.store.indexed_pages.get(existingPageId).title, "Stable Indexed Page");

  // Second attempt after retry window: maxAttempts reached -> terminal FAILED, valid INDEXED page STILL preserved
  const future = new Date(Date.now() + 300_000);
  const s2 = await processCrawlQueue({}, { websiteId: "site_retry", firestore: db, fetchImpl: fetchMock, now: future });
  assert.equal(s2.failed, 1);
  assert.equal(db.store.crawl_jobs.get("job_500").status, "FAILED");
  assert.equal(db.store.indexed_pages.get(existingPageId).status, "INDEXED");
  assert.equal(db.store.indexed_pages.get(existingPageId).title, "Stable Indexed Page");

  // Canonical URL normalization sanity
  assert.equal(normalizeCrawlUrl("HTTPS://Example.ORG:443/Docs/#section"), "https://example.org/Docs");
});

test("New authenticated endpoints reject unauthorized callers with 401/403", async () => {
  const db = createMemoryFirestore({
    websites: {
      site_owned: {
        websiteId: "site_owned",
        ownerUid: "alice_1",
        domain: "owned.org",
        normalizedDomain: "owned.org",
        verificationStatus: "VERIFIED",
      },
    },
  });

  assert.equal(
    (await handleRunCrawl(new Request("https://w/v1/webmaster/run-crawl", { method: "POST", body: JSON.stringify({ websiteId: "site_owned" }) }), {}, { authVerifier: async () => null, firestore: db })).status,
    401
  );
  assert.equal(
    (await handleRunCrawl(new Request("https://w/v1/webmaster/run-crawl", { method: "POST", body: JSON.stringify({ websiteId: "site_owned" }) }), {}, { authVerifier: bobAuth, firestore: db })).status,
    403
  );
  assert.equal(
    (await handleRetryFailedJobs(new Request("https://w/v1/webmaster/retry-failed", { method: "POST", body: JSON.stringify({ websiteId: "site_owned" }) }), {}, { authVerifier: bobAuth, firestore: db })).status,
    403
  );
  assert.equal(
    (await handleWebsiteStats(new Request("https://w/v1/webmaster/stats?websiteId=site_owned"), {}, { authVerifier: bobAuth, firestore: db })).status,
    403
  );
});

test("handlePublicSearch extracts relevant body snippet, excludes deleted/removed docs, and honors sort/time/category", async () => {
  const now = Date.now();
  const olderIso = new Date(now - 14 * 24 * 60 * 60 * 1000).toISOString();
  const recentIso = new Date(now - 60 * 60 * 1000).toISOString();
  const db = createMemoryFirestore({
    indexed_pages: {
      pg_old: {
        pageId: "pg_old",
        title: "Privacy Architecture Guide",
        url: "https://veyra.example/privacy/",
        canonicalUrl: "https://veyra.example/privacy",
        domain: "veyra.example",
        description: "Overview of user-controlled permissions and safe browsing.",
        snippet: "Overview of user-controlled permissions and safe browsing.",
        bodyText: "VEYRA Browser enforces strict privacy defaults. Built-in GeckoView isolation and passkey encryption keep sessions protected across devices.",
        status: "INDEXED",
        robotsAllowed: true,
        noindex: false,
        lastCrawledAt: olderIso,
      },
      pg_new: {
        pageId: "pg_new",
        title: "Release Notes",
        url: "https://veyra.example/releases/",
        canonicalUrl: "https://veyra.example/releases",
        domain: "veyra.example",
        description: "Latest updates for Android users.",
        snippet: "Latest updates for Android users.",
        bodyText: "Updated privacy diagnostics and faster GeckoView rendering.",
        status: "INDEXED",
        robotsAllowed: true,
        noindex: false,
        lastCrawledAt: recentIso,
      },
      pg_deleted: {
        pageId: "pg_deleted",
        title: "Deleted Privacy Page",
        url: "https://veyra.example/old-privacy/",
        domain: "veyra.example",
        description: "Should never appear.",
        bodyText: "privacy geckoview",
        status: "INDEXED",
        deleted: true,
        robotsAllowed: true,
        noindex: false,
        lastCrawledAt: recentIso,
      },
      pg_removed: {
        pageId: "pg_removed",
        title: "Removed Privacy Page",
        url: "https://veyra.example/removed-privacy/",
        domain: "veyra.example",
        description: "Should never appear.",
        bodyText: "privacy geckoview",
        status: "REMOVED",
        robotsAllowed: true,
        noindex: false,
        lastCrawledAt: recentIso,
      },
      pg_bad_scheme: {
        pageId: "pg_bad_scheme",
        title: "Invalid Scheme",
        url: "javascript:alert(1)",
        domain: "veyra.example",
        description: "privacy",
        bodyText: "privacy",
        status: "INDEXED",
        robotsAllowed: true,
        noindex: false,
        lastCrawledAt: recentIso,
      },
    },
  });

  // Body-only keyword ("geckoview") pulls matching excerpt into snippet while preserving meta description
  const kwJson = await (await handlePublicSearch(
    new Request("https://w/v1/search?q=geckoview&category=web&limit=10"),
    {},
    { firestore: db }
  )).json();
  assert.equal(kwJson.totalResults, 2);
  assert.ok(kwJson.results.every((r) => r.id !== "pg_deleted" && r.id !== "pg_removed" && r.id !== "pg_bad_scheme"));
  const privDoc = kwJson.results.find((r) => r.id === "pg_old");
  assert.equal(privDoc.description, "Overview of user-controlled permissions and safe browsing.");
  assert.ok(privDoc.snippet.toLowerCase().includes("geckoview"));

  // sort=newest puts pg_new ahead of pg_old even if pg_old has a higher relevance score
  const newestJson = await (await handlePublicSearch(
    new Request("https://w/v1/search?q=privacy&sort=newest"),
    {},
    { firestore: db }
  )).json();
  assert.equal(newestJson.totalResults, 2);
  assert.equal(newestJson.results[0].id, "pg_new");

  // time=past_24_hours filters out the 14-day-old document
  const timeJson = await (await handlePublicSearch(
    new Request("https://w/v1/search?q=privacy&time=past_24_hours"),
    {},
    { firestore: db }
  )).json();
  assert.equal(timeJson.totalResults, 1);
  assert.equal(timeJson.results[0].id, "pg_new");

  // category=images returns empty honestly instead of leaking web documents
  const imgJson = await (await handlePublicSearch(
    new Request("https://w/v1/search?q=privacy&category=images"),
    {},
    { firestore: db }
  )).json();
  assert.equal(imgJson.totalResults, 0);
  assert.equal(imgJson.results.length, 0);
});



