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
const CHARLIE_UID = "charlie_789";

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

const pastDate = (ms = 5000) => new Date(Date.now() - ms);

test("Unauthenticated users cannot read or write any Wasl collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("directory").where("discoverable", "==", true).get());
  await assertFails(unauth.collection("chats").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(unauth.collection("statuses").where("visible", "==", true).get());
});

test("User profile isolates PII strictly to owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "سارة أحمد",
      handle: "sara_wasl",
      bio: "متاحة على وصل",
      email: "sara@example.com",
      photoUrl: "https://example.com/sara.png",
      online: true,
      showLastSeen: true,
      showReadReceipts: true,
      defaultDisappearHours: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      bio: "hacked",
      updatedAt: pastDate(1000),
    })
  );
});

test("User profile rejects future timestamps and ghost fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const future = new Date(Date.now() + 60000);

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "سارة",
      handle: "sara_1",
      bio: "",
      online: true,
      showLastSeen: true,
      showReadReceipts: true,
      defaultDisappearHours: 0,
      createdAt: future,
      updatedAt: future,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "سارة",
      handle: "sara_1",
      bio: "",
      isAdmin: true,
      online: true,
      showLastSeen: true,
      showReadReceipts: true,
      defaultDisappearHours: 0,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("Directory blocks listing while allowing owner write, exact get, handles lookup, and private contacts", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(8000);

  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "سارة أحمد",
      handle: "sara_wasl",
      bio: "مرحباً في وصل",
      online: true,
      discoverable: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Listing all users in directory is strictly denied (even with discoverable == true)
  await assertFails(
    bobDb.collection("directory").where("discoverable", "==", true).get()
  );
  await assertFails(bobDb.collection("directory").get());

  // Exact single-user get by known UID succeeds
  await assertSucceeds(bobDb.collection("directory").doc(ALICE_UID).get());

  // Bob cannot overwrite Alice's directory entry
  await assertFails(
    bobDb.collection("directory").doc(ALICE_UID).update({
      displayName: "Spoof",
      updatedAt: pastDate(1000),
    })
  );

  // Exact handle claim lookup works, but listing handles is denied
  await assertSucceeds(
    aliceDb.collection("handles").doc("sara_wasl").set({
      userId: ALICE_UID,
      handle: "sara_wasl",
      createdAt: ts,
    })
  );
  await assertSucceeds(bobDb.collection("handles").doc("sara_wasl").get());
  await assertFails(bobDb.collection("handles").get());
  await assertFails(
    bobDb.collection("handles").doc("sara_wasl").update({
      userId: ALICE_UID,
      handle: "hijack",
      createdAt: ts,
    })
  );

  // Private contacts are strictly owner-only
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("contacts").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "سارة أحمد",
      handle: "sara_wasl",
      bio: "مرحباً في وصل",
      photoUrl: "",
      createdAt: ts,
    })
  );
  await assertSucceeds(bobDb.collection("users").doc(BOB_UID).collection("contacts").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("contacts").get());
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).collection("contacts").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Self",
      handle: "bob_1",
      bio: "",
      createdAt: ts,
    })
  );
});

