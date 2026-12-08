// Firestore security-rules tests. Run:  npm run test:emulator   (from firebase/tests)
import { readFileSync } from "node:fs";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import {
  doc, getDoc, setDoc, updateDoc, deleteDoc, serverTimestamp, Timestamp,
  collectionGroup, query, where, getDocs, collection, increment,
} from "firebase/firestore";

const WS = "ws1";
const OTHER_WS = "ws2";
let env;

const ADMIN = "adminUid", MEMBER = "memberUid", VIEWER = "viewerUid", STRANGER = "strangerUid";

const memberPerms = {
  createLists: true, editLists: false, addItems: true, editItems: false,
  deleteItems: false, updateStatus: true, manageBranches: false, viewActivity: false,
};
const viewerPerms = Object.fromEntries(Object.keys(memberPerms).map((k) => [k, false]));

const db = (uid) => (uid ? env.authenticatedContext(uid, { email: `${uid}@x.com` }) : env.unauthenticatedContext()).firestore();

function newList(uid, extra = {}) {
  return {
    title: "مشتريات الغد", description: "", notes: "", createdBy: uid, createdAt: serverTimestamp(),
    requiredDate: Timestamp.fromDate(new Date("2026-12-09")), status: "open", archived: false,
    branchIds: ["b1"], updatedBy: uid, updatedAt: serverTimestamp(), version: 1, workspaceId: WS, ...extra,
  };
}
function newItem(uid, extra = {}) {
  return {
    name: "ماء معدني", description: "", quantity: 20, unit: "حبة", branchId: "b1", notes: "",
    priority: "normal", status: "not_ordered", receivedQuantity: 0, remainingQuantity: 20,
    createdBy: uid, createdAt: serverTimestamp(), updatedBy: uid, updatedAt: serverTimestamp(),
    version: 1, workspaceId: WS, listId: "L1", listArchived: false, ...extra,
  };
}

before(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-jeeb",
    firestore: { rules: readFileSync(new URL("../firestore.rules", import.meta.url), "utf8") },
  });
});
after(async () => env?.cleanup());

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const f = ctx.firestore();
    const ts = Timestamp.now();
    await setDoc(doc(f, `workspaces/${WS}`), { name: "محل المواد الغذائية", ownerUid: ADMIN, createdAt: ts });
    await setDoc(doc(f, `workspaces/${OTHER_WS}`), { name: "محل آخر", ownerUid: STRANGER, createdAt: ts });
    await setDoc(doc(f, `workspaces/${WS}/members/${ADMIN}`), { uid: ADMIN, role: "admin", permissions: {}, status: "active" });
    await setDoc(doc(f, `workspaces/${WS}/members/${MEMBER}`), { uid: MEMBER, role: "member", permissions: memberPerms, status: "active" });
    await setDoc(doc(f, `workspaces/${WS}/members/${VIEWER}`), { uid: VIEWER, role: "member", permissions: viewerPerms, status: "active" });
    await setDoc(doc(f, `workspaces/${OTHER_WS}/members/${STRANGER}`), { uid: STRANGER, role: "admin", permissions: {}, status: "active" });
    await setDoc(doc(f, `workspaces/${WS}/branches/b1`), { name: "فرع المشروبات", order: 0, createdBy: ADMIN, createdAt: ts, updatedBy: ADMIN, updatedAt: ts, version: 1, workspaceId: WS });
    await setDoc(doc(f, `workspaces/${WS}/lists/L1`), { ...newList(ADMIN), createdAt: ts, updatedAt: ts });
    await setDoc(doc(f, `workspaces/${WS}/lists/L1/items/I1`), { ...newItem(ADMIN), createdAt: ts, updatedAt: ts });
    await setDoc(doc(f, `workspaces/${WS}/activity/A1`), { action: "list_created", actorUid: ADMIN, createdAt: ts });
    await setDoc(doc(f, `workspaces/${WS}/invitations/inv1`), { tokenHash: "x", status: "active" });
    await setDoc(doc(f, `usernames/ahmed_store`), { uid: ADMIN });
    await setDoc(doc(f, `users/${ADMIN}`), { uid: ADMIN, username: "ahmed_store", usernameNormalized: "ahmed_store" });
  });
});

