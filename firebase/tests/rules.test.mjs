// Firestore security-rules tests. Run:  npm run test:emulator   (from firebase/tests)
import { readFileSync } from "node:fs";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import {
  doc, getDoc, setDoc, updateDoc, deleteDoc, serverTimestamp, Timestamp,
  collectionGroup, query, where, getDocs, collection, increment, writeBatch,
} from "firebase/firestore";

const WS = "ws1";
const OTHER_WS = "ws2";
let env;

const ADMIN = "adminUid", MEMBER = "memberUid", VIEWER = "viewerUid", STRANGER = "strangerUid", NEWBIE = "newbieUid";
const HASH = "a".repeat(64), HASH2 = "b".repeat(64);
const allTrue = { createLists: true, editLists: true, addItems: true, editItems: true, deleteItems: true, updateStatus: true, manageBranches: true, viewActivity: true };

const memberPerms = {
  createLists: true, editLists: false, addItems: true, editItems: false,
  deleteItems: false, updateStatus: true, manageBranches: false, viewActivity: false,
};
const viewerPerms = Object.fromEntries(Object.keys(memberPerms).map((k) => [k, false]));

const db = (uid) => (uid ? env.authenticatedContext(uid, { email: `${uid}@x.com` }) : env.unauthenticatedContext()).firestore();

function invite(ts, extra = {}) {
  return {
    workspaceId: WS, workspaceName: "محل المواد الغذائية", tokenHint: "abcd", role: "member", permissions: memberPerms,
    createdBy: ADMIN, createdByUsername: "ahmed_store", createdAt: ts, expiresAt: null, maxUses: 2, usedCount: 0,
    status: "active", ...extra,
  };
}
function activity(uid, username, extra = {}) {
  return {
    actorUid: uid, actorUsername: username, action: "list_created", entityType: "list", entityId: "L1",
    entityName: "x", listId: "L1", previousData: null, newData: null, createdAt: serverTimestamp(), ...extra,
  };
}
const joinMember = (uid, username, inviteId = HASH, extra = {}) => ({
  uid, username, displayName: username, photoURL: null, role: "member", permissions: memberPerms,
  joinedAt: serverTimestamp(), invitedBy: ADMIN, status: "active", inviteId, ...extra,
});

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
    await setDoc(doc(f, `invites/${HASH}`), invite(ts));
    await setDoc(doc(f, `invites/${HASH2}`), { ...invite(ts), workspaceId: OTHER_WS, createdBy: STRANGER });
    await setDoc(doc(f, `usernames/ahmed_store`), { uid: ADMIN });
    await setDoc(doc(f, `users/${ADMIN}`), { uid: ADMIN, username: "ahmed_store", usernameNormalized: "ahmed_store" });
    await setDoc(doc(f, `users/${MEMBER}`), { uid: MEMBER, username: "karim_01", usernameNormalized: "karim_01" });
    await setDoc(doc(f, `users/${STRANGER}`), { uid: STRANGER, username: "nadia", usernameNormalized: "nadia" });
    await setDoc(doc(f, `users/${NEWBIE}`), { uid: NEWBIE });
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