test("Chat threads enforce membership and aligned queries", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(9000);

  await assertSucceeds(
    aliceDb.collection("chats").doc("chat_ab").set({
      title: "خالد و سارة",
      chatType: "DIRECT",
      memberUids: [ALICE_UID, BOB_UID],
      peerName: "خالد",
      createdBy: ALICE_UID,
      lastMessageText: "مرحباً!",
      lastMessageSenderId: ALICE_UID,
      disappearHours: 24,
      accentIndex: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Member queries succeed
  await assertSucceeds(
    aliceDb.collection("chats").where("memberUids", "array-contains", ALICE_UID).get()
  );
  await assertSucceeds(
    bobDb.collection("chats").where("memberUids", "array-contains", BOB_UID).get()
  );
  // Unfiltered chat list fails
  await assertFails(aliceDb.collection("chats").get());
  // Non-member cannot read or update chat
  await assertFails(charlieDb.collection("chats").doc("chat_ab").get());
  await assertFails(
    charlieDb.collection("chats").doc("chat_ab").update({
      lastMessageText: "Intrusion",
      lastMessageSenderId: CHARLIE_UID,
      updatedAt: pastDate(1000),
    })
  );
  // Member can update last message preview and pin
  await assertSucceeds(
    bobDb.collection("chats").doc("chat_ab").update({
      lastMessageText: "أهلاً بك!",
      lastMessageSenderId: BOB_UID,
      pinnedMessageId: "msg_1",
      pinnedMessageText: "أهلاً بك!",
      updatedAt: pastDate(1000),
    })
  );
  // Reject immutable createdBy / createdAt tamper
  await assertFails(
    bobDb.collection("chats").doc("chat_ab").update({
      createdBy: BOB_UID,
      updatedAt: pastDate(1000),
    })
  );
});

test("Messages enforce denormalized memberUids, sender edits, and reactions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(8000);

  await assertSucceeds(
    aliceDb.collection("chats").doc("chat_1").collection("messages").doc("msg_1").set({
      chatId: "chat_1",
      senderId: ALICE_UID,
      senderName: "سارة",
      memberUids: [ALICE_UID, BOB_UID],
      messageType: "POLL",
      text: "موعد اللقاء؟",
      pollOptions: ["6 مساءً", "8 مساءً"],
      pollVotes: {},
      reactions: {},
      pinned: false,
      edited: false,
      deleted: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Aligned query succeeds (no composite index required)
  await assertSucceeds(
    bobDb
      .collection("chats")
      .doc("chat_1")
      .collection("messages")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Non-member list query denied
  await assertFails(
    charlieDb
      .collection("chats")
      .doc("chat_1")
      .collection("messages")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Non-member denied
  await assertFails(charlieDb.collection("chats").doc("chat_1").collection("messages").doc("msg_1").get());

  // Bob can react & vote on poll
  await assertSucceeds(
    bobDb.collection("chats").doc("chat_1").collection("messages").doc("msg_1").update({
      reactions: { [BOB_UID]: "❤️" },
      pollVotes: { [BOB_UID]: "1" },
      updatedAt: pastDate(1000),
    })
  );

  // Bob CANNOT edit Alice's text
  await assertFails(
    bobDb.collection("chats").doc("chat_1").collection("messages").doc("msg_1").update({
      text: "Tampered text",
      edited: true,
      updatedAt: pastDate(1000),
    })
  );

  // Alice CAN edit her own message
  await assertSucceeds(
    aliceDb.collection("chats").doc("chat_1").collection("messages").doc("msg_1").update({
      text: "موعد اللقاء اليوم؟",
      edited: true,
      updatedAt: pastDate(500),
    })
  );
});

test("Private chatPrefs and calls are strictly owner-scoped", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chatPrefs").doc("chat_1").set({
      pinned: true,
      muted: false,
      archived: false,
      unread: false,
      updatedAt: ts,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("chatPrefs").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("chatPrefs").get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("calls").doc("call_1").set({
      peerId: BOB_UID,
      peerName: "خالد",
      callType: "VIDEO",
      direction: "OUTGOING",
      durationSec: 185,
      createdAt: ts,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("calls").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("calls").get());
});

test("Statuses allow visible query, likes by members, and author-only edits", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(6000);

  await assertSucceeds(
    aliceDb.collection("statuses").doc("status_1").set({
      authorId: ALICE_UID,
      authorName: "سارة",
      caption: "يوم جميل على وصل ✨",
      paletteIndex: 2,
      visible: true,
      likedBy: [],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(bobDb.collection("statuses").where("visible", "==", true).get());
  await assertFails(bobDb.collection("statuses").get());

  await assertSucceeds(
    bobDb.collection("statuses").doc("status_1").update({
      likedBy: [BOB_UID],
      updatedAt: pastDate(1000),
    })
  );

  await assertFails(
    bobDb.collection("statuses").doc("status_1").update({
      caption: "Modified by Bob",
      updatedAt: pastDate(1000),
    })
  );
});

test("First-time get() on non-existent own directory doc and chat doc succeeds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Owner checking missing directory doc succeeds (returns exists=false), other user fails
  await assertSucceeds(aliceDb.collection("directory").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("directory").doc(ALICE_UID).get());

  // Checking non-existent self/direct chat before creation succeeds
  await assertSucceeds(aliceDb.collection("chats").doc(`self_${ALICE_UID}`).get());
  await assertSucceeds(aliceDb.collection("chats").doc("dm_new_pair").get());

  // Creating self-chat, welcome message, pinning, and chatPrefs matches ensureSelfNotesChat()
  const ts = pastDate(2000);
  await assertSucceeds(
    aliceDb.collection("chats").doc(`self_${ALICE_UID}`).set({
      title: "ملاحظاتي المحفوظة",
      chatType: "SELF",
      memberUids: [ALICE_UID],
      peerName: "سارة",
      createdBy: ALICE_UID,
      lastMessageText: "مرحباً بك في وصل!",
      lastMessageSenderId: ALICE_UID,
      disappearHours: 0,
      accentIndex: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb
      .collection("chats")
      .doc(`self_${ALICE_UID}`)
      .collection("messages")
      .doc("welcome_1")
      .set({
        chatId: `self_${ALICE_UID}`,
        senderId: ALICE_UID,
        senderName: "وصل",
        memberUids: [ALICE_UID],
        messageType: "TEXT",
        text: "أهلاً بك في مساحتك الخاصة!",
        pinned: true,
        edited: false,
        deleted: false,
        createdAt: ts,
        updatedAt: ts,
      })
  );
  await assertSucceeds(
    aliceDb.collection("chats").doc(`self_${ALICE_UID}`).update({
      pinnedMessageId: "welcome_1",
      pinnedMessageText: "أهلاً بك في مساحتك الخاصة!",
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("chatPrefs")
      .doc(`self_${ALICE_UID}`)
      .set({
        pinned: true,
        muted: false,
        archived: false,
        unread: false,
        updatedAt: pastDate(500),
      })
  );
});

test("PDF messages and immutable fileChunks enforce member isolation and bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(3000);

  const msgRef = aliceDb.collection("chats").doc("chat_pdf").collection("messages").doc("pdf_1");
  const chunkRef = msgRef.collection("fileChunks").doc("0");

  await assertSucceeds(
    chunkRef.set({
      chatId: "chat_pdf",
      messageId: "pdf_1",
      senderId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      chunkIndex: 0,
      dataBase64: "JVBERi0xLjQK",
      createdAt: ts,
    })
  );

  await assertSucceeds(
    msgRef.set({
      chatId: "chat_pdf",
      senderId: ALICE_UID,
      senderName: "سارة",
      memberUids: [ALICE_UID, BOB_UID],
      messageType: "PDF",
      text: "report.pdf",
      fileName: "report.pdf",
      fileSizeBytes: 12000,
      fileChunkCount: 1,
      localFilePath: "",
      pinned: false,
      edited: false,
      deleted: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Member can list and get chunks (no composite index required)
  await assertSucceeds(
    bobDb
      .collection("chats")
      .doc("chat_pdf")
      .collection("messages")
      .doc("pdf_1")
      .collection("fileChunks")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Non-member cannot read chunk
  await assertFails(
    charlieDb
      .collection("chats")
      .doc("chat_pdf")
      .collection("messages")
      .doc("pdf_1")
      .collection("fileChunks")
      .doc("0")
      .get()
  );

  // Chunks are immutable (update denied)
  await assertFails(
    chunkRef.update({
      dataBase64: "AAAA",
    })
  );

  // Invalid chunkIndex denied
  await assertFails(
    msgRef.collection("fileChunks").doc("7").set({
      chatId: "chat_pdf",
      messageId: "pdf_1",
      senderId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      chunkIndex: 7,
      dataBase64: "JVBERi0xLjQK",
      createdAt: ts,
    })
  );
});

test("Voice note messages upload chunks and allow receiver download", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(3000);

  const msgRef = aliceDb.collection("chats").doc("chat_voice").collection("messages").doc("voice_1");
  await assertSucceeds(
    msgRef.collection("fileChunks").doc("0").set({
      chatId: "chat_voice",
      messageId: "voice_1",
      senderId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      chunkIndex: 0,
      dataBase64: "AAAAIGZ0eXBNNEE=",
      createdAt: ts,
    })
  );

  await assertSucceeds(
    msgRef.set({
      chatId: "chat_voice",
      senderId: ALICE_UID,
      senderName: "سارة",
      memberUids: [ALICE_UID, BOB_UID],
      messageType: "VOICE",
      text: "رسالة صوتية",
      voiceDurationSec: 5,
      localAudioPath: "/cache/voice_1.m4a",
      fileName: "voice_5s.m4a",
      fileSizeBytes: 24000,
      fileChunkCount: 1,
      pinned: false,
      edited: false,
      deleted: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    bobDb
      .collection("chats")
      .doc("chat_voice")
      .collection("messages")
      .doc("voice_1")
      .collection("fileChunks")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  await assertFails(
    charlieDb
      .collection("chats")
      .doc("chat_voice")
      .collection("messages")
      .doc("voice_1")
      .collection("fileChunks")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );
});

test("LiveCalls enforce strict caller/callee isolation and signaling updates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(2000);

  const callRef = aliceDb.collection("liveCalls").doc("call_ab_1");
  await assertSucceeds(
    callRef.set({
      callId: "call_ab_1",
      callerId: ALICE_UID,
      callerName: "سارة",
      callerPhotoUrl: "",
      calleeId: BOB_UID,
      calleeName: "خالد",
      calleePhotoUrl: "",
      memberUids: [ALICE_UID, BOB_UID],
      callType: "AUDIO",
      status: "RINGING",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Callee sees incoming call via single-field array-contains query
  await assertSucceeds(
    bobDb.collection("liveCalls").where("memberUids", "array-contains", BOB_UID).get()
  );

  // Third party cannot read or query the call
  await assertFails(charlieDb.collection("liveCalls").doc("call_ab_1").get());
  await assertFails(
    charlieDb.collection("liveCalls").where("memberUids", "array-contains", BOB_UID).get()
  );

  // Caller writes offer SDP
  await assertSucceeds(
    callRef.update({
      offerSdp: "v=0\r\no=- 123 2 IN IP4 127.0.0.1\r\n",
      updatedAt: pastDate(1000),
    })
  );

  // Callee accepts and writes answer SDP
  await assertSucceeds(
    bobDb.collection("liveCalls").doc("call_ab_1").update({
      status: "ACCEPTED",
      answerSdp: "v=0\r\no=- 456 2 IN IP4 127.0.0.1\r\n",
      updatedAt: pastDate(500),
    })
  );

  // Third party cannot tamper with call
  await assertFails(
    charlieDb.collection("liveCalls").doc("call_ab_1").update({
      status: "ENDED",
      updatedAt: pastDate(200),
    })
  );

  // ICE candidates strictly member-scoped and immutable
  const candRef = callRef.collection("candidates").doc("cand_1");
  await assertSucceeds(
    candRef.set({
      callId: "call_ab_1",
      senderId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      sdpMid: "0",
      sdpMLineIndex: 0,
      sdp: "candidate:1 1 UDP 2122252543 192.168.1.10 54321 typ host",
      createdAt: ts,
    })
  );

  await assertSucceeds(
    bobDb
      .collection("liveCalls")
      .doc("call_ab_1")
      .collection("candidates")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  await assertFails(candRef.update({ sdp: "tampered" }));
  await assertFails(
    charlieDb
      .collection("liveCalls")
      .doc("call_ab_1")
      .collection("candidates")
      .doc("cand_1")
      .get()
  );
});
