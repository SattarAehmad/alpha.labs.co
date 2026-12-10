const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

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

test("Unauthenticated user cannot read or write user profiles or videos", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("videos").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .set({
        userId: ALICE_UID,
        displayName: "Alice",
        credits: 50,
        totalGenerated: 0,
        preferredProvider: "GEMINI_OMNI",
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Owner can create profile with 50 starter credits and update preferences or bounded credits", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Creator",
      email: "alice@example.com",
      credits: 50,
      totalGenerated: 0,
      preferredProvider: "GEMINI_OMNI",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Update provider preference
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredProvider: "RUNWAY",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Spend credits
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      credits: 40,
      totalGenerated: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bounded refund (e.g. failed 5m clip) succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      credits: 90,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Reject arbitrary credit inflation (> +250)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      credits: 9999,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Reject ghost field injection
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredProvider: "FAL_AI",
      isAdmin: true,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Owner cannot start profile with inflated credits", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      credits: 500,
      totalGenerated: 0,
      preferredProvider: "GEMINI_OMNI",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Cross-user access to profiles and videos is strictly denied", async () => {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      credits: 50,
      totalGenerated: 0,
      preferredProvider: "GEMINI_OMNI",
      createdAt: now,
      updatedAt: now,
    });
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("videos")
      .doc("vid_bob_1")
      .set({
        userId: BOB_UID,
        jobId: "job_bob_1",
        prompt: "Neon cyberpunk rain",
        mode: "TEXT_TO_VIDEO",
        stylePreset: "Cyberpunk",
        aspectRatio: "9:16",
        durationSeconds: 5,
        nativeAudio: true,
        provider: "GEMINI_OMNI",
        creditCost: 10,
        status: "QUEUED",
        progressPercent: 10,
        createdAt: now,
        updatedAt: now,
      });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("videos").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("videos")
      .doc("vid_bob_1")
      .get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("videos")
      .doc("vid_bob_1")
      .delete()
  );
});

test("Owner video lifecycle: create QUEUED, update to RENDERING -> COMPLETED, terminal lock, and delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);
  const videoRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("videos")
    .doc("vid_alice_1");

  // Create without `@DocumentId` `id` field
  await assertSucceeds(
    videoRef.set({
      userId: ALICE_UID,
      jobId: "job_alice_1",
      prompt: "A golden retriever surfing at sunset",
      enhancedPrompt:
        "Golden hour tracking shot of a retriever riding an ocean wave",
      mode: "TEXT_TO_VIDEO",
      stylePreset: "Cinematic",
      aspectRatio: "9:16",
      durationSeconds: 5,
      nativeAudio: true,
      provider: "GEMINI_OMNI",
      creditCost: 10,
      status: "QUEUED",
      progressPercent: 15,
      createdAt: now,
      updatedAt: now,
    })
  );

  // List own videos (matches Kotlin repository query)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("videos").get()
  );

  // Reject creating doc with extra `id` field
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("videos")
      .doc("vid_alice_bad")
      .set({
        id: "vid_alice_bad",
        userId: ALICE_UID,
        jobId: "job_bad",
        prompt: "Test",
        mode: "TEXT_TO_VIDEO",
        stylePreset: "Anime",
        aspectRatio: "16:9",
        durationSeconds: 5,
        nativeAudio: false,
        provider: "RUNWAY",
        creditCost: 5,
        status: "QUEUED",
        progressPercent: 0,
        createdAt: now,
        updatedAt: now,
      })
  );

  // Transition QUEUED -> RENDERING
  await assertSucceeds(
    videoRef.update({
      status: "RENDERING",
      progressPercent: 60,
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Reject immutable prompt modification during update
  await assertFails(
    videoRef.update({
      prompt: "Tampered prompt",
      updatedAt: new Date(Date.now() - 1500),
    })
  );

  // Transition RENDERING -> COMPLETED
  await assertSucceeds(
    videoRef.update({
      status: "COMPLETED",
      progressPercent: 100,
      videoUrl: "https://cdn.example.com/clipforge/vid_alice_1.mp4",
      thumbnailUrl: "https://cdn.example.com/clipforge/vid_alice_1.jpg",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal state lock: cannot update once COMPLETED
  await assertFails(
    videoRef.update({
      status: "RENDERING",
      progressPercent: 50,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Owner can delete video
  await assertSucceeds(videoRef.delete());

  // 5-minute (300s) clip spending all 50 credits succeeds
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("videos")
      .doc("vid_alice_5m")
      .set({
        userId: ALICE_UID,
        jobId: "job_alice_5m",
        prompt: "Long 5-minute cinematic journey",
        mode: "TEXT_TO_VIDEO",
        stylePreset: "Cinematic",
        aspectRatio: "16:9",
        durationSeconds: 300,
        nativeAudio: true,
        provider: "GEMINI_OMNI",
        creditCost: 50,
        status: "QUEUED",
        progressPercent: 10,
        createdAt: now,
        updatedAt: now,
      })
  );

  // Reject durations out of [5, 300] range
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("videos")
      .doc("vid_alice_too_long")
      .set({
        userId: ALICE_UID,
        jobId: "job_too_long",
        prompt: "Too long clip",
        mode: "TEXT_TO_VIDEO",
        stylePreset: "Cinematic",
        aspectRatio: "16:9",
        durationSeconds: 301,
        nativeAudio: false,
        provider: "GEMINI_OMNI",
        creditCost: 50,
        status: "QUEUED",
        progressPercent: 0,
        createdAt: now,
        updatedAt: now,
      })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("videos")
      .doc("vid_alice_too_short")
      .set({
        userId: ALICE_UID,
        jobId: "job_too_short",
        prompt: "Too short clip",
        mode: "TEXT_TO_VIDEO",
        stylePreset: "Cinematic",
        aspectRatio: "16:9",
        durationSeconds: 4,
        nativeAudio: false,
        provider: "GEMINI_OMNI",
        creditCost: 8,
        status: "QUEUED",
        progressPercent: 0,
        createdAt: now,
        updatedAt: now,
      })
  );
});
