const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const ORG_UID = "organizer_uid_1";
const MEMBER_UID = "member_uid_2";
const REQUESTER_UID = "requester_uid_3";
const STRANGER_UID = "stranger_uid_4";

const TOUR_ID = "tour_sajek_01";
const INVITE_CODE = "TB-9X4K-M2Q7";
const ORG_MEMBER_ID = "m_org_01";
const MANUAL_MEMBER_ID = "m_manual_02";
const MANUAL_MEMBER_B_ID = "m_manual_03";

function pastDate(offsetMs = 2000) {
  return new Date(Date.now() - offsetMs);
}

async function seedTourWithOrganizerAndManualMembers() {
  const orgDb = testEnv.authenticatedContext(ORG_UID).firestore();
  const ts = pastDate(10000);
  const nowMs = Date.now() - 10000;
  const opCreate = "op_tour_create_01";
  const opManual1 = "op_manual_add_01";
  const opManual2 = "op_manual_add_02";

  // 1. Create tour atomically with organizer member, invite, audit log, and applied operation
  const createBatch = orgDb.batch();
  const tourRef = orgDb.collection("tours").doc(TOUR_ID);
  createBatch.set(tourRef, {
    name: "Sajek Valley Trip",
    destination: "Sajek",
    dateRangeLabel: "10-12 Dec",
    inviteCode: INVITE_CODE,
    organizerUid: ORG_UID,
    organizerName: "Rafi Ahmed",
    memberUids: [ORG_UID],
    uidToMemberId: { [ORG_UID]: ORG_MEMBER_ID },
    completed: false,
    membersLocked: false,
    lastOperationId: opCreate,
    createdAt: ts,
    updatedAt: ts,
  });
  createBatch.set(tourRef.collection("members").doc(ORG_MEMBER_ID), {
    uid: ORG_UID,
    name: "Rafi Ahmed",
    role: "ORGANIZER",
    status: "ACTIVE",
    joinedAtMillis: nowMs,
    joinOrder: 1,
    operationId: opCreate,
    createdAt: ts,
    updatedAt: ts,
  });
  createBatch.set(orgDb.collection("tourInvites").doc(INVITE_CODE), {
    tourId: TOUR_ID,
    organizerUid: ORG_UID,
    active: true,
    createdAt: ts,
    updatedAt: ts,
  });
  createBatch.set(tourRef.collection("auditLogs").doc(opCreate), {
    timestampMillis: nowMs,
    actorUid: ORG_UID,
    actorName: "Rafi Ahmed",
    actionType: "TOUR_CREATED",
    targetId: TOUR_ID,
    summaryBn: "Sajek Valley Trip ট্যুর তৈরি হয়েছে।",
    operationId: opCreate,
    createdAt: ts,
  });
  createBatch.set(tourRef.collection("appliedOperations").doc(opCreate), {
    operationId: opCreate,
    entityType: "TOUR",
    entityId: TOUR_ID,
    action: "CREATE_TOUR",
    actorUid: ORG_UID,
    appliedAt: ts,
  });
  await assertSucceeds(createBatch.commit());

  // 2. Add two manual offline members (uid omitted/null)
  for (const [mId, mName, order, opId] of [
    [MANUAL_MEMBER_ID, "Tanvir Hasan", 2, opManual1],
    [MANUAL_MEMBER_B_ID, "Arif Chowdhury", 3, opManual2],
  ]) {
    const manualBatch = orgDb.batch();
    manualBatch.set(tourRef.collection("members").doc(mId), {
      uid: null,
      name: mName,
      role: "MEMBER",
      status: "ACTIVE",
      joinedAtMillis: nowMs + order,
      joinOrder: order,
      operationId: opId,
      createdAt: ts,
      updatedAt: ts,
    });
    manualBatch.set(tourRef.collection("auditLogs").doc(opId), {
      timestampMillis: nowMs + order,
      actorUid: ORG_UID,
      actorName: "Rafi Ahmed",
      actionType: "MEMBER_ADDED",
      targetId: mId,
      summaryBn: `${mName} অফলাইন সদস্য হিসেবে যুক্ত হয়েছেন।`,
      operationId: opId,
      createdAt: ts,
    });
    manualBatch.set(tourRef.collection("appliedOperations").doc(opId), {
      operationId: opId,
      entityType: "MEMBER",
      entityId: mId,
      action: "ADD_MANUAL_MEMBER",
      actorUid: ORG_UID,
      appliedAt: ts,
    });
    await assertSucceeds(manualBatch.commit());
  }
}

