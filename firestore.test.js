const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_goatxr_1";
const BOB_UID = "bob_goatxr_2";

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

test("Unauthenticated users cannot read or write private or community docs", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauth
      .collection("community_profiles")
      .where("moderationStatus", "==", "APPROVED")
      .get()
  );
  await assertFails(
    unauth.collection("community_profiles").doc("p1").set({
      authorId: ALICE_UID,
      name: "Unauth Proxy",
    })
  );
});

test("User account & encrypted backup isolation across users", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      syncEnabled: true,
      vipStatus: "FREE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob cannot read or write Alice's user doc or backups
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("backups").doc("b1").set({
      userId: ALICE_UID,
      encryptedPayload: "AESGCM_CIPHERTEXT_1234567890",
      profileCount: 2,
      checksum: "sha256abc123",
      appVersion: "1.0",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice can write encrypted backup & list her own backups
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("backups").doc("b1").set({
      userId: ALICE_UID,
      encryptedPayload: "AESGCM_CIPHERTEXT_1234567890",
      profileCount: 2,
      checksum: "sha256abc123",
      appVersion: "1.0",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("backups").get()
  );
});

test("Community profile create, aligned query, rating, and shadow update rejection", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    alice.collection("community_profiles").doc("srv_1").set({
      authorId: ALICE_UID,
      name: "Frankfurt SOCKS5 Node",
      protocol: "SOCKS5",
      host: "198.51.100.12",
      port: 1080,
      countryCode: "DE",
      countryName: "Germany",
      city: "Frankfurt",
      description: "Community test relay",
      sourceInfo: "User submitted",
      moderationStatus: "APPROVED",
      lastTestStatus: "UNCHECKED",
      ratingSum: 0,
      ratingCount: 0,
      reportCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Aligned list query succeeds, unfiltered query fails
  await assertSucceeds(
    bob
      .collection("community_profiles")
      .where("moderationStatus", "==", "APPROVED")
      .get()
  );
  await assertFails(bob.collection("community_profiles").get());

  // Bob can rate (+1 count, +5 sum)
  await assertSucceeds(
    bob.collection("community_profiles").doc("srv_1").update({
      ratingSum: 5,
      ratingCount: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob cannot hijack authorId or inject ghost fields
  await assertFails(
    bob.collection("community_profiles").doc("srv_1").update({
      authorId: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    alice.collection("community_profiles").doc("srv_2").set({
      id: "srv_2",
      authorId: ALICE_UID,
      name: "Ghost ID Field",
      protocol: "HTTP",
      host: "198.51.100.13",
      port: 8080,
      countryCode: "US",
      countryName: "United States",
      city: "New York",
      description: "Test",
      sourceInfo: "User submitted",
      moderationStatus: "APPROVED",
      lastTestStatus: "UNCHECKED",
      ratingSum: 0,
      ratingCount: 0,
      reportCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Community report & favorite require valid parent profile and owner match", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    alice.collection("community_profiles").doc("srv_1").set({
      authorId: ALICE_UID,
      name: "Tokyo HTTP",
      protocol: "HTTP",
      host: "203.0.113.5",
      port: 3128,
      countryCode: "JP",
      countryName: "Japan",
      city: "Tokyo",
      description: "Public relay",
      sourceInfo: "Community",
      moderationStatus: "APPROVED",
      lastTestStatus: "UNCHECKED",
      ratingSum: 0,
      ratingCount: 0,
      reportCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    bob.collection("community_reports").doc("rep_1").set({
      reporterId: BOB_UID,
      profileId: "srv_1",
      reason: "Offline / Unreachable",
      details: "Connection timed out",
      status: "OPEN",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Orphaned report fails
  await assertFails(
    bob.collection("community_reports").doc("rep_2").set({
      reporterId: BOB_UID,
      profileId: "nonexistent_srv",
      reason: "Spam",
      status: "OPEN",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    bob.collection("community_favorites").doc("fav_1").set({
      userId: BOB_UID,
      profileId: "srv_1",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    alice.collection("community_favorites").where("userId", "==", BOB_UID).get()
  );
});
