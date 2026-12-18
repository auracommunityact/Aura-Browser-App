const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const crypto = require("node:crypto");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_101";
const BOB_UID = "bob_uid_202";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function sha256Hex(value) {
  return crypto.createHash("sha256").update(value).digest("hex");
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write bookmarks, history, or preferences", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("bookmarks").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("history").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("preferences")
      .doc("browser")
      .get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("bm_1")
      .set({
        userId: ALICE_UID,
        title: "Google",
        url: "https://www.google.com",
        folder: "General",
        createdAt: now,
        updatedAt: now,
      })
  );
});

test("Authenticated owner: valid bookmark create, list, partial update, delete, and negative bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("bookmarks").get()
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("bm_google")
      .set({
        userId: ALICE_UID,
        title: "Google Search",
        url: "https://www.google.com",
        folder: "General",
        faviconUrl: "https://www.google.com/favicon.ico",
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("bm_google")
      .update({
        title: "Google Home",
        folder: "Favorites",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("bm_bad")
      .set({
        id: "bm_bad",
        userId: ALICE_UID,
        title: "Bad",
        url: "https://example.com",
        folder: "General",
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("bm_google")
      .update({
        createdAt: new Date(Date.now() - 500),
        updatedAt: new Date(Date.now() - 500),
      })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("bm_future")
      .set({
        userId: ALICE_UID,
        title: "Future",
        url: "https://example.com",
        folder: "General",
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("bm_google")
      .delete()
  );
});

test("Authenticated owner: valid history create, list, update, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("hist_1")
      .set({
        userId: ALICE_UID,
        title: "Android Developers",
        url: "https://developer.android.com",
        visitCount: 1,
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("hist_1")
      .update({
        visitCount: 2,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("hist_1")
      .get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("history").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("hist_1")
      .delete()
  );
});

test("Authenticated owner: valid preferences doc and enum enforcement", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("preferences")
      .doc("browser")
      .set({
        userId: ALICE_UID,
        searchEngine: "GOOGLE",
        themeMode: "DARK",
        homeBackground: "AURORA_MESH",
        httpsOnly: true,
        blockThirdPartyCookies: true,
        desktopModeDefault: false,
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("preferences")
      .doc("browser")
      .update({
        searchEngine: "DUCKDUCKGO",
        themeMode: "LIGHT",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("preferences")
      .doc("browser")
      .update({
        searchEngine: "INVALID_ENGINE",
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

// ==================== VEYRA WEBMASTER PHASE 2 SECURITY TESTS ====================

test("Webmaster: unauthenticated users cannot read or write any webmaster collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  const siteId = `site_${sha256Hex("example.org").slice(0, 32)}`;

  await assertFails(unauthDb.collection("websites").get());
  await assertFails(unauthDb.collection("websites").doc(siteId).get());
  await assertFails(unauthDb.collection("website_verifications").get());
  await assertFails(unauthDb.collection("sitemaps").get());
  await assertFails(unauthDb.collection("indexed_pages").get());
  await assertFails(unauthDb.collection("crawl_jobs").get());
  await assertFails(unauthDb.collection("crawl_logs").get());
  await assertFails(unauthDb.collection("removal_requests").get());

  await assertFails(
    unauthDb.collection("websites").doc(siteId).set({
      websiteId: siteId,
      ownerUid: ALICE_UID,
      domain: "example.org",
      normalizedDomain: "example.org",
      verificationStatus: "PENDING_VERIFICATION",
      verificationMethod: "HTML_META_TAG",
      verificationTokenHash: sha256Hex("veyra-verify-secret"),
      robotsUrl: "https://example.org/robots.txt",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Webmaster: owner can create unverified website with tokenHash only, update method/sitemap, and query scoped list; forged VERIFIED or duplicate ownership fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const siteId = `site_${sha256Hex("aurastudio.org").slice(0, 32)}`;
  const tokenHash = sha256Hex("veyra-verify-token-123456");

  // 1. Forging VERIFIED status on create MUST fail
  await assertFails(
    aliceDb.collection("websites").doc(siteId).set({
      websiteId: siteId,
      ownerUid: ALICE_UID,
      domain: "aurastudio.org",
      normalizedDomain: "aurastudio.org",
      verificationStatus: "VERIFIED",
      verificationMethod: "HTML_META_TAG",
      verificationTokenHash: tokenHash,
      robotsUrl: "https://aurastudio.org/robots.txt",
      verifiedAt: created,
      createdAt: created,
      updatedAt: created,
    })
  );

  // 2. Non-SHA256 plaintext token MUST fail
  await assertFails(
    aliceDb.collection("websites").doc(siteId).set({
      websiteId: siteId,
      ownerUid: ALICE_UID,
      domain: "aurastudio.org",
      normalizedDomain: "aurastudio.org",
      verificationStatus: "PENDING_VERIFICATION",
      verificationMethod: "HTML_META_TAG",
      verificationTokenHash: "veyra-verify-plaintext-not-sha256",
      robotsUrl: "https://aurastudio.org/robots.txt",
      createdAt: created,
      updatedAt: created,
    })
  );

  // 3. Valid unverified website create succeeds
  await assertSucceeds(
    aliceDb.collection("websites").doc(siteId).set({
      websiteId: siteId,
      ownerUid: ALICE_UID,
      domain: "aurastudio.org",
      normalizedDomain: "aurastudio.org",
      verificationStatus: "PENDING_VERIFICATION",
      verificationMethod: "HTML_META_TAG",
      verificationTokenHash: tokenHash,
      robotsUrl: "https://aurastudio.org/robots.txt",
      createdAt: created,
      updatedAt: created,
    })
  );

  // 4. Scoped list succeeds; unfiltered list fails
  await assertSucceeds(
    aliceDb.collection("websites").where("ownerUid", "==", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("websites").get());

  // 5. Alice can change method & token hash while unverified, and set sitemapUrl draft
  await assertSucceeds(
    aliceDb.collection("websites").doc(siteId).update({
      verificationMethod: "DNS_TXT",
      verificationTokenHash: sha256Hex("veyra-verify-rotated-token"),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("websites").doc(siteId).update({
      sitemapUrl: "https://aurastudio.org/sitemap.xml",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // 6. Client CANNOT flip verificationStatus -> VERIFIED or set verifiedAt!
  await assertFails(
    aliceDb.collection("websites").doc(siteId).update({
      verificationStatus: "VERIFIED",
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    aliceDb.collection("websites").doc(siteId).update({
      verifiedAt: new Date(Date.now() - 200),
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // 7. Duplicate domain ownership across users: Bob CANNOT read, overwrite, or steal deterministic siteId
  await assertFails(bobDb.collection("websites").doc(siteId).get());
  await assertFails(
    bobDb.collection("websites").where("ownerUid", "==", ALICE_UID).get()
  );
  await assertFails(
    bobDb.collection("websites").doc(siteId).set({
      websiteId: siteId,
      ownerUid: BOB_UID,
      domain: "aurastudio.org",
      normalizedDomain: "aurastudio.org",
      verificationStatus: "PENDING_VERIFICATION",
      verificationMethod: "HTML_FILE",
      verificationTokenHash: sha256Hex("bob-token"),
      robotsUrl: "https://aurastudio.org/robots.txt",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(bobDb.collection("websites").doc(siteId).delete());

  // 8. Authenticated user checking an UNCLAIMED domain gets empty snapshot (not PERMISSION_DENIED)
  const unclaimedSiteId = `site_${sha256Hex("unclaimed-new-domain.org").slice(0, 32)}`;
  const unclaimedSnap = await assertSucceeds(
    bobDb.collection("websites").doc(unclaimedSiteId).get()
  );
  if (unclaimedSnap.exists) {
    throw new Error("Expected unclaimed snapshot to have exists == false");
  }

  // 9. Punycode IDN TLDs (e.g. xn--p1ai) are accepted while malformed domains fail
  const idnDomain = "xn--e1afmkfd.xn--p1ai";
  const idnSiteId = `site_${sha256Hex(idnDomain).slice(0, 32)}`;
  await assertSucceeds(
    bobDb.collection("websites").doc(idnSiteId).set({
      websiteId: idnSiteId,
      ownerUid: BOB_UID,
      domain: idnDomain,
      normalizedDomain: idnDomain,
      verificationStatus: "PENDING_VERIFICATION",
      verificationMethod: "HTML_META_TAG",
      verificationTokenHash: sha256Hex("bob-idn-token"),
      robotsUrl: `https://${idnDomain}/robots.txt`,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Webmaster: server-only collections forbid all client writes and enforce owner-scoped reads", async () => {
  const siteId = `site_${sha256Hex("example.org").slice(0, 32)}`;
  const now = new Date(Date.now() - 2000);

  // Seed server-written records bypassing rules (simulates Worker service account)
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection("website_verifications").doc("ver_1").set({
      verificationId: "ver_1",
      websiteId: siteId,
      ownerUid: ALICE_UID,
      normalizedDomain: "example.org",
      method: "HTML_FILE",
      tokenHash: sha256Hex("tok"),
      status: "VERIFIED",
      checkedUrl: "https://example.org/veyra-site-verification.html",
      httpStatus: 200,
      checkedAt: now,
      verifiedAt: now,
    });
    await adminDb.collection("sitemaps").doc("sm_1").set({
      sitemapId: "sm_1",
      websiteId: siteId,
      ownerUid: ALICE_UID,
      normalizedDomain: "example.org",
      sitemapUrl: "https://example.org/sitemap.xml",
      kind: "URLSET",
      discoveryStatus: "DISCOVERED",
      discoveredUrlCount: 12,
      childSitemapCount: 0,
      createdAt: now,
      updatedAt: now,
    });
    await adminDb.collection("indexed_pages").doc("pg_1").set({
      pageId: "pg_1",
      websiteId: siteId,
      ownerUid: ALICE_UID,
      normalizedDomain: "example.org",
      url: "https://example.org/",
      status: "INDEXED",
    });
    await adminDb.collection("crawl_jobs").doc("job_1").set({
      jobId: "job_1",
      websiteId: siteId,
      ownerUid: ALICE_UID,
      normalizedDomain: "example.org",
      targetUrl: "https://example.org/",
      source: "SITEMAP",
      status: "CRAWL_PENDING",
      robotsAllowed: true,
      createdAt: now,
      updatedAt: now,
    });
    await adminDb.collection("crawl_logs").doc("log_1").set({
      logId: "log_1",
      websiteId: siteId,
      ownerUid: ALICE_UID,
      normalizedDomain: "example.org",
      eventType: "VERIFICATION",
      status: "VERIFIED",
      message: "Verified",
      createdAt: now,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Owner Alice can read her own scoped queries
  await assertSucceeds(
    aliceDb.collection("website_verifications").where("ownerUid", "==", ALICE_UID).get()
  );
  await assertSucceeds(
    aliceDb.collection("sitemaps").where("ownerUid", "==", ALICE_UID).get()
  );
  await assertSucceeds(
    aliceDb.collection("indexed_pages").where("ownerUid", "==", ALICE_UID).get()
  );
  await assertSucceeds(
    aliceDb.collection("crawl_jobs").where("ownerUid", "==", ALICE_UID).get()
  );
  await assertSucceeds(
    aliceDb.collection("crawl_logs").where("ownerUid", "==", ALICE_UID).get()
  );

  // Bob CANNOT read Alice's docs
  await assertFails(bobDb.collection("website_verifications").doc("ver_1").get());
  await assertFails(bobDb.collection("sitemaps").doc("sm_1").get());
  await assertFails(bobDb.collection("indexed_pages").doc("pg_1").get());
  await assertFails(bobDb.collection("crawl_jobs").doc("job_1").get());
  await assertFails(bobDb.collection("crawl_logs").doc("log_1").get());
  await assertFails(
    bobDb.collection("indexed_pages").where("ownerUid", "==", ALICE_UID).get()
  );

  // Neither Alice nor Bob can write ANY of the 5 server-controlled collections
  await assertFails(
    aliceDb.collection("indexed_pages").doc("pg_fake").set({
      pageId: "pg_fake",
      websiteId: siteId,
      ownerUid: ALICE_UID,
      normalizedDomain: "example.org",
      url: "https://example.org/fake",
      status: "INDEXED",
    })
  );
  await assertFails(
    aliceDb.collection("website_verifications").doc("ver_fake").set({
      verificationId: "ver_fake",
      websiteId: siteId,
      ownerUid: ALICE_UID,
      normalizedDomain: "example.org",
      method: "DNS_TXT",
      tokenHash: sha256Hex("tok"),
      status: "VERIFIED",
      checkedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("sitemaps").doc("sm_fake").set({
      sitemapId: "sm_fake",
      websiteId: siteId,
      ownerUid: ALICE_UID,
      normalizedDomain: "example.org",
      sitemapUrl: "https://example.org/sitemap.xml",
      kind: "URLSET",
      discoveryStatus: "DISCOVERED",
      discoveredUrlCount: 10,
      childSitemapCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("crawl_jobs").doc("job_fake").set({
      jobId: "job_fake",
      websiteId: siteId,
      ownerUid: ALICE_UID,
      normalizedDomain: "example.org",
      targetUrl: "https://example.org/x",
      source: "MANUAL_CRAWL_REQUEST",
      status: "CRAWL_PENDING",
      robotsAllowed: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("crawl_logs").doc("log_fake").set({
      logId: "log_fake",
      websiteId: siteId,
      ownerUid: ALICE_UID,
      normalizedDomain: "example.org",
      eventType: "VERIFICATION",
      status: "VERIFIED",
      message: "Forged",
      createdAt: now,
    })
  );
});

test("Webmaster: removal_requests enforces parent website ownership and prevents status spoofing", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const siteId = `site_${sha256Hex("example.org").slice(0, 32)}`;

  await aliceDb.collection("websites").doc(siteId).set({
    websiteId: siteId,
    ownerUid: ALICE_UID,
    domain: "example.org",
    normalizedDomain: "example.org",
    verificationStatus: "PENDING_VERIFICATION",
    verificationMethod: "HTML_META_TAG",
    verificationTokenHash: sha256Hex("tok"),
    robotsUrl: "https://example.org/robots.txt",
    createdAt: now,
    updatedAt: now,
  });

  // Valid removal request by Alice for her own domain succeeds
  await assertSucceeds(
    aliceDb.collection("removal_requests").doc("rem_1").set({
      requestId: "rem_1",
      websiteId: siteId,
      ownerUid: ALICE_UID,
      normalizedDomain: "example.org",
      targetUrl: "https://example.org/outdated-page",
      reason: "Outdated public document removed from origin.",
      status: "PENDING_REVIEW",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice cannot pre-mark removal request as PROCESSED
  await assertFails(
    aliceDb.collection("removal_requests").doc("rem_2").set({
      requestId: "rem_2",
      websiteId: siteId,
      ownerUid: ALICE_UID,
      normalizedDomain: "example.org",
      targetUrl: "https://example.org/page2",
      reason: "Remove immediately.",
      status: "PROCESSED",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob cannot submit a removal request referencing Alice's websiteId
  await assertFails(
    bobDb.collection("removal_requests").doc("rem_bob").set({
      requestId: "rem_bob",
      websiteId: siteId,
      ownerUid: BOB_UID,
      normalizedDomain: "example.org",
      targetUrl: "https://example.org/",
      reason: "Malicious takedown attempt",
      status: "PENDING_REVIEW",
      createdAt: now,
      updatedAt: now,
    })
  );
});