describe("usernames (client batch, first writer wins)", () => {
  const claim = (uid, name, display = name) => {
    const f = db(uid); const b = writeBatch(f);
    b.set(doc(f, `usernames/${name}`), { uid, username: display, createdAt: serverTimestamp() });
    b.set(doc(f, `users/${uid}`), { uid, username: display, usernameNormalized: name }, { merge: true });
    return b.commit();
  };
  it("a user without a username can claim a free one", async () => {
    await assertSucceeds(claim(NEWBIE, "yacin_shop", "Yacin_Shop"));
  });
  it("taken, reserved, invalid or second usernames are rejected", async () => {
    await assertFails(claim(NEWBIE, "ahmed_store"));
    await assertFails(claim(NEWBIE, "admin"));
    await assertFails(claim(NEWBIE, "admin_x"));
    await assertFails(claim(NEWBIE, "a__b"));
    await assertFails(claim(NEWBIE, "9lives"));
    await assertFails(claim(NEWBIE, "ab"));
    await assertFails(claim(ADMIN, "second_name"));
  });
  it("cannot reserve a name for someone else, or set username without reserving", async () => {
    await assertFails(setDoc(doc(db(NEWBIE), `usernames/free_name`), { uid: ADMIN, username: "free_name", createdAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(db(NEWBIE), `users/${NEWBIE}`), { username: "ghost", usernameNormalized: "ghost" }));
    await assertFails(setDoc(doc(db(NEWBIE), `usernames/lonely`), { uid: NEWBIE, username: "lonely", createdAt: serverTimestamp() }));
    await assertFails(deleteDoc(doc(db(ADMIN), `usernames/ahmed_store`)));
  });
});

describe("workspaces", () => {
  const create = (uid, username, ws = "wsNew", name = "مخبزة الحي") => {
    const f = db(uid); const b = writeBatch(f);
    b.set(doc(f, `workspaces/${ws}`), { name, ownerUid: uid, createdAt: serverTimestamp(), updatedAt: serverTimestamp() });
    b.set(doc(f, `workspaces/${ws}/members/${uid}`), { uid, username, displayName: username, photoURL: null, role: "admin", permissions: allTrue, joinedAt: serverTimestamp(), invitedBy: null, status: "active" });
    b.set(doc(f, `users/${uid}/memberships/${ws}`), { workspaceId: ws, workspaceName: name, role: "admin", joinedAt: serverTimestamp() });
    b.set(doc(f, `workspaces/${ws}/activity/a1`), activity(uid, username, { action: "workspace_created", entityType: "workspace", entityId: ws, listId: null }));
    return b.commit();
  };
  it("a user with a username creates a workspace and becomes its admin", async () => {
    await assertSucceeds(create(MEMBER, "karim_01"));
    await assertSucceeds(getDoc(doc(db(MEMBER), `workspaces/wsNew`)));
  });
  it("no username, bad name, or someone else's existing workspace → rejected", async () => {
    await assertFails(create(NEWBIE, "nobody"));
    await assertFails(create(MEMBER, "karim_01", "wsNew", "x"));
    await assertFails(create(MEMBER, "karim_01", WS));
  });
  it("cannot make yourself admin of an existing workspace", async () => {
    await assertFails(setDoc(doc(db(STRANGER), `workspaces/${WS}/members/${STRANGER}`), { uid: STRANGER, username: "nadia", role: "admin", status: "active", permissions: allTrue, joinedAt: serverTimestamp(), invitedBy: null }));
    await assertFails(updateDoc(doc(db(MEMBER), `workspaces/${WS}/members/${MEMBER}`), { role: "admin" }));
  });
  it("only admins rename", async () => {
    await assertSucceeds(updateDoc(doc(db(ADMIN), `workspaces/${WS}`), { name: "محل جديد", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(db(MEMBER), `workspaces/${WS}`), { name: "محل جديد", updatedAt: serverTimestamp() }));
  });
});

describe("members", () => {
  it("admin changes roles/permissions but never demotes the owner", async () => {
    await assertSucceeds(updateDoc(doc(db(ADMIN), `workspaces/${WS}/members/${MEMBER}`), { role: "admin", permissions: allTrue }));
    await assertFails(updateDoc(doc(db(ADMIN), `workspaces/${WS}/members/${ADMIN}`), { role: "member" }));
    await assertFails(updateDoc(doc(db(ADMIN), `workspaces/${WS}/members/${MEMBER}`), { role: "god" }));
    await assertFails(updateDoc(doc(db(ADMIN), `workspaces/${WS}/members/${MEMBER}`), { permissions: { hack: true } }));
  });
  it("admin removes members; owner can be neither removed nor leave; members may leave", async () => {
    await assertSucceeds(deleteDoc(doc(db(ADMIN), `workspaces/${WS}/members/${VIEWER}`)));
    await assertFails(deleteDoc(doc(db(ADMIN), `workspaces/${WS}/members/${ADMIN}`)));
    await assertFails(deleteDoc(doc(db(MEMBER), `workspaces/${WS}/members/${ADMIN}`)));
    await assertSucceeds(deleteDoc(doc(db(MEMBER), `workspaces/${WS}/members/${MEMBER}`)));
  });
});

describe("invitations", () => {
  const join = (uid, username, inviteId = HASH, usedAfter = 1, status = "active", memberExtra = {}) => {
    const f = db(uid); const b = writeBatch(f);
    b.set(doc(f, `workspaces/${WS}/members/${uid}`), joinMember(uid, username, inviteId, memberExtra));
    b.update(doc(f, `invites/${inviteId}`), { usedCount: usedAfter, status, lastUsedAt: serverTimestamp() });
    b.set(doc(f, `users/${uid}/memberships/${WS}`), { workspaceId: WS, workspaceName: "محل المواد الغذائية", role: "member", joinedAt: serverTimestamp() });
    b.set(doc(f, `workspaces/${WS}/activity/join_${uid}`), activity(uid, username, { action: "invite_accepted", entityType: "member", entityId: uid, listId: null }));
    return b.commit();
  };
  it("anyone signed in can read an invite by its hash, but only admins can list", async () => {
    await assertSucceeds(getDoc(doc(db(STRANGER), `invites/${HASH}`)));
    await assertSucceeds(getDocs(query(collection(db(ADMIN), "invites"), where("workspaceId", "==", WS))));
    await assertFails(getDocs(query(collection(db(MEMBER), "invites"), where("workspaceId", "==", WS))));
    await assertFails(getDocs(collection(db(STRANGER), "invites")));
  });
  it("a valid invite lets a user join with exactly the invited role", async () => {
    await assertSucceeds(join(STRANGER, "nadia"));
    await assertSucceeds(getDoc(doc(db(STRANGER), `workspaces/${WS}/lists/L1`)));
  });
  it("cannot escalate the role, skip the use counter, or reuse a joined member doc", async () => {
    await assertFails(join(STRANGER, "nadia", HASH, 1, "active", { role: "admin", permissions: allTrue }));
    await assertFails(join(STRANGER, "nadia", HASH, 0));
    await assertFails(join(STRANGER, "nadia", HASH2));
    await assertFails(setDoc(doc(db(STRANGER), `workspaces/${WS}/members/${STRANGER}`), joinMember(STRANGER, "nadia")));
  });
  it("exhausted, revoked and expired invites are refused", async () => {
    await env.withSecurityRulesDisabled((ctx) => updateDoc(doc(ctx.firestore(), `invites/${HASH}`), { usedCount: 2, status: "exhausted" }));
    await assertFails(join(STRANGER, "nadia", HASH, 3));
    await env.withSecurityRulesDisabled((ctx) => updateDoc(doc(ctx.firestore(), `invites/${HASH}`), { usedCount: 0, status: "revoked" }));
    await assertFails(join(STRANGER, "nadia"));
    await env.withSecurityRulesDisabled((ctx) => updateDoc(doc(ctx.firestore(), `invites/${HASH}`), { status: "active", expiresAt: Timestamp.fromMillis(Date.now() - 1000) }));
    await assertFails(join(STRANGER, "nadia"));
  });
  it("the last use marks the invite exhausted", async () => {
    await env.withSecurityRulesDisabled((ctx) => updateDoc(doc(ctx.firestore(), `invites/${HASH}`), { usedCount: 1 }));
    await assertFails(join(STRANGER, "nadia", HASH, 2, "active"));
    await assertSucceeds(join(STRANGER, "nadia", HASH, 2, "exhausted"));
  });
  it("only admins create (as themselves) and revoke invites", async () => {
    const inv = { ...invite(serverTimestamp()), createdAt: serverTimestamp() };
    await assertSucceeds(setDoc(doc(db(ADMIN), `invites/${"c".repeat(64)}`), inv));
    await assertFails(setDoc(doc(db(MEMBER), `invites/${"d".repeat(64)}`), { ...inv, createdBy: MEMBER, createdByUsername: "karim_01" }));
    await assertFails(setDoc(doc(db(ADMIN), `invites/${"e".repeat(64)}`), { ...inv, role: "admin", usedCount: 5 }));
    await assertFails(setDoc(doc(db(ADMIN), `invites/short`), inv));
    await assertFails(updateDoc(doc(db(MEMBER), `invites/${HASH}`), { status: "revoked", revokedBy: MEMBER, revokedAt: serverTimestamp() }));
    await assertSucceeds(updateDoc(doc(db(ADMIN), `invites/${HASH}`), { status: "revoked", revokedBy: ADMIN, revokedAt: serverTimestamp() }));
  });
});

describe("activity log", () => {
  it("members append entries as themselves only; never edit or delete", async () => {
    await assertSucceeds(setDoc(doc(db(MEMBER), `workspaces/${WS}/activity/x1`), activity(MEMBER, "karim_01")));
    await assertFails(setDoc(doc(db(MEMBER), `workspaces/${WS}/activity/x2`), activity(ADMIN, "ahmed_store")));
    await assertFails(setDoc(doc(db(MEMBER), `workspaces/${WS}/activity/x3`), activity(MEMBER, "ahmed_store")));
    await assertFails(setDoc(doc(db(STRANGER), `workspaces/${WS}/activity/x4`), activity(STRANGER, "nadia")));
    await assertFails(updateDoc(doc(db(ADMIN), `workspaces/${WS}/activity/A1`), { action: "fake" }));
    await assertFails(deleteDoc(doc(db(ADMIN), `workspaces/${WS}/activity/A1`)));
  });
  it("activity readable by admins (and viewActivity members)", async () => {
    await assertSucceeds(getDoc(doc(db(ADMIN), `workspaces/${WS}/activity/A1`)));
    await assertFails(getDoc(doc(db(MEMBER), `workspaces/${WS}/activity/A1`)));
  });
});

describe("memberships cache", () => {
  it("own entries only for workspaces you belong to; admins may sync names", async () => {
    await assertFails(setDoc(doc(db(STRANGER), `users/${STRANGER}/memberships/${WS}`), { workspaceId: WS, workspaceName: "x", role: "admin", joinedAt: serverTimestamp() }));
    await env.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), `users/${MEMBER}/memberships/${WS}`), { workspaceId: WS, workspaceName: "محل", role: "member" }));
    await assertSucceeds(updateDoc(doc(db(ADMIN), `users/${MEMBER}/memberships/${WS}`), { workspaceName: "محل جديد" }));
    await assertFails(updateDoc(doc(db(MEMBER), `users/${MEMBER}/memberships/${WS}`), { role: "admin" }));
    await assertFails(getDoc(doc(db(ADMIN), `users/${MEMBER}/memberships/${WS}`)));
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
  it("members notify other members of their workspace; nobody forges or self-notifies", async () => {
    const n = (sender, extra = {}) => ({ type: "itemAdded", title: "سلعة جديدة", body: "x", workspaceId: WS, listId: "L1", read: false, createdAt: serverTimestamp(), senderUid: sender, ...extra });
    await assertSucceeds(setDoc(doc(db(MEMBER), `users/${ADMIN}/notifications/n1`), n(MEMBER)));
    await assertFails(setDoc(doc(db(STRANGER), `users/${ADMIN}/notifications/n2`), n(STRANGER)));
    await assertFails(setDoc(doc(db(MEMBER), `users/${ADMIN}/notifications/n3`), n(ADMIN)));
    await assertFails(setDoc(doc(db(MEMBER), `users/${MEMBER}/notifications/n4`), n(MEMBER)));
    await assertFails(setDoc(doc(db(MEMBER), `users/${ADMIN}/notifications/n5`), n(MEMBER, { type: "phishing" })));
  });
  it("a batch notifying 15 members stays within the rules' document-access limit", async () => {
    const f = db(MEMBER); const b = writeBatch(f);
    for (let i = 0; i < 15; i++) b.set(doc(f, `users/u${i}/notifications/n${i}`), { type: "itemAdded", title: "t", body: "b", workspaceId: WS, listId: "L1", read: false, createdAt: serverTimestamp(), senderUid: MEMBER });
    b.set(doc(f, `workspaces/${WS}/activity/batch`), activity(MEMBER, "karim_01"));
    await assertSucceeds(b.commit());
  });
});