describe("authentication & isolation", () => {
  it("unauthenticated users cannot read anything", async () => {
    await assertFails(getDoc(doc(db(null), `workspaces/${WS}`)));
    await assertFails(getDoc(doc(db(null), `usernames/ahmed_store`)));
  });
  it("members can read their workspace", async () => {
    await assertSucceeds(getDoc(doc(db(MEMBER), `workspaces/${WS}`)));
    await assertSucceeds(getDoc(doc(db(MEMBER), `workspaces/${WS}/lists/L1/items/I1`)));
  });
  it("non-members cannot read another workspace", async () => {
    await assertFails(getDoc(doc(db(STRANGER), `workspaces/${WS}`)));
    await assertFails(getDoc(doc(db(STRANGER), `workspaces/${WS}/lists/L1`)));
    await assertFails(getDoc(doc(db(STRANGER), `workspaces/${WS}/members/${ADMIN}`)));
    await assertFails(getDocs(collection(db(STRANGER), `workspaces/${WS}/lists`)));
  });
  it("collection-group item query works only for own workspace", async () => {
    await assertSucceeds(getDocs(query(collectionGroup(db(MEMBER), "items"), where("workspaceId", "==", WS), where("listArchived", "==", false))));
    await assertFails(getDocs(query(collectionGroup(db(STRANGER), "items"), where("workspaceId", "==", WS))));
    await assertFails(getDocs(collectionGroup(db(MEMBER), "items")));
  });
});

describe("server-owned data cannot be forged", () => {
  it("nobody can write members/roles directly", async () => {
    await assertFails(setDoc(doc(db(STRANGER), `workspaces/${WS}/members/${STRANGER}`), { uid: STRANGER, role: "admin", status: "active", permissions: {} }));
    await assertFails(updateDoc(doc(db(MEMBER), `workspaces/${WS}/members/${MEMBER}`), { role: "admin" }));
    await assertFails(updateDoc(doc(db(ADMIN), `workspaces/${WS}/members/${MEMBER}`), { role: "admin" }));
    await assertFails(deleteDoc(doc(db(ADMIN), `workspaces/${WS}/members/${ADMIN}`)));
  });
  it("workspace docs, invitations, activity are read-only to clients", async () => {
    await assertFails(updateDoc(doc(db(ADMIN), `workspaces/${WS}`), { name: "x" }));
    await assertFails(setDoc(doc(db(ADMIN), `workspaces/${WS}/invitations/x`), { status: "active" }));
    await assertFails(setDoc(doc(db(ADMIN), `workspaces/${WS}/activity/x`), { action: "fake" }));
    await assertFails(updateDoc(doc(db(ADMIN), `workspaces/${WS}/activity/A1`), { action: "fake" }));
    await assertFails(deleteDoc(doc(db(ADMIN), `workspaces/${WS}/activity/A1`)));
  });
  it("invitations readable by admins only", async () => {
    await assertSucceeds(getDoc(doc(db(ADMIN), `workspaces/${WS}/invitations/inv1`)));
    await assertFails(getDoc(doc(db(MEMBER), `workspaces/${WS}/invitations/inv1`)));
  });
  it("activity readable by admins (and viewActivity members)", async () => {
    await assertSucceeds(getDoc(doc(db(ADMIN), `workspaces/${WS}/activity/A1`)));
    await assertFails(getDoc(doc(db(MEMBER), `workspaces/${WS}/activity/A1`)));
  });
  it("usernames cannot be written by clients", async () => {
    await assertSucceeds(getDoc(doc(db(MEMBER), `usernames/ahmed_store`)));
    await assertFails(setDoc(doc(db(MEMBER), `usernames/new_name`), { uid: MEMBER }));
    await assertFails(deleteDoc(doc(db(ADMIN), `usernames/ahmed_store`)));
  });
});

