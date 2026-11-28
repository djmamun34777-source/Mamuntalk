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
const CHARLIE_UID = "charlie_uid_003";
const VALID_HASH = "a".repeat(64);
const BOB_HASH = "b".repeat(64);

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const pastDate = (offsetMs = 2000) => new Date(Date.now() - offsetMs);
const futureDate = () => new Date(Date.now() + 60000);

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

// 1. User Profile PII Isolation & Unverified Phone Invariant
test("User profile: owner create/update works; spoofing phoneVerified or cross-user read fails", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate();

  // Unauthenticated denied
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());

  // Spoofing phoneVerified = true denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      userHandle: "MT-100001",
      displayName: "Alice",
      phoneNumber: "+8801712345678",
      phoneHash: VALID_HASH,
      phoneVerified: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Valid create succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      userHandle: "MT-100001",
      displayName: "Alice",
      phoneNumber: "+8801712345678",
      phoneHash: VALID_HASH,
      phoneVerified: false,
      online: true,
      showOnlineStatus: true,
      sendReadReceipts: true,
      contactSyncEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Partial update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice Akter",
      updatedAt: pastDate(500),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Time Traveler",
      updatedAt: futureDate(),
    })
  );

  // Shadow field injection rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );

  // Cross-user PII read rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
});