describe("list cascades (done by clients without Cloud Functions)", () => {
  it("list owner deletes all items then the list, in batches", async () => {
    await env.withSecurityRulesDisabled(async (ctx) => {
      const f = ctx.firestore(); const ts = Timestamp.now();
      await setDoc(doc(f, `workspaces/${WS}/lists/L7`), { ...newList(MEMBER), createdAt: ts, updatedAt: ts });
      for (let i = 0; i < 20; i++) await setDoc(doc(f, `workspaces/${WS}/lists/L7/items/i${i}`), { ...newItem(ADMIN), listId: "L7", createdAt: ts, updatedAt: ts });
    });
    const f = db(MEMBER); const b = writeBatch(f);
    for (let i = 0; i < 20; i++) b.delete(doc(f, `workspaces/${WS}/lists/L7/items/i${i}`));
    await assertSucceeds(b.commit());
    await assertSucceeds(deleteDoc(doc(f, `workspaces/${WS}/lists/L7`)));
  });
  it("archive flag follows the list, and only by someone allowed to archive", async () => {
    await env.withSecurityRulesDisabled((ctx) => updateDoc(doc(ctx.firestore(), `workspaces/${WS}/lists/L1`), { archived: true }));
    await assertFails(updateDoc(doc(db(MEMBER), `workspaces/${WS}/lists/L1/items/I1`), { listArchived: true }));
    await assertSucceeds(updateDoc(doc(db(ADMIN), `workspaces/${WS}/lists/L1/items/I1`), { listArchived: true }));
    await assertFails(updateDoc(doc(db(ADMIN), `workspaces/${WS}/lists/L1/items/I1`), { listArchived: false }));
  });
});