async function submitJoinRequest(uid, name, requestId) {
  const db = testEnv.authenticatedContext(uid).firestore();
  const ts = pastDate(5000);
  const inviteSnap = await assertSucceeds(
    db.collection("tourInvites").doc(INVITE_CODE).get()
  );
  const invite = inviteSnap.data();
  await assertSucceeds(
    db
      .collection("tours")
      .doc(invite.tourId)
      .collection("joinRequests")
      .doc(requestId)
      .set({
        uid,
        name,
        email: `${uid}@example.com`,
        inviteCode: INVITE_CODE,
        organizerUid: invite.organizerUid,
        requestedAtMillis: Date.now() - 5000,
        status: "PENDING",
        createdAt: ts,
        updatedAt: ts,
      })
  );
}

async function linkApprovedJoinRequestToManualMember(
  requestId,
  requesterUid,
  targetMemberId,
  opId = "op_link_01"
) {
  const orgDb = testEnv.authenticatedContext(ORG_UID).firestore();
  const tourRef = orgDb.collection("tours").doc(TOUR_ID);
  const tourSnap = await tourRef.get();
  const tourData = tourSnap.data();
  const ts = pastDate(1000);
  const nowMs = Date.now() - 1000;

  const batch = orgDb.batch();
  batch.update(tourRef, {
    memberUids: [...tourData.memberUids, requesterUid],
    uidToMemberId: { ...tourData.uidToMemberId, [requesterUid]: targetMemberId },
    lastOperationId: opId,
    updatedAt: ts,
  });
  batch.update(tourRef.collection("members").doc(targetMemberId), {
    uid: requesterUid,
    linkedAtMillis: nowMs,
    linkedRequestId: requestId,
    operationId: opId,
    updatedAt: ts,
  });
  batch.update(tourRef.collection("joinRequests").doc(requestId), {
    status: "APPROVED",
    approvedMemberId: targetMemberId,
    resolvedByUid: ORG_UID,
    resolvedAtMillis: nowMs,
    updatedAt: ts,
  });
  batch.set(tourRef.collection("auditLogs").doc(opId), {
    timestampMillis: nowMs,
    actorUid: ORG_UID,
    actorName: "Rafi Ahmed",
    actionType: "MEMBER_LINKED",
    targetId: targetMemberId,
    summaryBn: `সদস্যের সাথে Google অ্যাকাউন্ট লিংক করা হয়েছে।`,
    beforeValue: "Unlinked Manual Member",
    afterValue: `Linked (${requesterUid})`,
    operationId: opId,
    createdAt: ts,
  });
  batch.set(tourRef.collection("appliedOperations").doc(opId), {
    operationId: opId,
    entityType: "MEMBER",
    entityId: targetMemberId,
    action: "LINK_MEMBER_UID",
    actorUid: ORG_UID,
    appliedAt: ts,
  });
  await assertSucceeds(batch.commit());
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

test("1. Unauthenticated and anonymous users cannot read or write tours", async () => {
  await seedTourWithOrganizerAndManualMembers();

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("tours").doc(TOUR_ID).get());
  await assertFails(unauthDb.collection("tours").get());

  const anonDb = testEnv
    .authenticatedContext("anon_user", {
      firebase: { sign_in_provider: "anonymous" },
    })
    .firestore();
  await assertFails(anonDb.collection("tours").doc(TOUR_ID).get());
  await assertFails(
    anonDb.collection("tours").where("memberUids", "array-contains", "anon_user").get()
  );
});

test("2 & 18. Authenticated non-member cannot read private tour or its subcollections", async () => {
  await seedTourWithOrganizerAndManualMembers();
  const strangerDb = testEnv.authenticatedContext(STRANGER_UID).firestore();
  const tourRef = strangerDb.collection("tours").doc(TOUR_ID);

  await assertFails(tourRef.get());
  await assertFails(strangerDb.collection("tours").get());
  await assertFails(
    strangerDb.collection("tours").where("memberUids", "array-contains", ORG_UID).get()
  );
  await assertFails(tourRef.collection("members").get());
  await assertFails(tourRef.collection("contributions").get());
  await assertFails(tourRef.collection("expenses").get());
  await assertFails(tourRef.collection("settlements").get());
  await assertFails(tourRef.collection("auditLogs").get());
  await assertFails(tourRef.collection("appliedOperations").get());
});