describe("users", () => {
  it("user can create own profile without username", async () => {
    await assertSucceeds(setDoc(doc(db(MEMBER), `users/${MEMBER}`), { uid: MEMBER, email: `${MEMBER}@x.com`, displayName: "M", createdAt: serverTimestamp() }));
  });
  it("user cannot self-assign a username or create others' profiles", async () => {
    await assertFails(setDoc(doc(db(MEMBER), `users/${MEMBER}`), { uid: MEMBER, username: "boss" }));
    await assertFails(setDoc(doc(db(MEMBER), `users/${VIEWER}`), { uid: VIEWER }));
    await assertFails(updateDoc(doc(db(ADMIN), `users/${ADMIN}`), { username: "other" }));
    await assertSucceeds(updateDoc(doc(db(ADMIN), `users/${ADMIN}`), { displayName: "أحمد" }));
  });
  it("profiles are private", async () => {
    await assertFails(getDoc(doc(db(MEMBER), `users/${ADMIN}`)));
  });
});

describe("branches", () => {
  const branch = (uid) => ({ name: "فرع الألبان", description: "", order: 1, createdBy: uid, createdAt: serverTimestamp(), updatedBy: uid, updatedAt: serverTimestamp(), version: 1, workspaceId: WS });
  it("admin can create; member without manageBranches cannot", async () => {
    await assertSucceeds(setDoc(doc(db(ADMIN), `workspaces/${WS}/branches/b2`), branch(ADMIN)));
    await assertFails(setDoc(doc(db(MEMBER), `workspaces/${WS}/branches/b3`), branch(MEMBER)));
  });
  it("rejects invalid data and spoofed authorship", async () => {
    await assertFails(setDoc(doc(db(ADMIN), `workspaces/${WS}/branches/b2`), { ...branch(ADMIN), name: "" }));
    await assertFails(setDoc(doc(db(ADMIN), `workspaces/${WS}/branches/b2`), { ...branch(ADMIN), createdBy: MEMBER }));
    await assertFails(setDoc(doc(db(ADMIN), `workspaces/${WS}/branches/b2`), { ...branch(ADMIN), extra: 1 }));
  });
  it("update must bump version", async () => {
    await assertFails(updateDoc(doc(db(ADMIN), `workspaces/${WS}/branches/b1`), { name: "x", updatedBy: ADMIN, updatedAt: serverTimestamp() }));
    await assertSucceeds(updateDoc(doc(db(ADMIN), `workspaces/${WS}/branches/b1`), { name: "x", updatedBy: ADMIN, updatedAt: serverTimestamp(), version: 2 }));
  });
});

describe("lists", () => {
  it("member with createLists can create; viewer cannot", async () => {
    await assertSucceeds(setDoc(doc(db(MEMBER), `workspaces/${WS}/lists/L2`), newList(MEMBER)));
    await assertFails(setDoc(doc(db(VIEWER), `workspaces/${WS}/lists/L3`), newList(VIEWER)));
  });
  it("cannot create into another workspace", async () => {
    await assertFails(setDoc(doc(db(MEMBER), `workspaces/${OTHER_WS}/lists/L9`), { ...newList(MEMBER), workspaceId: OTHER_WS }));
  });
  it("member cannot edit someone else's list, nor archive", async () => {
    const upd = { title: "x", updatedBy: MEMBER, updatedAt: serverTimestamp(), version: 2 };
    await assertFails(updateDoc(doc(db(MEMBER), `workspaces/${WS}/lists/L1`), upd));
    await assertSucceeds(updateDoc(doc(db(ADMIN), `workspaces/${WS}/lists/L1`), { archived: true, updatedBy: ADMIN, updatedAt: serverTimestamp(), version: 2 }));
  });
  it("only admin or owner can delete", async () => {
    await assertFails(deleteDoc(doc(db(MEMBER), `workspaces/${WS}/lists/L1`)));
    await assertSucceeds(deleteDoc(doc(db(ADMIN), `workspaces/${WS}/lists/L1`)));
  });
});