describe("plans & billing", () => {
  const days = (n) => Timestamp.fromMillis(Date.now() + n * 86_400_000);
  const trial = (n = 30) => ({ plan: "trader", planUntil: days(n), trial: true });

  function createWs(f, uid, id, extra = {}) {
    const b = writeBatch(f);
    b.set(doc(f, `workspaces/${id}`), { name: "محل جديد", ownerUid: uid, createdAt: serverTimestamp(), updatedAt: serverTimestamp(), ...extra });
    b.set(doc(f, `workspaces/${id}/members/${uid}`), { uid, username: "ahmed_store", displayName: "أحمد", photoURL: null, role: "admin", permissions: allTrue, joinedAt: serverTimestamp(), invitedBy: null, status: "active" });
    return b;
  }

  it("a new workspace gets the 30-day trial once per user, marked on the user", async () => {
    const f = db(ADMIN);
    const b = createWs(f, ADMIN, "wsT", trial());
    b.update(doc(f, `users/${ADMIN}`), { trialUsedAt: serverTimestamp() });
    await assertSucceeds(b.commit());
    // second workspace: trial already used
    const b2 = createWs(f, ADMIN, "wsT2", trial());
    await assertFails(b2.commit());
    await assertSucceeds(createWs(f, ADMIN, "wsT3").commit());
  });
  it("trial must be marked on the user and cannot be longer than a month or another plan", async () => {
    const f = db(ADMIN);
    await assertFails(createWs(f, ADMIN, "a1", trial()).commit()); // not marked used
    const long = createWs(f, ADMIN, "a2", trial(90)); long.update(doc(f, `users/${ADMIN}`), { trialUsedAt: serverTimestamp() });
    await assertFails(long.commit());
    const biz = createWs(f, ADMIN, "a3", { ...trial(), plan: "business" }); biz.update(doc(f, `users/${ADMIN}`), { trialUsedAt: serverTimestamp() });
    await assertFails(biz.commit());
    const paid = createWs(f, ADMIN, "a4", { ...trial(), trial: false }); paid.update(doc(f, `users/${ADMIN}`), { trialUsedAt: serverTimestamp() });
    await assertFails(paid.commit());
  });
  it("admin can start the trial on an existing free workspace, once", async () => {
    const f = db(ADMIN);
    const b = writeBatch(f);
    b.update(doc(f, `workspaces/${WS}`), { ...trial(), updatedAt: serverTimestamp() });
    b.update(doc(f, `users/${ADMIN}`), { trialUsedAt: serverTimestamp() });
    await assertSucceeds(b.commit());
    // a member can't, and a workspace that already had a trial can't get another one
    await env.withSecurityRulesDisabled((ctx) => updateDoc(doc(ctx.firestore(), `workspaces/${WS}`), { planUntil: days(-1) }));
    const m = db(MEMBER); const b2 = writeBatch(m);
    b2.update(doc(m, `workspaces/${WS}`), { ...trial(), updatedAt: serverTimestamp() });
    b2.update(doc(m, `users/${MEMBER}`), { trialUsedAt: serverTimestamp() });
    await assertFails(b2.commit());
  });
  it("clients can never set a paid plan or extend it", async () => {
    await assertFails(updateDoc(doc(db(ADMIN), `workspaces/${WS}`), { plan: "business", planUntil: days(365), updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(db(ADMIN), `workspaces/${WS}`), { paidOnce: true, updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(db(ADMIN), `workspaces/${WS}`), { launchLocked: true, updatedAt: serverTimestamp() }));
    await env.withSecurityRulesDisabled((ctx) => updateDoc(doc(ctx.firestore(), `workspaces/${WS}`), { plan: "trader", planUntil: days(3), paidOnce: true }));
    const f = db(ADMIN); const b = writeBatch(f);
    b.update(doc(f, `workspaces/${WS}`), { ...trial(), updatedAt: serverTimestamp() });
    b.update(doc(f, `users/${ADMIN}`), { trialUsedAt: serverTimestamp() });
    await assertFails(b.commit());
  });
  it("trialUsedAt can be set once and never cleared", async () => {
    await assertSucceeds(updateDoc(doc(db(MEMBER), `users/${MEMBER}`), { trialUsedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(db(MEMBER), `users/${MEMBER}`), { trialUsedAt: null }));
  });
  it("referral code is reserved together with the workspace field", async () => {
    const f = db(ADMIN); const b = writeBatch(f);
    b.set(doc(f, "referralCodes/K7Q2MX"), { ws: WS, createdBy: ADMIN, createdAt: serverTimestamp() });
    b.update(doc(f, `workspaces/${WS}`), { referralCode: "K7Q2MX", updatedAt: serverTimestamp() });
    await assertSucceeds(b.commit());
    // can't take a code for someone else's workspace, nor overwrite an existing one
    const s = db(STRANGER); const b2 = writeBatch(s);
    b2.set(doc(s, "referralCodes/K7Q2MX"), { ws: OTHER_WS, createdBy: STRANGER, createdAt: serverTimestamp() });
    b2.update(doc(s, `workspaces/${OTHER_WS}`), { referralCode: "K7Q2MX", updatedAt: serverTimestamp() });
    await assertFails(b2.commit());
    await assertFails(setDoc(doc(db(MEMBER), "referralCodes/AAAAAA"), { ws: WS, createdBy: MEMBER, createdAt: serverTimestamp() }));
    await assertSucceeds(getDoc(doc(db(STRANGER), "referralCodes/K7Q2MX")));
  });
  it("a shop can enter one friend's or partner's code before paying, not its own", async () => {
    await env.withSecurityRulesDisabled(async (ctx) => {
      const f = ctx.firestore();
      await setDoc(doc(f, "referralCodes/FRIEND"), { ws: OTHER_WS, createdBy: STRANGER, createdAt: Timestamp.now() });
      await setDoc(doc(f, "referralCodes/MYOWN1"), { ws: WS, createdBy: ADMIN, createdAt: Timestamp.now() });
      await setDoc(doc(f, "partners/GROS16"), { name: "تاجر جملة", rate: 0.2, active: true });
      await setDoc(doc(f, "partners/OLD"), { name: "قديم", rate: 0.2, active: false });
    });
    const ws = doc(db(ADMIN), `workspaces/${WS}`);
    await assertFails(updateDoc(ws, { referredBy: "MYOWN1", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(ws, { partnerCode: "OLD", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(db(MEMBER), `workspaces/${WS}`), { referredBy: "FRIEND", updatedAt: serverTimestamp() }));
    await assertSucceeds(updateDoc(ws, { referredBy: "FRIEND", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(ws, { partnerCode: "GROS16", updatedAt: serverTimestamp() })); // one code only
    await env.withSecurityRulesDisabled((ctx) => updateDoc(doc(ctx.firestore(), `workspaces/${WS}`), { referredBy: null, paidOnce: true }));
    await assertFails(updateDoc(ws, { partnerCode: "GROS16", updatedAt: serverTimestamp() })); // after first payment
  });
  it("config is readable, partners and payments are private", async () => {
    await env.withSecurityRulesDisabled(async (ctx) => {
      const f = ctx.firestore();
      await setDoc(doc(f, "config/billing"), { launch: { total: 100, used: 3 } });
      await setDoc(doc(f, "payments/p1"), { ws: WS });
    });
    const a = db(ADMIN);
    await assertSucceeds(getDoc(doc(db(MEMBER), "config/billing")));
    await assertFails(setDoc(doc(a, "config/billing"), { launch: { total: 100, used: 0 } }));
    await assertFails(getDoc(doc(a, "payments/p1")));
    await assertFails(getDocs(collection(a, "partners")));
  });
});

describe("app owner (admin panel)", () => {
  const BOSS = "bossUid";
  const boss = () => env.authenticatedContext(BOSS, { email: "boss@x.com", email_verified: true }).firestore();
  const unverified = () => env.authenticatedContext("fakeBoss", { email: "boss@x.com", email_verified: false }).firestore();
  beforeEach(async () => {
    await env.withSecurityRulesDisabled(async (ctx) => {
      const f = ctx.firestore();
      await setDoc(doc(f, "owners/boss@x.com"), { addedAt: Timestamp.now() });
      await setDoc(doc(f, "payments/p1"), { ws: WS, amount: 1900 });
      await setDoc(doc(f, "partners/GROS16"), { name: "جملة", rate: 0.2, active: true });
      await setDoc(doc(f, "partners/GROS16/earnings/p1"), { ws: WS, commission: 380, paid: false });
    });
  });

  it("reads every shop, user, payment and partner", async () => {
    const f = boss();
    await assertSucceeds(getDocs(collection(f, "workspaces")));
    await assertSucceeds(getDocs(collection(f, `workspaces/${WS}/members`)));
    await assertSucceeds(getDocs(query(collection(f, "users"), where("email", "==", "adminUid@x.com"))));
    await assertSucceeds(getDocs(collection(f, `users/${ADMIN}/memberships`)));
    await assertSucceeds(getDocs(collection(f, "payments")));
    await assertSucceeds(getDocs(collection(f, "partners/GROS16/earnings")));
    await assertSucceeds(getDoc(doc(f, "owners/boss@x.com")));
  });
  it("gives a free plan (gift) and edits offers, partners and commissions", async () => {
    const f = boss();
    await assertSucceeds(updateDoc(doc(f, `workspaces/${WS}`), { plan: "business", planUntil: Timestamp.fromDate(new Date("2100-01-01")), gift: true, giftNote: "جائزة", updatedAt: serverTimestamp() }));
    await assertSucceeds(updateDoc(doc(f, `workspaces/${WS}`), { plan: "free", gift: false, updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(f, `workspaces/${WS}`), { ownerUid: BOSS }));
    await assertFails(updateDoc(doc(f, `workspaces/${WS}`), { plan: "gold" }));
    await assertSucceeds(setDoc(doc(f, "config/billing"), { prices: { trader: { month: 190, year: 1900 } }, sale: { pct: 30, label: "رمضان" }, promo: "عرض رمضان", enabled: true, partnerDiscountPct: 10 }));
    await assertFails(setDoc(doc(f, "config/other"), { x: 1 }));
    await assertSucceeds(setDoc(doc(f, "partners/NEW1"), { name: "تاجر جملة", rate: 0.2, active: true }));
    await assertFails(setDoc(doc(f, "partners/NEW2"), { name: "طماع", rate: 0.9, active: true }));
    await assertSucceeds(updateDoc(doc(f, "partners/GROS16/earnings/p1"), { paid: true, paidAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(f, "partners/GROS16/earnings/p1"), { commission: 9999 }));
    await assertFails(setDoc(doc(db(ADMIN), "payments/fake"), { ws: WS, amount: 0 }));
  });
  it("sends announcements to users", async () => {
    const f = boss();
    const n = { type: "announcement", title: "عرض", body: "تخفيض 30%", workspaceId: null, listId: null, read: false, createdAt: serverTimestamp(), senderUid: BOSS };
    await assertSucceeds(setDoc(doc(f, `users/${MEMBER}/notifications/a1`), n));
    await assertFails(setDoc(doc(db(ADMIN), `users/${MEMBER}/notifications/a2`), n));
  });
  it("announcement to 200 users fits in one batch", async () => {
    const f = boss(); const b = writeBatch(f);
    for (let i = 0; i < 200; i++) b.set(doc(f, `users/u${i}/notifications/a`), { type: "announcement", title: "عرض", body: "", workspaceId: null, listId: null, read: false, createdAt: serverTimestamp(), senderUid: BOSS });
    await assertSucceeds(b.commit());
  });
  it("panel saves the full offers form, with merge", async () => {
    const f = boss();
    await assertSucceeds(setDoc(doc(f, "config/billing"), {
      prices: { trader: { month: 290, year: 2900 }, business: { month: 790, year: 7900 } },
      pricesUsd: { trader: { month: 400, year: 3900 }, business: { month: 900, year: 8900 } },
      launch: { price: 1900, total: 100 }, sale: { pct: 0, until: null, label: "" }, promo: "", partnerDiscountPct: 10,
      baridi: { name: "x", rip: "00799999", note: "" }, usdEnabled: false, enabled: true, updatedAt: serverTimestamp(),
    }, { merge: true }));
    await assertSucceeds(updateDoc(doc(f, "config/billing"), { "launch.used": increment(1), updatedAt: serverTimestamp() }));
  });
  it("nobody else gets these powers, not even with the same unverified email", async () => {
    await assertFails(getDocs(collection(unverified(), "workspaces")));
    await assertFails(getDocs(collection(db(ADMIN), "payments")));
    await assertFails(updateDoc(doc(db(ADMIN), `workspaces/${WS}`), { plan: "business", gift: true, updatedAt: serverTimestamp() }));
    await assertFails(setDoc(doc(db(ADMIN), "config/billing"), { promo: "x" }));
    await assertFails(setDoc(doc(db(ADMIN), "owners/adminUid@x.com"), { addedAt: serverTimestamp() }));
    await assertFails(getDoc(doc(db(ADMIN), "owners/boss@x.com")));
  });
});

describe("manual BaridiMob payments", () => {
  const req = (uid, extra = {}) => ({ ws: WS, uid, username: "ahmed_store", plan: "trader", period: "year", amount: 1900, currency: "dzd", reference: "BM-778812", status: "pending", createdAt: serverTimestamp(), ...extra });
  beforeEach(async () => {
    await env.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), "owners/boss@x.com"), { addedAt: Timestamp.now() }));
  });
  it("a shop admin declares a transfer; only they and the owner can see it", async () => {
    const a = db(ADMIN);
    await assertSucceeds(setDoc(doc(a, "paymentRequests/r1"), req(ADMIN)));
    await assertSucceeds(getDocs(query(collection(a, "paymentRequests"), where("uid", "==", ADMIN), where("ws", "==", WS))));
    await assertFails(getDoc(doc(db(MEMBER), "paymentRequests/r1")));
    await assertFails(setDoc(doc(db(MEMBER), "paymentRequests/r2"), req(MEMBER)));          // not admin
    await assertFails(setDoc(doc(a, "paymentRequests/r3"), req(ADMIN, { status: "confirmed" })));
    await assertFails(setDoc(doc(a, "paymentRequests/r4"), req(ADMIN, { plan: "gold" })));
    await assertFails(updateDoc(doc(a, "paymentRequests/r1"), { status: "confirmed" }));
  });
  it("the owner confirms: request, plan and payment record in one batch", async () => {
    await env.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), "paymentRequests/r1"), { ...req(ADMIN), createdAt: Timestamp.now() }));
    const f = env.authenticatedContext("bossUid", { email: "boss@x.com", email_verified: true }).firestore();
    const b = writeBatch(f);
    b.update(doc(f, "paymentRequests/r1"), { status: "confirmed", decidedAt: serverTimestamp() });
    b.update(doc(f, `workspaces/${WS}`), { plan: "trader", planUntil: Timestamp.fromMillis(Date.now() + 365 * 86_400_000), trial: false, paidOnce: true, launchLocked: true, gift: false, updatedAt: serverTimestamp() });
    b.set(doc(f, "payments/r1"), { ws: WS, amount: 1900, currency: "dzd", method: "baridimob" });
    await assertSucceeds(b.commit());
  });
});

describe("support chat (activation by message)", () => {
  const boss = () => env.authenticatedContext("bossUid", { email: "boss@x.com", email_verified: true }).firestore();
  const thread = (uid, extra = {}) => ({ uid, username: "ahmed_store", lastText: "سلام", lastAt: serverTimestamp(), lastFrom: "user", unreadOwner: true, ...extra });
  const msg = (extra = {}) => ({ from: "user", text: "حاب نفعّل «تاجر» سنوي", at: serverTimestamp(), ...extra });
  beforeEach(async () => {
    await env.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), "owners/boss@x.com"), { addedAt: Timestamp.now() }));
  });
  it("a user writes to their own thread, with an activation request for a shop they administer", async () => {
    const a = db(ADMIN);
    const b = writeBatch(a);
    b.set(doc(a, `support/${ADMIN}/messages/m1`), msg({ request: { ws: WS, plan: "trader", period: "year", amount: 1900 } }));
    b.set(doc(a, `support/${ADMIN}`), thread(ADMIN), { merge: true });
    await assertSucceeds(b.commit());
    await assertSucceeds(getDocs(collection(a, `support/${ADMIN}/messages`)));
    await assertSucceeds(updateDoc(doc(a, `support/${ADMIN}`), { unreadUser: false }));
  });
  it("rejects writing as support, into another thread, or a request for someone else's shop", async () => {
    const m = db(MEMBER);
    await assertFails(setDoc(doc(m, `support/${MEMBER}/messages/x1`), msg({ from: "owner" })));
    await assertFails(setDoc(doc(m, `support/${ADMIN}/messages/x2`), msg()));
    await assertFails(setDoc(doc(m, `support/${MEMBER}/messages/x3`), msg({ request: { ws: WS, plan: "trader", period: "year", amount: 1900 } }))); // not admin
    await assertFails(setDoc(doc(m, `support/${MEMBER}`), thread(MEMBER, { lastFrom: "owner" })));
    await assertFails(getDocs(collection(m, "support")));
    await assertFails(getDoc(doc(db(MEMBER), `support/${ADMIN}`)));
  });
  it("the owner lists threads, replies, notifies and activates the shop", async () => {
    await env.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), `support/${ADMIN}`), { ...thread(ADMIN), lastAt: Timestamp.now() }));
    const f = boss();
    await assertSucceeds(getDocs(collection(f, "support")));
    const b = writeBatch(f);
    b.set(doc(f, `support/${ADMIN}/messages/r1`), { from: "owner", text: "تفعّلت ✅", at: serverTimestamp() });
    b.update(doc(f, `support/${ADMIN}`), { lastText: "تفعّلت ✅", lastAt: serverTimestamp(), lastFrom: "owner", unreadOwner: false, unreadUser: true });
    b.set(doc(f, `users/${ADMIN}/notifications/n1`), { type: "support", title: "رد من الدعم", body: "تفعّلت ✅", workspaceId: null, listId: null, read: false, createdAt: serverTimestamp(), senderUid: "bossUid" });
    b.update(doc(f, `workspaces/${WS}`), { plan: "trader", planUntil: Timestamp.fromMillis(Date.now() + 365 * 86_400_000), trial: false, paidOnce: true, gift: false, updatedAt: serverTimestamp() });
    b.set(doc(f, "payments/msg_1"), { ws: WS, amount: 1900, currency: "dzd", method: "message" });
    await assertSucceeds(b.commit());
    await assertSucceeds(setDoc(doc(f, "config/billing"), { whatsapp: "213555000000", updatedAt: serverTimestamp() }, { merge: true }));
  });
});