test("3 & 4 & 6. Approved member can read tour & financial subcollections, cannot modify financials or promote self", async () => {
  await seedTourWithOrganizerAndManualMembers();
  await submitJoinRequest(MEMBER_UID, "Tanvir Hasan", "req_tanvir");
  await linkApprovedJoinRequestToManualMember("req_tanvir", MEMBER_UID, MANUAL_MEMBER_ID);

  const memberDb = testEnv.authenticatedContext(MEMBER_UID).firestore();
  const tourRef = memberDb.collection("tours").doc(TOUR_ID);
  const ts = pastDate(500);

  // Positive reads (get + aligned list)
  await assertSucceeds(tourRef.get());
  await assertSucceeds(
    memberDb.collection("tours").where("memberUids", "array-contains", MEMBER_UID).get()
  );
  await assertSucceeds(tourRef.collection("members").get());
  await assertSucceeds(tourRef.collection("contributions").get());
  await assertSucceeds(tourRef.collection("expenses").get());
  await assertSucceeds(tourRef.collection("settlements").get());
  await assertSucceeds(tourRef.collection("auditLogs").get());

  // Cannot add contribution
  const contribBatch = memberDb.batch();
  contribBatch.set(tourRef.collection("contributions").doc("c_hack"), {
    memberId: MANUAL_MEMBER_ID,
    amountPaisa: 50000,
    timestampMillis: Date.now() - 500,
    note: "Self credit",
    recordedByUid: MEMBER_UID,
    recordedByName: "Tanvir",
    operationId: "op_hack_1",
    createdAt: ts,
    updatedAt: ts,
  });
  contribBatch.set(tourRef.collection("auditLogs").doc("op_hack_1"), {
    timestampMillis: Date.now() - 500,
    actorUid: MEMBER_UID,
    actorName: "Tanvir",
    actionType: "CONTRIBUTION_ADDED",
    summaryBn: "Fake log",
    operationId: "op_hack_1",
    createdAt: ts,
  });
  contribBatch.set(tourRef.collection("appliedOperations").doc("op_hack_1"), {
    operationId: "op_hack_1",
    entityType: "CONTRIBUTION",
    entityId: "c_hack",
    action: "ADD",
    actorUid: MEMBER_UID,
    appliedAt: ts,
  });
  await assertFails(contribBatch.commit());

  // Cannot promote self to ORGANIZER
  await assertFails(
    tourRef.collection("members").doc(MANUAL_MEMBER_ID).update({
      role: "ORGANIZER",
      updatedAt: ts,
    })
  );
  await assertFails(
    tourRef.update({
      organizerUid: MEMBER_UID,
      updatedAt: ts,
    })
  );
});

