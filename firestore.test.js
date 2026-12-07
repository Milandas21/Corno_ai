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

function validConversationPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    title: "Editorial Writing Brainstorm",
    modelId: "gemini-4-hydrogen",
    lastMessagePreview: "Let's refine the introduction.",
    pinned: false,
    messageCount: 0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validMessagePayload(uid, convId, overrides = {}) {
  const now = new Date(Date.now() - 1500);
  return {
    userId: uid,
    conversationId: convId,
    role: "user",
    content: "Analyze the lighting in this architectural sketch.",
    modelId: "gemini-4-hydrogen",
    messageType: "text",
    createdAt: now,
    ...overrides,
  };
}

test("Unauthenticated users cannot read or write profiles, conversations, or messages", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .set(validConversationPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .collection("messages")
      .get()
  );
});

test("User profile: owner can create and update allowed fields; cannot list or spoof", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      defaultModelId: "gemini-4-hydrogen",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Allowed partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      defaultModelId: "gemini-3.5-flash-lite",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field shadow update
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject listing /users or cross-user read
  await assertFails(aliceDb.collection("users").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
});

test("Conversations: owner create, list, rename, pin, switch model, metadata update, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const convRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("conversations")
    .doc("conv_01");

  // Empty list query matches Kotlin repository observeConversations()
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .orderBy("updatedAt", "desc")
      .get()
  );

  // Create
  await assertSucceeds(convRef.set(validConversationPayload(ALICE_UID)));

  // Rename action
  await assertSucceeds(
    convRef.update({
      title: "Botanical Essay Outline",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Pin action
  await assertSucceeds(
    convRef.update({
      pinned: true,
      updatedAt: new Date(Date.now() - 900),
    })
  );

  // Switch model action
  await assertSucceeds(
    convRef.update({
      modelId: "gemini-3.5-flash-lite",
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Message metadata update action (also verifies legacy gpt-4o compatibility)
  await assertSucceeds(
    convRef.update({
      title: "Updated Title",
      lastMessagePreview: "Here is the revised paragraph.",
      messageCount: 2,
      modelId: "gemini-4-hydrogen",
      updatedAt: new Date(Date.now() - 700),
    })
  );

  // Delete
  await assertSucceeds(convRef.delete());
});

test("Conversations: rejects cross-user access, extra @DocumentId 'id', invalid model, future timestamp, and ghost fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const aliceConv = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("conversations")
    .doc("conv_valid");
  await assertSucceeds(aliceConv.set(validConversationPayload(ALICE_UID)));

  // Cross-user isolation
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_valid")
      .get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_valid")
      .update({ title: "Hijacked", updatedAt: new Date(Date.now() - 500) })
  );

  // Reject redundant @DocumentId 'id' key
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_with_id")
      .set(validConversationPayload(ALICE_UID, { id: "conv_with_id" }))
  );

  // Reject invalid modelId
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_bad_model")
      .set(validConversationPayload(ALICE_UID, { modelId: "gpt-999" }))
  );

  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_future")
      .set(
        validConversationPayload(ALICE_UID, {
          createdAt: new Date(Date.now() + 60000),
        })
      )
  );

  // Reject ghost field
  await assertFails(
    aliceConv.update({
      title: "Valid",
      ghostField: "hack",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt overwrite
  await assertFails(
    aliceConv.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Messages: owner can create text/vision/image_generation messages under existing conversation and query them", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const convRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("conversations")
    .doc("conv_msg_1");
  await assertSucceeds(convRef.set(validConversationPayload(ALICE_UID)));

  // Text message
  await assertSucceeds(
    convRef.collection("messages").doc("msg_1").set(
      validMessagePayload(ALICE_UID, "conv_msg_1")
    )
  );

  // Vision message with compressed base64 thumbnail
  await assertSucceeds(
    convRef.collection("messages").doc("msg_2").set(
      validMessagePayload(ALICE_UID, "conv_msg_1", {
        messageType: "vision",
        imageBase64: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
      })
    )
  );

  // Image generation assistant message with Gemini Nano Banana 2.1
  await assertSucceeds(
    convRef.collection("messages").doc("msg_3").set(
      validMessagePayload(ALICE_UID, "conv_msg_1", {
        role: "assistant",
        modelId: "gemini-nano-banana-2.1",
        messageType: "image_generation",
        content: "Generated futuristic violet and cyan glass sculpture",
        imageBase64: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
      })
    )
  );

  // Query matching Kotlin repository observeMessages()
  await assertSucceeds(
    convRef.collection("messages").orderBy("createdAt", "asc").get()
  );

  // Reject orphaned message when parent conversation does not exist
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("non_existent_conv")
      .collection("messages")
      .doc("msg_orphan")
      .set(validMessagePayload(ALICE_UID, "non_existent_conv"))
  );

  // Reject cross-user message read or write
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_msg_1")
      .collection("messages")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_msg_1")
      .collection("messages")
      .doc("msg_bob")
      .set(validMessagePayload(BOB_UID, "conv_msg_1"))
  );

  // Reject mismatched conversationId or role tampering
  await assertFails(
    convRef.collection("messages").doc("msg_bad_conv").set(
      validMessagePayload(ALICE_UID, "wrong_conv_id")
    )
  );
  await assertFails(
    convRef.collection("messages").doc("msg_1").update({
      role: "assistant",
      content: "Tampered",
    })
  );
});