describe("push notifications", () => {
  beforeEach(async () => {
    await env.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), "owners/boss@x.com"), { addedAt: Timestamp.now() }));
  });
  it("only the owner registers their admin-app phones", async () => {
    const f = env.authenticatedContext("bossUid", { email: "boss@x.com", email_verified: true }).firestore();
    await assertSucceeds(setDoc(doc(f, "ownerDevices/tok1"), { token: "tok1", email: "boss@x.com", updatedAt: serverTimestamp() }));
    await assertSucceeds(getDocs(collection(f, "ownerDevices")));
    await assertFails(setDoc(doc(f, "ownerDevices/tok2"), { token: "other", email: "boss@x.com", updatedAt: serverTimestamp() }));
    const a = db(ADMIN);
    await assertFails(setDoc(doc(a, "ownerDevices/tok3"), { token: "tok3", email: "a@x.com", updatedAt: serverTimestamp() }));
    await assertFails(getDocs(collection(a, "ownerDevices")));
  });
  it("the server address can sit in config/billing next to the owner's settings", async () => {
    const f = env.authenticatedContext("bossUid", { email: "boss@x.com", email_verified: true }).firestore();
    await assertSucceeds(setDoc(doc(f, "config/billing"), { serverUrl: "https://jeeb.example.workers.dev", enabled: true }, { merge: true }));
    await assertFails(setDoc(doc(f, "config/billing"), { serverUrl: "http://evil" }, { merge: true }));
    await assertFails(setDoc(doc(db(ADMIN), "config/billing"), { serverUrl: "https://x.dev" }, { merge: true }));
  });
});

