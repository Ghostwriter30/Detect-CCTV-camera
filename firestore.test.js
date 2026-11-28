const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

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

test("Unauthenticated user: denied all reads and writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("cameras").get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("cameras")
      .doc("cam_1")
      .set({
        userId: ALICE_UID,
        cameraKey: "LAN_192_168_1_10",
        displayName: "Hallway Cam",
        address: "192.168.1.10",
        vendor: "Hikvision",
        discoverySource: "LAN_HOST",
        status: "ACTIVE_IN_RANGE",
        distanceMeters: 12.5,
        rssiDbm: -54,
        openPorts: "554,8000",
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Owner: valid camera create, list, partial update, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const camRef = aliceDb.collection("users").doc(ALICE_UID).collection("cameras").doc("cam_1");

  await assertSucceeds(
    camRef.set({
      userId: ALICE_UID,
      cameraKey: "LAN_192_168_1_10",
      displayName: "Hallway Cam",
      address: "192.168.1.10",
      vendor: "Hikvision",
      discoverySource: "LAN_HOST",
      status: "ACTIVE_IN_RANGE",
      distanceMeters: 12.5,
      rssiDbm: -54,
      openPorts: "554,8000",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cameras").get()
  );

  await assertSucceeds(
    camRef.update({
      status: "VERIFIED_SAFE",
      notes: "Confirmed office entrance unit",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field / shadow update
  await assertFails(
    camRef.update({
      status: "VERIFIED_SAFE",
      isAdminBypass: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt overwrite
  await assertFails(
    camRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(camRef.delete());
});

test("Cross-user isolation: Bob cannot read or modify Alice's cameras, notes, or scores", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    const ts = new Date(Date.now() - 5000);
    await db.collection("users").doc(ALICE_UID).collection("cameras").doc("cam_1").set({
      userId: ALICE_UID,
      cameraKey: "BLE_AA_BB",
      displayName: "Doorbell BLE",
      address: "AA:BB:CC:DD:EE:FF",
      vendor: "Ring",
      discoverySource: "BLE",
      status: "ACTIVE_IN_RANGE",
      distanceMeters: 8.0,
      rssiDbm: -62,
      openPorts: "",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("users").doc(ALICE_UID).collection("security_notes").doc("note_1").set({
      userId: ALICE_UID,
      title: "Perimeter Brief",
      category: "AI_BRIEF",
      content: "Checked 59m corridor.",
      modelUsed: "gemini-3.8-flash",
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("cameras").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("cameras").doc("cam_1").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("cameras").doc("cam_1").update({
      status: "BLOCKED_FLAGGED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("security_notes").doc("note_1").get()
  );
});

test("Security notes & game scores: enforce bounds, no @DocumentId id field, and future timestamp rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const nowPast = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("security_notes").doc("note_ok").set({
      userId: ALICE_UID,
      title: "Audio Check",
      category: "AUDIO_TRANSCRIPT",
      content: "Recorded lobby sweep note.",
      modelUsed: "gemini-3.8-flash",
      createdAt: nowPast,
      updatedAt: nowPast,
    })
  );

  // Reject extra `id` field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("security_notes").doc("note_bad_id").set({
      id: "note_bad_id",
      userId: ALICE_UID,
      title: "Bad Note",
      category: "AI_BRIEF",
      content: "Should fail",
      modelUsed: "gemini-3.8-flash",
      createdAt: nowPast,
      updatedAt: nowPast,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("game_scores").doc("score_future").set({
      userId: ALICE_UID,
      score: 1250,
      waveReached: 4,
      threatsNeutralized: 18,
      mode: "STANDARD",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("game_scores").doc("score_ok").set({
      userId: ALICE_UID,
      score: 1250,
      waveReached: 4,
      threatsNeutralized: 18,
      mode: "STANDARD",
      createdAt: nowPast,
      updatedAt: nowPast,
    })
  );
});