test("5, 11 & 12. Organizer performs authorized financials; edits/soft-deletes enforce audit log; hard deletes & log mutations fail", async () => {
  await seedTourWithOrganizerAndManualMembers();
  const orgDb = testEnv.authenticatedContext(ORG_UID).firestore();
  const tourRef = orgDb.collection("tours").doc(TOUR_ID);
  const ts = pastDate(2000);
  const nowMs = Date.now() - 2000;

  // Add contribution with audit log + appliedOperations
  const opContrib = "op_contrib_01";
  const cBatch = orgDb.batch();
  cBatch.set(tourRef.collection("contributions").doc("c_01"), {
    memberId: MANUAL_MEMBER_ID,
    amountPaisa: 200000,
    timestampMillis: nowMs,
    note: "Initial deposit",
    recordedByUid: ORG_UID,
    recordedByName: "Rafi Ahmed",
    operationId: opContrib,
    createdAt: ts,
    updatedAt: ts,
  });
  cBatch.set(tourRef.collection("auditLogs").doc(opContrib), {
    timestampMillis: nowMs,
    actorUid: ORG_UID,
    actorName: "Rafi Ahmed",
    actionType: "CONTRIBUTION_ADDED",
    targetId: "c_01",
    summaryBn: "জমা যুক্ত হয়েছে।",
    operationId: opContrib,
    createdAt: ts,
  });
  cBatch.set(tourRef.collection("appliedOperations").doc(opContrib), {
    operationId: opContrib,
    entityType: "CONTRIBUTION",
    entityId: "c_01",
    action: "ADD_CONTRIBUTION",
    actorUid: ORG_UID,
    appliedAt: ts,
  });
  await assertSucceeds(cBatch.commit());

  // Add TOUR expense
  const opExp1 = "op_exp_add_01";
  const eBatch = orgDb.batch();
  eBatch.set(tourRef.collection("expenses").doc("e_01"), {
    title: "Bus Tickets",
    expenseType: "TOUR",
    category: "TRANSPORT",
    amountPaisa: 300000,
    timestampMillis: nowMs,
    note: "Dhaka to Khagrachari",
    participantShares: [
      { memberId: ORG_MEMBER_ID, sharePaisa: 100000 },
      { memberId: MANUAL_MEMBER_ID, sharePaisa: 100000 },
      { memberId: MANUAL_MEMBER_B_ID, sharePaisa: 100000 },
    ],
    edited: false,
    deleted: false,
    createdByUid: ORG_UID,
    createdByName: "Rafi Ahmed",
    operationId: opExp1,
    createdAt: ts,
    updatedAt: ts,
  });
  eBatch.set(tourRef.collection("auditLogs").doc(opExp1), {
    timestampMillis: nowMs,
    actorUid: ORG_UID,
    actorName: "Rafi Ahmed",
    actionType: "EXPENSE_ADDED",
    targetId: "e_01",
    summaryBn: "বাস ভাড়া যোগ হয়েছে।",
    operationId: opExp1,
    createdAt: ts,
  });
  eBatch.set(tourRef.collection("appliedOperations").doc(opExp1), {
    operationId: opExp1,
    entityType: "EXPENSE",
    entityId: "e_01",
    action: "ADD_EXPENSE",
    actorUid: ORG_UID,
    appliedAt: ts,
  });
  await assertSucceeds(eBatch.commit());

  // Add PERSONAL expense for MANUAL_MEMBER_ID (100% allocated)
  const opExp2 = "op_exp_personal_01";
  const pBatch = orgDb.batch();
  pBatch.set(tourRef.collection("expenses").doc("e_02"), {
    title: "Personal Sim Card",
    expenseType: "PERSONAL",
    beneficiaryMemberId: MANUAL_MEMBER_ID,
    category: "OTHER",
    amountPaisa: 45000,
    timestampMillis: nowMs,
    note: "Bought from fund",
    participantShares: [{ memberId: MANUAL_MEMBER_ID, sharePaisa: 45000 }],
    edited: false,
    deleted: false,
    createdByUid: ORG_UID,
    createdByName: "Rafi Ahmed",
    operationId: opExp2,
    createdAt: ts,
    updatedAt: ts,
  });
  pBatch.set(tourRef.collection("auditLogs").doc(opExp2), {
    timestampMillis: nowMs,
    actorUid: ORG_UID,
    actorName: "Rafi Ahmed",
    actionType: "EXPENSE_ADDED",
    targetId: "e_02",
    summaryBn: "ব্যক্তিগত খরচ যোগ হয়েছে।",
    operationId: opExp2,
    createdAt: ts,
  });
  pBatch.set(tourRef.collection("appliedOperations").doc(opExp2), {
    operationId: opExp2,
    entityType: "EXPENSE",
    entityId: "e_02",
    action: "ADD_EXPENSE",
    actorUid: ORG_UID,
    appliedAt: ts,
  });
  await assertSucceeds(pBatch.commit());

  // Soft-delete e_01 WITH audit log succeeds
  const opDel = "op_exp_del_01";
  const delBatch = orgDb.batch();
  delBatch.update(tourRef.collection("expenses").doc("e_01"), {
    deleted: true,
    updatedAtMillis: Date.now() - 500,
    operationId: opDel,
    updatedAt: pastDate(500),
  });
  delBatch.set(tourRef.collection("auditLogs").doc(opDel), {
    timestampMillis: Date.now() - 500,
    actorUid: ORG_UID,
    actorName: "Rafi Ahmed",
    actionType: "EXPENSE_DELETED",
    targetId: "e_01",
    summaryBn: "ভুল এন্ট্রি বাতিল।",
    beforeValue: "Bus Tickets",
    afterValue: "Deleted",
    reason: "Duplicate ticket entry",
    operationId: opDel,
    createdAt: pastDate(500),
  });
  delBatch.set(tourRef.collection("appliedOperations").doc(opDel), {
    operationId: opDel,
    entityType: "EXPENSE",
    entityId: "e_01",
    action: "DELETE_EXPENSE",
    actorUid: ORG_UID,
    appliedAt: pastDate(500),
  });
  await assertSucceeds(delBatch.commit());

  // Replaying same operationId fails idempotency check
  const replayBatch = orgDb.batch();
  replayBatch.set(tourRef.collection("contributions").doc("c_replay"), {
    memberId: MANUAL_MEMBER_ID,
    amountPaisa: 10000,
    timestampMillis: nowMs,
    note: "Replay",
    recordedByUid: ORG_UID,
    recordedByName: "Rafi Ahmed",
    operationId: opContrib,
    createdAt: ts,
    updatedAt: ts,
  });
  await assertFails(replayBatch.commit());

  // Confirm settlement
  const opSettle = "op_settle_01";
  const sBatch = orgDb.batch();
  sBatch.set(tourRef.collection("settlements").doc("s_01"), {
    memberId: MANUAL_MEMBER_ID,
    direction: "REFUND_FROM_FUND",
    amountPaisa: 100000,
    settledAtMillis: Date.now() - 300,
    confirmedByUid: ORG_UID,
    confirmedByName: "Rafi Ahmed",
    note: "Bkash refund",
    operationId: opSettle,
    createdAt: pastDate(300),
    updatedAt: pastDate(300),
  });
  sBatch.set(tourRef.collection("auditLogs").doc(opSettle), {
    timestampMillis: Date.now() - 300,
    actorUid: ORG_UID,
    actorName: "Rafi Ahmed",
    actionType: "SETTLEMENT_RECORDED",
    targetId: MANUAL_MEMBER_ID,
    summaryBn: "Settlement নিশ্চিত হয়েছে।",
    operationId: opSettle,
    createdAt: pastDate(300),
  });
  sBatch.set(tourRef.collection("appliedOperations").doc(opSettle), {
    operationId: opSettle,
    entityType: "SETTLEMENT",
    entityId: "s_01",
    action: "CONFIRM_SETTLEMENT",
    actorUid: ORG_UID,
    appliedAt: pastDate(300),
  });
  await assertSucceeds(sBatch.commit());

  // 11. Audit logs cannot be modified or deleted; bypassing audit log on expense edit fails
  await assertFails(
    tourRef.collection("auditLogs").doc(opExp1).update({ summaryBn: "Tampered" })
  );
  await assertFails(tourRef.collection("auditLogs").doc(opExp1).delete());
  await assertFails(
    tourRef.collection("expenses").doc("e_02").update({
      title: "Silent edit without audit",
      edited: true,
      operationId: "op_no_audit_log",
      updatedAt: pastDate(200),
    })
  );

  // 12. Financial records, members, appliedOperations, and tours cannot be hard-deleted
  await assertFails(tourRef.collection("contributions").doc("c_01").delete());
  await assertFails(tourRef.collection("expenses").doc("e_02").delete());
  await assertFails(tourRef.collection("settlements").doc("s_01").delete());
  await assertFails(tourRef.collection("members").doc(MANUAL_MEMBER_ID).delete());
  await assertFails(tourRef.collection("appliedOperations").doc(opContrib).delete());
  await assertFails(tourRef.delete());
});

