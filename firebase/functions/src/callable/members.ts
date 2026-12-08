import { HttpsError, onCall } from "firebase-functions/v2/https";
import { activityDoc, activityRef } from "../lib/activity";
import { db, ENFORCE_APP_CHECK, REGION } from "../lib/firebase";
import { requireAdmin, requireAuth, requireMember, requireString } from "../lib/guards";
import { isRole, sanitizePermissions } from "../lib/model";

const opts = { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK };

async function activeAdminCount(tx: FirebaseFirestore.Transaction, workspaceId: string): Promise<number> {
  const q = db.collection(`workspaces/${workspaceId}/members`).where("role", "==", "admin").where("status", "==", "active");
  return (await tx.get(q)).size;
}

/** Change a member's role and/or permissions. Never allows the workspace to lose its last admin. */
export const updateMember = onCall(opts, async (req) => {
  const uid = requireAuth(req);
  const workspaceId = requireString(req.data?.workspaceId, "workspaceId", 128);
  const targetUid = requireString(req.data?.uid, "uid", 128);
  const admin = await requireAdmin(workspaceId, uid);

  await db.runTransaction(async (tx) => {
    const ref = db.doc(`workspaces/${workspaceId}/members/${targetUid}`);
    const ws = await tx.get(db.doc(`workspaces/${workspaceId}`));
    const snap = await tx.get(ref);
    if (!snap.exists || snap.get("status") !== "active") throw new HttpsError("not-found", "العضو غير موجود");
    const currentRole = snap.get("role");
    const role = isRole(req.data?.role) ? req.data.role : currentRole;
    if (targetUid === ws.get("ownerUid") && role !== "admin") {
      throw new HttpsError("failed-precondition", "لا يمكن تغيير دور مالك مساحة العمل");
    }
    if (currentRole === "admin" && role !== "admin" && (await activeAdminCount(tx, workspaceId)) <= 1) {
      throw new HttpsError("failed-precondition", "لا يمكن إزالة آخر مسؤول في مساحة العمل");
    }
    const permissions = sanitizePermissions(req.data?.permissions ?? snap.get("permissions"), role);
    tx.update(ref, { role, permissions });
    tx.set(db.doc(`users/${targetUid}/memberships/${workspaceId}`), { role }, { merge: true });
    tx.set(activityRef(workspaceId), activityDoc({
      workspaceId, actorUid: uid, actorUsername: admin.username, action: "member_role_changed",
      entityType: "member", entityId: targetUid, entityName: snap.get("username"),
      previousData: { role: currentRole, permissions: snap.get("permissions") },
      newData: { role, permissions },
    }));
  });
  return { ok: true };
});

async function removeMembership(workspaceId: string, targetUid: string, actorUid: string, actorUsername: string | undefined, action: string) {
  await db.runTransaction(async (tx) => {
    const ref = db.doc(`workspaces/${workspaceId}/members/${targetUid}`);
    const ws = await tx.get(db.doc(`workspaces/${workspaceId}`));
    const snap = await tx.get(ref);
    if (!snap.exists) throw new HttpsError("not-found", "العضو غير موجود");
    if (snap.get("role") === "admin" && (await activeAdminCount(tx, workspaceId)) <= 1) {
      throw new HttpsError("failed-precondition", "لا يمكن إزالة آخر مسؤول في مساحة العمل");
    }
    if (action === "member_removed" && targetUid === ws.get("ownerUid")) {
      throw new HttpsError("failed-precondition", "لا يمكن إزالة مالك مساحة العمل");
    }
    tx.delete(ref);
    tx.delete(db.doc(`users/${targetUid}/memberships/${workspaceId}`));
    tx.set(activityRef(workspaceId), activityDoc({
      workspaceId, actorUid, actorUsername: actorUsername ?? null, action,
      entityType: "member", entityId: targetUid, entityName: snap.get("username"),
      previousData: { role: snap.get("role") },
    }));
  });
}

export const removeMember = onCall(opts, async (req) => {
  const uid = requireAuth(req);
  const workspaceId = requireString(req.data?.workspaceId, "workspaceId", 128);
  const targetUid = requireString(req.data?.uid, "uid", 128);
  if (targetUid === uid) throw new HttpsError("invalid-argument", "استخدم خيار مغادرة مساحة العمل");
  const admin = await requireAdmin(workspaceId, uid);
  await removeMembership(workspaceId, targetUid, uid, admin.username, "member_removed");
  return { ok: true };
});

export const leaveWorkspace = onCall(opts, async (req) => {
  const uid = requireAuth(req);
  const workspaceId = requireString(req.data?.workspaceId, "workspaceId", 128);
  const me = await requireMember(workspaceId, uid);
  await removeMembership(workspaceId, uid, uid, me.username, "member_left");
  return { ok: true };
});
