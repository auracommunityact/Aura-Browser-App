import test from "node:test";
import assert from "node:assert/strict";
import {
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
  handleVerifyWebsite,
  handleDiscoverSitemaps,
  handleRequestCrawlOrInspect,
  extractHtmlContent,
  handleIndexStats,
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
  };
}

const aliceAuth = async () => ({ uid: "alice_1", email: "alice@example.org", emailVerified: true });

test("domain normalization rejects localhost, IP literals, schemes with spaces, and strips www", () => {
  assert.equal(normalizeDomain("https://www.Docs.Example.ORG/path?a=1"), "docs.example.org");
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
