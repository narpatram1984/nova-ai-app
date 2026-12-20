const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";
const OWNER_UID = "owner_uid_999";
const OWNER_EMAIL = "NarpatRam1987@gmail.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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

function pastDate(msAgo = 2000) {
  return new Date(Date.now() - msAgo);
}

test("Unauthenticated users cannot read or write profiles, chats, or config", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("config").doc("app").get());
  await assertFails(unauthDb.collection("errorLogs").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
});

test("User can create and update own profile but cannot escalate plan or read others", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const now = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      photoUrl: "",
      plan: "free",
      status: "active",
      chatCount: 0,
      imageCount: 0,
      searchCount: 0,
      docCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Self plan escalation rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      plan: "premium",
      updatedAt: pastDate(1000),
    })
  );

  // Self profile counter increment succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      chatCount: 1,
      updatedAt: pastDate(1000),
    })
  );

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );

  // Bob cannot read Alice profile or list users
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
});

test("User conversations and messages are strictly isolated", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").set({
      userId: ALICE_UID,
      title: "Math Help",
      folder: "study",
      language: "hinglish",
      pinned: false,
      messageCount: 1,
      lastMessagePreview: "Explain Pythagoras theorem",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      role: "user",
      content: "Explain Pythagoras theorem in Hinglish",
      modelUsed: "user",
      createdAt: now,
    })
  );

  // Partial update on conversation succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").update({
      title: "Pythagoras Theorem",
      pinned: true,
      updatedAt: pastDate(1000),
    })
  );

  // Bob denied reading or listing Alice conversations
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").collection("messages").get());
});

test("Only verified owner email can manage app config, users, and error logs; spoofed unverified email denied", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER_UID, { email: OWNER_EMAIL, email_verified: true }).firestore();
  const spoofDb = testEnv.authenticatedContext("spoof_uid", { email: OWNER_EMAIL, email_verified: false }).firestore();
  const studentDb = testEnv.authenticatedContext(ALICE_UID, { email: "student@example.com", email_verified: true }).firestore();
  const now = pastDate(5000);

  const configPayload = {
    activeChatModel: "gemini-4-hydrogen",
    fallbackChatModel: "gemini-3.5-flash-lite",
    activeImageModel: "gemini-nano-banana-2.1",
    videoProviderStatus: "not_configured",
    searchProviderStatus: "grounded_search",
    maxFreeChatsPerDay: 50,
    maxFreeImagesPerDay: 10,
    maxFreeSearchesPerDay: 20,
    maxFreeDocsPerDay: 10,
    premiumChatsPerDay: 500,
    premiumImagesPerDay: 100,
    maintenanceMode: false,
    announcementBanner: "",
    createdAt: now,
    updatedAt: now,
  };

  // Student and unverified email spoof denied
  await assertFails(studentDb.collection("config").doc("app").set(configPayload));
  await assertFails(spoofDb.collection("config").doc("app").set(configPayload));

  // Verified owner succeeds
  await assertSucceeds(ownerDb.collection("config").doc("app").set(configPayload));
  await assertSucceeds(studentDb.collection("config").doc("app").get());

  // Error logs: student can create own log, cannot list or read; owner can list
  await assertSucceeds(
    studentDb.collection("errorLogs").doc("err_1").set({
      userId: ALICE_UID,
      feature: "image_gen",
      code: "QUOTA",
      message: "Quota exceeded",
      createdAt: now,
    })
  );
  await assertFails(studentDb.collection("errorLogs").get());
  await assertFails(spoofDb.collection("errorLogs").get());
  await assertSucceeds(ownerDb.collection("errorLogs").get());
});

test("Builder projects and source files are isolated per user", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").set({
      userId: ALICE_UID,
      name: "Task Tracker",
      description: "Simple task tracking web app",
      projectType: "website",
      architectureSummary: "SPA with HTML/CSS/JS",
      deployInstructions: "Host index.html on Firebase Hosting",
      databaseSchema: "",
      previewHtml: "<!doctype html><html><body><h1>Hi</h1></body></html>",
      modelUsed: "gemini-4-hydrogen",
      fileCount: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").collection("files").doc("file_1").set({
      userId: ALICE_UID,
      path: "index.html",
      language: "html",
      content: "<!doctype html><html><body><h1>Hi</h1></body></html>",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").collection("files").doc("file_1").update({
      content: "<!doctype html><html><body><h1>Updated</h1></body></html>",
      updatedAt: pastDate(1000),
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").collection("files").get());
});