test("7 & 8. Pending Join Request does not grant tour access and requester cannot self-approve", async () => {
  await seedTourWithOrganizerAndManualMembers();
  await submitJoinRequest(REQUESTER_UID, "Mehedi Hasan", "req_mehedi");

  const reqDb = testEnv.authenticatedContext(REQUESTER_UID).firestore();
  const tourRef = reqDb.collection("tours").doc(TOUR_ID);

  // Requester can read their own join request status
  await assertSucceeds(tourRef.collection("joinRequests").doc("req_mehedi").get());
  await assertSucceeds(
    tourRef.collection("joinRequests").where("uid", "==", REQUESTER_UID).get()
  );

  // Pending request grants ZERO access to tour or financial data
  await assertFails(tourRef.get());
  await assertFails(tourRef.collection("members").get());
  await assertFails(tourRef.collection("expenses").get());
  await assertFails(tourRef.collection("contributions").get());
  await assertFails(tourRef.collection("settlements").get());
  await assertFails(tourRef.collection("auditLogs").get());

  // Requester cannot approve their own Join Request or add themselves to memberUids
  await assertFails(
    tourRef.collection("joinRequests").doc("req_mehedi").update({
      status: "APPROVED",
      approvedMemberId: MANUAL_MEMBER_ID,
      resolvedByUid: REQUESTER_UID,
      resolvedAtMillis: Date.now() - 500,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    tourRef.update({
      memberUids: [ORG_UID, REQUESTER_UID],
      updatedAt: pastDate(500),
    })
  );
});

test("9 & 10. Invite collection listing is denied; exact get returns minimal non-sensitive lookup and blocks unauthorized modification", async () => {
  await seedTourWithOrganizerAndManualMembers();
  const strangerDb = testEnv.authenticatedContext(STRANGER_UID).firestore();

  // Collection listing strictly denied
  await assertFails(strangerDb.collection("tourInvites").get());

  // Exact lookup returns only tourId, organizerUid, active, createdAt, updatedAt
  const snap = await assertSucceeds(
    strangerDb.collection("tourInvites").doc(INVITE_CODE).get()
  );
  const data = snap.data();
  assert.equal(data.tourId, TOUR_ID);
  assert.equal(data.active, true);
  assert.equal(data.members, undefined);
  assert.equal(data.expenses, undefined);
  assert.equal(data.name, undefined);

  // Non-organizer cannot create or deactivate invite mappings
  await assertFails(
    strangerDb.collection("tourInvites").doc(INVITE_CODE).update({
      active: false,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    strangerDb.collection("tourInvites").doc("TB-FAKE-9999").set({
      tourId: TOUR_ID,
      organizerUid: STRANGER_UID,
      active: true,
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
});

test("13 & 14. Invalid amountPaisa, invalid expenseType, future timestamps, and Personal Expense without beneficiary fail", async () => {
  await seedTourWithOrganizerAndManualMembers();
  const orgDb = testEnv.authenticatedContext(ORG_UID).firestore();
  const tourRef = orgDb.collection("tours").doc(TOUR_ID);
  const ts = pastDate(1000);
  const nowMs = Date.now() - 1000;

  async function tryExpense(expId, opId, payload) {
    const b = orgDb.batch();
    b.set(tourRef.collection("expenses").doc(expId), payload);
    b.set(tourRef.collection("auditLogs").doc(opId), {
      timestampMillis: nowMs,
      actorUid: ORG_UID,
      actorName: "Rafi Ahmed",
      actionType: "EXPENSE_ADDED",
      targetId: expId,
      summaryBn: "Test expense",
      operationId: opId,
      createdAt: ts,
    });
    b.set(tourRef.collection("appliedOperations").doc(opId), {
      operationId: opId,
      entityType: "EXPENSE",
      entityId: expId,
      action: "ADD_EXPENSE",
      actorUid: ORG_UID,
      appliedAt: ts,
    });
    return b.commit();
  }

  // Zero amountPaisa
  await assertFails(
    tryExpense("e_zero", "op_zero", {
      title: "Zero",
      expenseType: "TOUR",
      category: "FOOD",
      amountPaisa: 0,
      timestampMillis: nowMs,
      note: "",
      participantShares: [{ memberId: ORG_MEMBER_ID, sharePaisa: 100 }],
      edited: false,
      deleted: false,
      createdByUid: ORG_UID,
      createdByName: "Rafi Ahmed",
      operationId: "op_zero",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Negative amountPaisa
  await assertFails(
    tryExpense("e_neg", "op_neg", {
      title: "Neg",
      expenseType: "TOUR",
      category: "FOOD",
      amountPaisa: -500,
      timestampMillis: nowMs,
      note: "",
      participantShares: [{ memberId: ORG_MEMBER_ID, sharePaisa: 100 }],
      edited: false,
      deleted: false,
      createdByUid: ORG_UID,
      createdByName: "Rafi Ahmed",
      operationId: "op_neg",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Invalid expenseType
  await assertFails(
    tryExpense("e_type", "op_type", {
      title: "Bad Type",
      expenseType: "SHARED_CUSTOM",
      category: "FOOD",
      amountPaisa: 5000,
      timestampMillis: nowMs,
      note: "",
      participantShares: [{ memberId: ORG_MEMBER_ID, sharePaisa: 5000 }],
      edited: false,
      deleted: false,
      createdByUid: ORG_UID,
      createdByName: "Rafi Ahmed",
      operationId: "op_type",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // PERSONAL expense missing beneficiaryMemberId
  await assertFails(
    tryExpense("e_noben", "op_noben", {
      title: "Personal missing beneficiary",
      expenseType: "PERSONAL",
      category: "OTHER",
      amountPaisa: 5000,
      timestampMillis: nowMs,
      note: "",
      participantShares: [{ memberId: MANUAL_MEMBER_ID, sharePaisa: 5000 }],
      edited: false,
      deleted: false,
      createdByUid: ORG_UID,
      createdByName: "Rafi Ahmed",
      operationId: "op_noben",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Future client-spoofed timestamp fails <= request.time check
  await assertFails(
    tryExpense("e_future", "op_future", {
      title: "Future timestamp",
      expenseType: "TOUR",
      category: "FOOD",
      amountPaisa: 5000,
      timestampMillis: nowMs,
      note: "",
      participantShares: [{ memberId: ORG_MEMBER_ID, sharePaisa: 5000 }],
      edited: false,
      deleted: false,
      createdByUid: ORG_UID,
      createdByName: "Rafi Ahmed",
      operationId: "op_future",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: ts,
    })
  );
});

test("15, 16 & 17. Account linking requires Organizer approval & pending request, blocks hijacking linked member, and blocks duplicate UID linking", async () => {
  await seedTourWithOrganizerAndManualMembers();
  await submitJoinRequest(REQUESTER_UID, "Tanvir Hasan", "req_req_1");

  const reqDb = testEnv.authenticatedContext(REQUESTER_UID).firestore();
  const strangerDb = testEnv.authenticatedContext(STRANGER_UID).firestore();
  const orgDb = testEnv.authenticatedContext(ORG_UID).firestore();
  const tourRef = orgDb.collection("tours").doc(TOUR_ID);

  // 15a. Requester cannot link themselves to an unlinked manual member without Organizer approval
  await assertFails(
    reqDb
      .collection("tours")
      .doc(TOUR_ID)
      .collection("members")
      .doc(MANUAL_MEMBER_ID)
      .update({
        uid: REQUESTER_UID,
        linkedAtMillis: Date.now() - 500,
        linkedRequestId: "req_req_1",
        operationId: "op_self_link",
        updatedAt: pastDate(500),
      })
  );

  // 15b. Even Organizer cannot link an arbitrary UID without a matching PENDING JoinRequest
  await assertFails(
    linkApprovedJoinRequestToManualMember(
      "req_nonexistent",
      STRANGER_UID,
      MANUAL_MEMBER_ID,
      "op_bad_link"
    )
  );

  // Valid organizer-approved linking succeeds
  await linkApprovedJoinRequestToManualMember(
    "req_req_1",
    REQUESTER_UID,
    MANUAL_MEMBER_ID,
    "op_valid_link"
  );

  // 16. Already-linked member cannot be claimed/overwritten by another UID (stranger submits request)
  await submitJoinRequest(STRANGER_UID, "Stranger", "req_stranger_1");
  await assertFails(
    linkApprovedJoinRequestToManualMember(
      "req_stranger_1",
      STRANGER_UID,
      MANUAL_MEMBER_ID,
      "op_hijack_link"
    )
  );

  // 17. Duplicate account linking: already-linked REQUESTER_UID cannot be linked to a second manual member in the same tour
  await assertFails(
    strangerDb
      .collection("tours")
      .doc(TOUR_ID)
      .collection("joinRequests")
      .doc("req_dup_check")
      .set({
        uid: REQUESTER_UID, // also blocked by uid != request.auth.uid
        name: "Impersonation",
        inviteCode: INVITE_CODE,
        organizerUid: ORG_UID,
        requestedAtMillis: Date.now() - 500,
        status: "PENDING",
        createdAt: pastDate(500),
        updatedAt: pastDate(500),
      })
  );

  // Even if Organizer attempts to link REQUESTER_UID to MANUAL_MEMBER_B_ID, rules reject because REQUESTER_UID is already in memberUids & uidToMemberId
  const ts = pastDate(500);
  const dupBatch = orgDb.batch();
  dupBatch.update(tourRef, {
    memberUids: [ORG_UID, REQUESTER_UID, REQUESTER_UID],
    uidToMemberId: {
      [ORG_UID]: ORG_MEMBER_ID,
      [REQUESTER_UID]: MANUAL_MEMBER_B_ID,
    },
    lastOperationId: "op_dup_link",
    updatedAt: ts,
  });
  dupBatch.update(tourRef.collection("members").doc(MANUAL_MEMBER_B_ID), {
    uid: REQUESTER_UID,
    linkedAtMillis: Date.now() - 500,
    linkedRequestId: "req_req_1",
    operationId: "op_dup_link",
    updatedAt: ts,
  });
  await assertFails(dupBatch.commit());
});

test("19. Manual member rejects empty-string uid, deactivated invite blocks requests, and edits/deactivation/lock preserve invariants", async () => {
  await seedTourWithOrganizerAndManualMembers();
  const orgDb = testEnv.authenticatedContext(ORG_UID).firestore();
  const strangerDb = testEnv.authenticatedContext(STRANGER_UID).firestore();
  const tourRef = orgDb.collection("tours").doc(TOUR_ID);
  const ts = pastDate(1000);
  const nowMs = Date.now() - 1000;

  // Empty string uid on manual member must be rejected
  const emptyUidBatch = orgDb.batch();
  emptyUidBatch.set(tourRef.collection("members").doc("m_bad_uid"), {
    uid: "",
    name: "Bad UID",
    role: "MEMBER",
    status: "ACTIVE",
    joinedAtMillis: nowMs,
    joinOrder: 4,
    operationId: "op_bad_uid",
    createdAt: ts,
    updatedAt: ts,
  });
  emptyUidBatch.set(tourRef.collection("auditLogs").doc("op_bad_uid"), {
    timestampMillis: nowMs,
    actorUid: ORG_UID,
    actorName: "Rafi Ahmed",
    actionType: "MEMBER_ADDED",
    targetId: "m_bad_uid",
    summaryBn: "Bad UID test",
    operationId: "op_bad_uid",
    createdAt: ts,
  });
  emptyUidBatch.set(tourRef.collection("appliedOperations").doc("op_bad_uid"), {
    operationId: "op_bad_uid",
    entityType: "MEMBER",
    entityId: "m_bad_uid",
    action: "ADD_MANUAL_MEMBER",
    actorUid: ORG_UID,
    appliedAt: ts,
  });
  await assertFails(emptyUidBatch.commit());

  // Organizer deactivates invite code -> new JoinRequest is rejected
  await assertSucceeds(
    orgDb.collection("tourInvites").doc(INVITE_CODE).update({
      active: false,
      updatedAt: ts,
    })
  );
  await assertFails(
    strangerDb
      .collection("tours")
      .doc(TOUR_ID)
      .collection("joinRequests")
      .doc("req_inactive_invite")
      .set({
        uid: STRANGER_UID,
        name: "Stranger",
        inviteCode: INVITE_CODE,
        organizerUid: ORG_UID,
        requestedAtMillis: nowMs,
        status: "PENDING",
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Organizer toggles membersLocked with atomic audit log
  const lockBatch = orgDb.batch();
  lockBatch.update(tourRef, {
    membersLocked: true,
    lastOperationId: "op_lock_01",
    updatedAt: ts,
  });
  lockBatch.set(tourRef.collection("auditLogs").doc("op_lock_01"), {
    timestampMillis: nowMs,
    actorUid: ORG_UID,
    actorName: "Rafi Ahmed",
    actionType: "MEMBERS_LOCKED",
    summaryBn: "সদস্য তালিকা লক করা হয়েছে।",
    operationId: "op_lock_01",
    createdAt: ts,
  });
  lockBatch.set(tourRef.collection("appliedOperations").doc("op_lock_01"), {
    operationId: "op_lock_01",
    entityType: "TOUR",
    entityId: TOUR_ID,
    action: "LOCK_MEMBERS",
    actorUid: ORG_UID,
    appliedAt: ts,
  });
  await assertSucceeds(lockBatch.commit());

  // Organizer cannot deactivate themselves (ORGANIZER role)
  const deactOrgBatch = orgDb.batch();
  deactOrgBatch.update(tourRef.collection("members").doc(ORG_MEMBER_ID), {
    status: "INACTIVE",
    deactivatedAtMillis: nowMs + 100,
    operationId: "op_deact_org",
    updatedAt: ts,
  });
  deactOrgBatch.set(tourRef.collection("auditLogs").doc("op_deact_org"), {
    timestampMillis: nowMs,
    actorUid: ORG_UID,
    actorName: "Rafi Ahmed",
    actionType: "MEMBER_DEACTIVATED",
    targetId: ORG_MEMBER_ID,
    summaryBn: "Self deactivate",
    operationId: "op_deact_org",
    createdAt: ts,
  });
  deactOrgBatch.set(tourRef.collection("appliedOperations").doc("op_deact_org"), {
    operationId: "op_deact_org",
    entityType: "MEMBER",
    entityId: ORG_MEMBER_ID,
    action: "DEACTIVATE_MEMBER",
    actorUid: ORG_UID,
    appliedAt: ts,
  });
  await assertFails(deactOrgBatch.commit());

  // Organizer CAN deactivate a regular member with audit log
  const deactMemberBatch = orgDb.batch();
  deactMemberBatch.update(tourRef.collection("members").doc(MANUAL_MEMBER_ID), {
    status: "INACTIVE",
    deactivatedAtMillis: nowMs + 100,
    operationId: "op_deact_m2",
    updatedAt: ts,
  });
  deactMemberBatch.set(tourRef.collection("auditLogs").doc("op_deact_m2"), {
    timestampMillis: nowMs,
    actorUid: ORG_UID,
    actorName: "Rafi Ahmed",
    actionType: "MEMBER_DEACTIVATED",
    targetId: MANUAL_MEMBER_ID,
    summaryBn: "Tanvir Hasan Inactive হয়েছে।",
    operationId: "op_deact_m2",
    createdAt: ts,
  });
  deactMemberBatch.set(tourRef.collection("appliedOperations").doc("op_deact_m2"), {
    operationId: "op_deact_m2",
    entityType: "MEMBER",
    entityId: MANUAL_MEMBER_ID,
    action: "DEACTIVATE_MEMBER",
    actorUid: ORG_UID,
    appliedAt: ts,
  });
  await assertSucceeds(deactMemberBatch.commit());
});
