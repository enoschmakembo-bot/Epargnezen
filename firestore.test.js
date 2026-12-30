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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauth.collection(`users/${ALICE_UID}/transactions`).get());
  await assertFails(
    unauth.doc(`users/${ALICE_UID}/transactions/tx1`).set({
      userId: ALICE_UID,
      title: "Hack",
      amount: 10,
      type: "EXPENSE",
      categoryId: "groceries",
      dateMillis: Date.now(),
      roundUpAmount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Cross-user access is strictly denied", async () => {
  const now = new Date(Date.now() - 2000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc(`users/${BOB_UID}/transactions/bob_tx`).set({
      userId: BOB_UID,
      title: "Bob private expense",
      amount: 42.5,
      type: "EXPENSE",
      categoryId: "dining",
      dateMillis: Date.now(),
      roundUpAmount: 0.5,
      createdAt: now,
      updatedAt: now,
    });
  });

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(alice.doc(`users/${BOB_UID}/transactions/bob_tx`).get());
  await assertFails(alice.collection(`users/${BOB_UID}/transactions`).get());
  await assertFails(
    alice.doc(`users/${BOB_UID}/transactions/bob_tx`).update({
      title: "Tampered",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Owner can create, list, partially update, and delete transactions with valid payload", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);
  const col = alice.collection(`users/${ALICE_UID}/transactions`);

  await assertSucceeds(col.get()); // Empty subcollection list succeeds
  await assertSucceeds(
    col.doc("tx_1").set({
      userId: ALICE_UID,
      title: "Courses Biocoop",
      amount: 54.35,
      type: "EXPENSE",
      categoryId: "groceries",
      note: "Bio",
      dateMillis: Date.now(),
      roundUpAmount: 0.65,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update preserving createdAt
  await assertSucceeds(
    col.doc("tx_1").update({
      title: "Courses Bio",
      amount: 56.2,
      roundUpAmount: 0.8,
      updatedAt: updated,
    })
  );

  // Reject ghost field / @DocumentId field on create
  await assertFails(
    col.doc("tx_ghost").set({
      id: "tx_ghost",
      userId: ALICE_UID,
      title: "Bad",
      amount: 10,
      type: "EXPENSE",
      categoryId: "groceries",
      dateMillis: Date.now(),
      roundUpAmount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject future timestamp
  await assertFails(
    col.doc("tx_future").set({
      userId: ALICE_UID,
      title: "Future",
      amount: 10,
      type: "EXPENSE",
      categoryId: "groceries",
      dateMillis: Date.now(),
      roundUpAmount: 0,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    col.doc("tx_1").update({
      createdAt: updated,
      updatedAt: updated,
    })
  );

  // Reject negative amount
  await assertFails(
    col.doc("tx_1").update({
      amount: -5,
      updatedAt: updated,
    })
  );

  await assertSucceeds(col.doc("tx_1").delete());
});

test("Budgets, vault entries, savings goals, and coach tips validate schemas strictly", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Budget
  await assertSucceeds(
    alice.doc(`users/${ALICE_UID}/budgets/groceries`).set({
      userId: ALICE_UID,
      categoryId: "groceries",
      monthlyLimit: 420,
      alertThresholdPercent: 80,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    alice.doc(`users/${ALICE_UID}/budgets/dining`).set({
      userId: ALICE_UID,
      categoryId: "wrong_id",
      monthlyLimit: 180,
      alertThresholdPercent: 80,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Vault entry (no update allowed)
  await assertSucceeds(
    alice.doc(`users/${ALICE_UID}/vault_entries/v1`).set({
      userId: ALICE_UID,
      amount: 0.65,
      source: "ROUND_UP",
      relatedTransactionId: "tx_1",
      description: "Arrondi sur Courses",
      dateMillis: Date.now(),
      createdAt: now,
    })
  );
  await assertFails(
    alice.doc(`users/${ALICE_UID}/vault_entries/v1`).update({ amount: 999 })
  );

  // Savings goal
  await assertSucceeds(
    alice.doc(`users/${ALICE_UID}/savings_goals/g1`).set({
      userId: ALICE_UID,
      title: "Voyage Lisbonne",
      targetAmount: 1200,
      savedAmount: 300,
      iconKey: "flight",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    alice.doc(`users/${ALICE_UID}/savings_goals/g1`).update({
      savedAmount: 450,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Coach tip
  await assertSucceeds(
    alice.doc(`users/${ALICE_UID}/coach_tips/tip1`).set({
      userId: ALICE_UID,
      weekLabel: "Sem. 52",
      title: "Optimiser les restaurants",
      summary: "Réduisez deux sorties par mois.",
      potentialMonthlySavings: 60,
      categoryId: "dining",
      createdAt: now,
    })
  );
});
