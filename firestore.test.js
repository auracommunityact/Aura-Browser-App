const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_101";
const BOB_UID = "bob_uid_202";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

  // List empty subcollection succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("bookmarks").get()
  );

  // Create valid bookmark matching Kotlin CloudSyncRepository payload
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

  // Partial update succeeds while preserving createdAt and userId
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

  // Reject ghost/extra fields (e.g. @DocumentId 'id' or 'isAdmin')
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

  // Reject immutable createdAt mutation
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

  // Reject tampered future timestamp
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

  // Delete succeeds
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

  // Cross-user isolation: Bob cannot read or mutate Alice's history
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

  // Reject invalid search engine enum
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

  // Reject wrong preferences doc ID
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("preferences")
      .doc("other")
      .set({
        userId: ALICE_UID,
        searchEngine: "GOOGLE",
        themeMode: "DARK",
        homeBackground: "MIDNIGHT",
        httpsOnly: true,
        blockThirdPartyCookies: true,
        desktopModeDefault: false,
        createdAt: created,
        updatedAt: created,
      })
  );
});