// 2. Privacy-Preserving Phone Hash & Handle Lookup (No List Scraping!)
test("Phone hash directory: exact get succeeds, list scraping fails, cross-user overwrite fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate();

  await assertSucceeds(
    aliceDb.collection("phone_hashes").doc(VALID_HASH).set({
      uid: ALICE_UID,
      phoneHash: VALID_HASH,
      displayName: "Alice",
      userHandle: "MT-100001",
      online: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Exact lookup by Bob succeeds (privacy-preserving contact sync)
  await assertSucceeds(bobDb.collection("phone_hashes").doc(VALID_HASH).get());

  // Directory scraping via list MUST fail
  await assertFails(bobDb.collection("phone_hashes").get());

  // Bob cannot overwrite Alice's phone hash entry
  await assertFails(
    bobDb.collection("phone_hashes").doc(VALID_HASH).update({
      displayName: "Hijacked",
      updatedAt: pastDate(500),
    })
  );

  // Handle lookup exact get succeeds, list fails
  await assertSucceeds(
    aliceDb.collection("user_handles").doc("mt-100001").set({
      uid: ALICE_UID,
      userHandle: "MT-100001",
      displayName: "Alice",
      online: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(bobDb.collection("user_handles").doc("mt-100001").get());
  await assertFails(bobDb.collection("user_handles").get());
});

// 3. Private User Subcollections: Contacts, Blocked, Call History
test("User subcollections: owner access works, cross-user access denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("contacts").doc(BOB_UID).set({
      contactUid: BOB_UID,
      displayName: "Bob",
      userHandle: "MT-200002",
      phoneLabel: "+8801712999999",
      online: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("contacts").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("contacts").get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocked").doc(CHARLIE_UID).set({
      blockedUid: CHARLIE_UID,
      displayName: "Charlie",
      reason: "Spam",
      createdAt: ts,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("blocked").get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("call_history").doc("call_log_1").set({
      callId: "call_001",
      peerUid: BOB_UID,
      peerName: "Bob",
      peerHandle: "MT-200002",
      callType: "AUDIO",
      direction: "OUTGOING",
      status: "CALL_ENDED",
      durationSeconds: 125,
      createdAt: ts,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("call_history").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("call_history").get());
});

// 4. Direct & Group Chats + Messages
test("Chats & messages: members read/write with array-contains filter; non-members denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate();

  // Non-existent direct chat lookup succeeds for participants (first-time DM check) and fails for outsiders
  const dmId = `dm_${ALICE_UID}_${BOB_UID}`;
  await assertSucceeds(aliceDb.collection("chats").doc(dmId).get());
  await assertFails(charlieDb.collection("chats").doc(dmId).get());

  await assertSucceeds(
    aliceDb.collection("chats").doc("chat_ab").set({
      chatType: "direct",
      memberUids: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      lastMessageText: "Hello!",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: ts,
      createdBy: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Scoped member list query succeeds; unfiltered query fails
  await assertSucceeds(
    bobDb.collection("chats").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(bobDb.collection("chats").get());
  await assertFails(charlieDb.collection("chats").doc("chat_ab").get());

  // Send message
  await assertSucceeds(
    aliceDb.collection("chats").doc("chat_ab").collection("messages").doc("msg_1").set({
      chatId: "chat_ab",
      memberUids: [ALICE_UID, BOB_UID],
      senderId: ALICE_UID,
      senderName: "Alice",
      messageType: "TEXT",
      text: "Assalamu Alaikum!",
      status: "SENT",
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob marks message read (allowed action)
  await assertSucceeds(
    bobDb.collection("chats").doc("chat_ab").collection("messages").doc("msg_1").update({
      status: "READ",
      readBy: [ALICE_UID, BOB_UID],
      updatedAt: pastDate(500),
    })
  );

  // Bob cannot soft-delete Alice's message
  await assertFails(
    bobDb.collection("chats").doc("chat_ab").collection("messages").doc("msg_1").update({
      deleted: true,
      text: "",
      updatedAt: pastDate(400),
    })
  );

  // Alice can soft-delete her own message
  await assertSucceeds(
    aliceDb.collection("chats").doc("chat_ab").collection("messages").doc("msg_1").update({
      deleted: true,
      text: "",
      updatedAt: pastDate(300),
    })
  );

  // Alice member-filtered list succeeds
  await assertSucceeds(
    aliceDb.collection("chats").doc("chat_ab").collection("messages")
      .where("memberUids", "array-contains", ALICE_UID).get()
  );

  // Charlie cannot read Alice & Bob's message or list unfiltered messages
  await assertFails(
    charlieDb.collection("chats").doc("chat_ab").collection("messages").doc("msg_1").get()
  );
  await assertFails(
    charlieDb.collection("chats").doc("chat_ab").collection("messages").get()
  );
});

// 5. Real-Time WebRTC Call State Machine & Terminal State Locking
test("Calls & ICE candidates: strict CALLING -> RINGING -> CONNECTED -> CALL_ENDED transitions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate();

  // Caller cannot fake RINGING on create
  await assertFails(
    aliceDb.collection("calls").doc("call_fake").set({
      callerUid: ALICE_UID,
      callerName: "Alice",
      callerHandle: "MT-100001",
      calleeUid: BOB_UID,
      calleeName: "Bob",
      calleeHandle: "MT-200002",
      participantUids: [ALICE_UID, BOB_UID],
      callType: "AUDIO",
      status: "RINGING",
      offerSdp: "v=0...",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Valid CALLING creation with empty offerSdp for instant ringing
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_1").set({
      callerUid: ALICE_UID,
      callerName: "Alice",
      callerHandle: "MT-100001",
      calleeUid: BOB_UID,
      calleeName: "Bob",
      calleeHandle: "MT-200002",
      participantUids: [ALICE_UID, BOB_UID],
      callType: "VIDEO",
      status: "CALLING",
      offerSdp: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Scoped incoming call queries succeed for Bob; unfiltered or outsider queries fail
  await assertSucceeds(
    bobDb.collection("calls").where("calleeUid", "==", BOB_UID).get()
  );
  await assertSucceeds(
    bobDb.collection("calls").where("participantUids", "array-contains", BOB_UID).get()
  );
  await assertFails(bobDb.collection("calls").get());
  await assertFails(
    charlieDb.collection("calls").where("calleeUid", "==", BOB_UID).get()
  );

  // Caller CANNOT self-transition to RINGING
  await assertFails(
    aliceDb.collection("calls").doc("call_1").update({
      status: "RINGING",
      updatedAt: pastDate(900),
    })
  );

  // Callee acknowledges receipt -> RINGING
  await assertSucceeds(
    bobDb.collection("calls").doc("call_1").update({
      status: "RINGING",
      updatedAt: pastDate(850),
    })
  );

  // Action 0: Caller attaches WebRTC SDP offer while RINGING (callee cannot tamper with offerSdp)
  await assertFails(
    bobDb.collection("calls").doc("call_1").update({
      offerSdp: "v=0\r\nspoofed",
      updatedAt: pastDate(820),
    })
  );
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_1").update({
      offerSdp: "v=0\r\no=- 123 2 IN IP4 127.0.0.1",
      updatedAt: pastDate(800),
    })
  );

  // Callee accepts with SDP answer -> CONNECTED
  await assertSucceeds(
    bobDb.collection("calls").doc("call_1").update({
      status: "CONNECTED",
      answerSdp: "v=0\r\no=- 456 2 IN IP4 127.0.0.1",
      connectedAt: pastDate(700),
      updatedAt: pastDate(700),
    })
  );

  // ICE candidate exchange & scoped listing succeed for participants, fail for outsider
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_1").collection("candidates").doc("cand_1").set({
      callId: "call_1",
      senderUid: ALICE_UID,
      participantUids: [ALICE_UID, BOB_UID],
      sdpMid: "0",
      sdpMLineIndex: 0,
      sdp: "candidate:1 1 UDP 2122260223 192.168.1.2 54321 typ host",
      createdAt: pastDate(600),
    })
  );
  await assertSucceeds(
    bobDb.collection("calls").doc("call_1").collection("candidates")
      .where("participantUids", "array-contains", BOB_UID).get()
  );
  await assertFails(charlieDb.collection("calls").doc("call_1").get());

  // End call -> CALL_ENDED
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_1").update({
      status: "CALL_ENDED",
      endedAt: pastDate(400),
      updatedAt: pastDate(400),
    })
  );

  // Terminal state locking: cannot modify after CALL_ENDED
  await assertFails(
    bobDb.collection("calls").doc("call_1").update({
      status: "CONNECTED",
      updatedAt: pastDate(200),
    })
  );
});

// 6. Abuse Reports
test("Abuse reports: authenticated user can submit report; immutable after creation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate();

  await assertSucceeds(
    aliceDb.collection("reports").doc("rep_1").set({
      reporterUid: ALICE_UID,
      reportedUid: CHARLIE_UID,
      reason: "Harassment",
      details: "Unwanted spam calls",
      createdAt: ts,
    })
  );
  await assertFails(bobDb.collection("reports").doc("rep_1").get());
  await assertFails(aliceDb.collection("reports").doc("rep_1").update({ reason: "Edited" }));
});