describe("items", () => {
  const itemRef = (uid) => doc(db(uid), `workspaces/${WS}/lists/L1/items/I1`);
  it("member with addItems can add", async () => {
    await assertSucceeds(setDoc(doc(db(MEMBER), `workspaces/${WS}/lists/L1/items/I2`), newItem(MEMBER)));
    await assertFails(setDoc(doc(db(VIEWER), `workspaces/${WS}/lists/L1/items/I3`), newItem(VIEWER)));
  });
  it("remaining quantity must be derived", async () => {
    await assertFails(setDoc(doc(db(MEMBER), `workspaces/${WS}/lists/L1/items/I2`), newItem(MEMBER, { remainingQuantity: 5 })));
    await assertFails(setDoc(doc(db(MEMBER), `workspaces/${WS}/lists/L1/items/I2`), newItem(MEMBER, { quantity: -1, remainingQuantity: -1 })));
    await assertFails(setDoc(doc(db(MEMBER), `workspaces/${WS}/lists/L1/items/I2`), newItem(MEMBER, { status: "stolen" })));
  });
  it("updateStatus permission allows status-only changes (partial receipt)", async () => {
    await assertSucceeds(updateDoc(itemRef(MEMBER), {
      status: "partial", receivedQuantity: 12, remainingQuantity: 8, statusUpdatedBy: MEMBER, statusUpdatedAt: serverTimestamp(),
      updatedBy: MEMBER, updatedAt: serverTimestamp(), version: 2,
    }));
  });
  it("updateStatus permission does NOT allow editing quantity/name", async () => {
    await assertFails(updateDoc(itemRef(MEMBER), { quantity: 50, remainingQuantity: 50, updatedBy: MEMBER, updatedAt: serverTimestamp(), version: 2 }));
    await assertFails(updateDoc(itemRef(VIEWER), { status: "received", receivedQuantity: 20, remainingQuantity: 0, updatedBy: VIEWER, updatedAt: serverTimestamp(), version: 2 }));
  });
  it("received cannot exceed quantity", async () => {
    await assertFails(updateDoc(itemRef(ADMIN), { receivedQuantity: 25, remainingQuantity: -5, updatedBy: ADMIN, updatedAt: serverTimestamp(), version: 2 }));
  });
  it("cannot impersonate another updater", async () => {
    await assertFails(updateDoc(itemRef(MEMBER), { status: "ordered", updatedBy: ADMIN, updatedAt: serverTimestamp(), version: 2 }));
  });
  it("delete requires deleteItems or ownership", async () => {
    await assertFails(deleteDoc(itemRef(MEMBER)));
    await assertSucceeds(deleteDoc(itemRef(ADMIN)));
  });
  it("cannot add items to an archived list", async () => {
    await env.withSecurityRulesDisabled((ctx) => updateDoc(doc(ctx.firestore(), `workspaces/${WS}/lists/L1`), { archived: true, version: increment(1) }));
    await assertFails(setDoc(doc(db(ADMIN), `workspaces/${WS}/lists/L1/items/I5`), newItem(ADMIN)));
  });
});

describe("notifications & tokens", () => {
  it("users manage only their own fcm tokens", async () => {
    const t = "fcm_token_abcdefghijklmnop";
    await assertSucceeds(setDoc(doc(db(MEMBER), `users/${MEMBER}/fcmTokens/${t}`), { token: t, platform: "android", updatedAt: serverTimestamp() }));
    await assertFails(setDoc(doc(db(MEMBER), `users/${ADMIN}/fcmTokens/${t}`), { token: t, platform: "android", updatedAt: serverTimestamp() }));
  });
  it("users cannot create notifications", async () => {
    await assertFails(setDoc(doc(db(MEMBER), `users/${MEMBER}/notifications/n1`), { title: "x" }));
  });
});