describe("delivery companies", () => {
  const DWS = "dws";
  const DRIVER = "driverUid";
  const future = () => Timestamp.fromMillis(Date.now() + 20 * 86400000);
  beforeEach(async () => {
    await env.withSecurityRulesDisabled(async (ctx) => {
      const f = ctx.firestore();
      const ts = Timestamp.now();
      await setDoc(doc(f, `workspaces/${DWS}`), { name: "توصيل السريع", ownerUid: ADMIN, kind: "delivery", plan: "delivery", planUntil: future(), createdAt: ts });
      await setDoc(doc(f, `workspaces/${DWS}/members/${ADMIN}`), { uid: ADMIN, role: "admin", permissions: allTrue, status: "active" });
      await setDoc(doc(f, `users/${DRIVER}`), { uid: DRIVER, username: "samir_truck", usernameNormalized: "samir_truck" });
      await setDoc(doc(f, "owners/boss@x.com"), { addedAt: ts });
    });
  });
  it("owner: a company's plan must be 'delivery'; 'free' cannot carry an end date", async () => {
    const f = env.authenticatedContext("bossUid", { email: "boss@x.com", email_verified: true }).firestore();
    const ref = doc(f, `workspaces/${DWS}`);
    await assertFails(updateDoc(ref, { plan: "free", planUntil: future(), trial: false, paidOnce: true, gift: false, updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(ref, { plan: "business", planUntil: future(), updatedAt: serverTimestamp() }));
    await assertSucceeds(updateDoc(ref, { plan: "delivery", planUntil: future(), trial: false, paidOnce: true, gift: false, updatedAt: serverTimestamp() }));
    await assertSucceeds(updateDoc(ref, { plan: "free", planUntil: null, gift: false, updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(f, "workspaces/ws1"), { plan: "delivery", planUntil: future(), updatedAt: serverTimestamp() }));
  });
  const inv = (extra = {}) => ({
    workspaceId: DWS, workspaceName: "توصيل السريع", kind: "delivery", role: "member", permissions: memberPerms,
    invitedBy: ADMIN, invitedByUsername: "ahmed_store", inviteeUid: DRIVER, inviteeUsername: "samir_truck",
    createdAt: serverTimestamp(), ...extra,
  });
  const sendInvite = (from = ADMIN, extra = {}, to = DRIVER) => {
    const f = db(from); const b = writeBatch(f);
    b.set(doc(f, `users/${to}/workspaceInvites/${DWS}`), inv(extra));
    b.set(doc(f, `workspaces/${DWS}/pendingInvites/${to}`), inv(extra));
    return b.commit();
  };
  const accept = (uid = DRIVER, username = "samir_truck", extra = {}) => {
    const f = db(uid); const b = writeBatch(f);
    b.set(doc(f, `workspaces/${DWS}/members/${uid}`), {
      uid, username, displayName: username, photoURL: null, role: "member", permissions: memberPerms,
      joinedAt: serverTimestamp(), invitedBy: ADMIN, status: "active", ...extra,
    });
    b.delete(doc(f, `users/${uid}/workspaceInvites/${DWS}`));
    b.delete(doc(f, `workspaces/${DWS}/pendingInvites/${uid}`));
    b.set(doc(f, `users/${uid}/memberships/${DWS}`), { workspaceId: DWS, workspaceName: "توصيل السريع", role: "member", joinedAt: serverTimestamp() });
    b.set(doc(f, `workspaces/${DWS}/activity/j1`), activity(uid, username, { action: "invite_accepted", entityType: "member", entityId: uid, listId: null }));
    return b.commit();
  };
  const customer = (uid, username, extra = {}) => ({
    name: "مطعم الياسمين", phone: "0555 12 34 56", address: "حي النصر، باب الزوار", notes: "", lat: 36.72, lng: 3.18,
    createdBy: uid, createdByUsername: username, createdAt: serverTimestamp(), updatedBy: uid, updatedAt: serverTimestamp(), ...extra,
  });

  it("creates a delivery company (no trial) and only as shop or delivery", async () => {
    const f = db(MEMBER);
    const mk = (data) => {
      const b = writeBatch(f);
      b.set(doc(f, `workspaces/newD`), { name: "شركة النقل", ownerUid: MEMBER, createdAt: serverTimestamp(), updatedAt: serverTimestamp(), ...data });
      b.set(doc(f, `workspaces/newD/members/${MEMBER}`), { uid: MEMBER, username: "karim_01", displayName: "karim_01", photoURL: null, role: "admin", permissions: allTrue, joinedAt: serverTimestamp(), invitedBy: null, status: "active" });
      return b.commit();
    };
    await assertFails(mk({ kind: "airline" }));
    await assertFails(mk({ kind: "delivery", plan: "delivery", planUntil: future() }));
    await assertSucceeds(mk({ kind: "delivery" }));
  });

  it("an admin invites by username; the invitee sees it and accepts with exactly that role", async () => {
    await assertSucceeds(sendInvite());
    await assertSucceeds(getDocs(collection(db(DRIVER), `users/${DRIVER}/workspaceInvites`)));
    await assertSucceeds(getDocs(collection(db(ADMIN), `workspaces/${DWS}/pendingInvites`)));
    await assertFails(accept(DRIVER, "samir_truck", { role: "admin", permissions: allTrue }));
    await assertSucceeds(accept());
    await assertSucceeds(getDoc(doc(db(DRIVER), `workspaces/${DWS}`)));
  });

  it("invitee declines; no invitation means no joining", async () => {
    await assertFails(accept());
    await assertSucceeds(sendInvite());
    const f = db(DRIVER); const b = writeBatch(f);
    b.delete(doc(f, `users/${DRIVER}/workspaceInvites/${DWS}`));
    b.delete(doc(f, `workspaces/${DWS}/pendingInvites/${DRIVER}`));
    await assertSucceeds(b.commit());
    await assertFails(accept());
  });

  it("joining must use the invitation up in the same batch", async () => {
    await assertSucceeds(sendInvite());
    const f = db(DRIVER);
    await assertFails(setDoc(doc(f, `workspaces/${DWS}/members/${DRIVER}`), {
      uid: DRIVER, username: "samir_truck", displayName: "samir_truck", photoURL: null, role: "member", permissions: memberPerms,
      joinedAt: serverTimestamp(), invitedBy: ADMIN, status: "active",
    }));
  });

  it("only admins invite, as themselves, real users who are not members yet", async () => {
    await assertFails(sendInvite(STRANGER, { invitedBy: STRANGER, invitedByUsername: "nadia" }));
    await assertFails(sendInvite(ADMIN, { invitedByUsername: "someone_else" }));
    await assertFails(sendInvite(ADMIN, { inviteeUsername: "fake_name" }));
    await assertFails(sendInvite(ADMIN, { kind: "shop" }));
    await assertFails(sendInvite(ADMIN, { inviteeUid: NEWBIE, inviteeUsername: null }, NEWBIE));
    await assertFails(sendInvite(ADMIN, { inviteeUid: ADMIN }, ADMIN));
    // the invitation needs its mirror
    await assertFails(setDoc(doc(db(ADMIN), `users/${DRIVER}/workspaceInvites/${DWS}`), inv()));
    // strangers cannot read someone else's invitations
    await assertSucceeds(sendInvite());
    await assertFails(getDocs(collection(db(STRANGER), `users/${DRIVER}/workspaceInvites`)));
    await assertFails(getDocs(collection(db(STRANGER), `workspaces/${DWS}/pendingInvites`)));
  });

  it("an invitation notification needs a real invitation", async () => {
    const note = { type: "workspaceInvite", title: "دعوة", body: "x", workspaceId: DWS, listId: null, read: false, createdAt: serverTimestamp(), senderUid: ADMIN };
    await assertFails(setDoc(doc(db(ADMIN), `users/${DRIVER}/notifications/n1`), note));
    await assertSucceeds(sendInvite());
    await assertSucceeds(setDoc(doc(db(ADMIN), `users/${DRIVER}/notifications/n1`), note));
  });

  it("members add, edit and see customers with exact location while the plan runs", async () => {
    await assertSucceeds(sendInvite());
    await assertSucceeds(accept());
    const f = db(DRIVER);
    await assertSucceeds(setDoc(doc(f, `workspaces/${DWS}/customers/c1`), customer(DRIVER, "samir_truck")));
    await assertSucceeds(setDoc(doc(db(ADMIN), `workspaces/${DWS}/customers/c2`), customer(ADMIN, "ahmed_store", { lat: null, lng: null })));
    await assertSucceeds(getDocs(collection(f, `workspaces/${DWS}/customers`)));
    await assertSucceeds(updateDoc(doc(f, `workspaces/${DWS}/customers/c2`), { lat: 36.7, lng: 3.0, updatedBy: DRIVER, updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(doc(f, `workspaces/${DWS}/customers/c2`), { createdBy: DRIVER, updatedBy: DRIVER, updatedAt: serverTimestamp() }));
    // drivers delete only their own; admins any
    await assertFails(deleteDoc(doc(f, `workspaces/${DWS}/customers/c2`)));
    await assertSucceeds(deleteDoc(doc(f, `workspaces/${DWS}/customers/c1`)));
    await assertSucceeds(deleteDoc(doc(db(ADMIN), `workspaces/${DWS}/customers/c2`)));
  });

  it("rejects bad customers, strangers and spoofed authors", async () => {
    const a = db(ADMIN);
    const at = (id) => doc(a, `workspaces/${DWS}/customers/${id}`);
    await assertFails(setDoc(at("x1"), customer(ADMIN, "ahmed_store", { name: "" })));
    await assertFails(setDoc(at("x2"), customer(ADMIN, "ahmed_store", { lat: 120 })));
    await assertFails(setDoc(at("x3"), customer(ADMIN, "ahmed_store", { lng: null })));
    await assertFails(setDoc(at("x4"), customer(MEMBER, "karim_01")));
    await assertFails(setDoc(at("x5"), customer(ADMIN, "ahmed_store", { secret: 1 })));
    await assertFails(setDoc(doc(db(STRANGER), `workspaces/${DWS}/customers/x6`), customer(STRANGER, "nadia")));
    await assertFails(getDocs(collection(db(STRANGER), `workspaces/${DWS}/customers`)));
  });

  it("customers are locked until the owner activates the delivery plan", async () => {
    await env.withSecurityRulesDisabled((ctx) => updateDoc(doc(ctx.firestore(), `workspaces/${DWS}`), { plan: "free", planUntil: null }));
    await assertFails(setDoc(doc(db(ADMIN), `workspaces/${DWS}/customers/c1`), customer(ADMIN, "ahmed_store")));
    // a shop cannot hold customers even with the delivery plan, and admins cannot self-activate
    await assertFails(updateDoc(doc(db(ADMIN), `workspaces/${DWS}`), { plan: "delivery", planUntil: future(), updatedAt: serverTimestamp() }));
    const boss = env.authenticatedContext("bossUid", { email: "boss@x.com", email_verified: true }).firestore();
    await assertSucceeds(updateDoc(doc(boss, `workspaces/${DWS}`), { plan: "delivery", planUntil: future(), gift: true, updatedAt: serverTimestamp() }));
    await assertSucceeds(setDoc(doc(db(ADMIN), `workspaces/${DWS}/customers/c1`), customer(ADMIN, "ahmed_store")));
    await env.withSecurityRulesDisabled((ctx) => updateDoc(doc(ctx.firestore(), `workspaces/${WS}`), { plan: "delivery", planUntil: future() }));
    await assertFails(setDoc(doc(db(ADMIN), `workspaces/${WS}/customers/c1`), customer(ADMIN, "ahmed_store")));
  });

  it("the company manager requests activation of the delivery plan by message", async () => {
    const f = db(ADMIN);
    await assertSucceeds(setDoc(doc(f, `support/${ADMIN}/messages/m1`), {
      from: "user", text: "نحب نفعّل شركة التوصيل", at: serverTimestamp(), request: { ws: DWS, plan: "delivery", period: "month", amount: 1490 },
    }));
    await assertFails(setDoc(doc(f, `support/${ADMIN}/messages/m2`), {
      from: "user", text: "x", at: serverTimestamp(), request: { ws: DWS, plan: "platinum", period: "month", amount: 1 },
    }));
  });

  it("a delivery company cannot start the shop trial", async () => {
    await env.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), `workspaces/${DWS}`), { name: "توصيل السريع", ownerUid: ADMIN, kind: "delivery", createdAt: Timestamp.now() }));
    const f = db(ADMIN); const b = writeBatch(f);
    b.update(doc(f, `workspaces/${DWS}`), { plan: "trader", trial: true, planUntil: Timestamp.fromMillis(Date.now() + 29 * 86400000), updatedAt: serverTimestamp() });
    b.update(doc(f, `users/${ADMIN}`), { trialUsedAt: serverTimestamp() });
    await assertFails(b.commit());
  });
});
