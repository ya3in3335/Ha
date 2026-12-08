import { HttpsError, onCall } from "firebase-functions/v2/https";
import { activityDoc, activityRef } from "../lib/activity";
import { db, ENFORCE_APP_CHECK, FieldValue, REGION } from "../lib/firebase";
import { requireAdmin, requireAuth, requireString, requireUsername } from "../lib/guards";
import { ADMIN_PERMISSIONS, validateWorkspaceName } from "../lib/model";

const MAX_OWNED_WORKSPACES = 20;

export const createWorkspace = onCall({ region: REGION, enforceAppCheck: ENFORCE_APP_CHECK }, async (req) => {
  const uid = requireAuth(req);
  const name = validateWorkspaceName(req.data?.name);
  if (!name) throw new HttpsError("invalid-argument", "اسم مساحة العمل يجب أن يكون بين 2 و60 حرفاً");
  const profile = await requireUsername(uid);

  const owned = await db.collection("workspaces").where("ownerUid", "==", uid).count().get();
  if (owned.data().count >= MAX_OWNED_WORKSPACES) {
    throw new HttpsError("resource-exhausted", "وصلت إلى الحد الأقصى لعدد مساحات العمل");
  }

  const wsRef = db.collection("workspaces").doc();
  const batch = db.batch();
  batch.set(wsRef, {
    name,
    ownerUid: uid,
    createdAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp(),
  });
  batch.set(wsRef.collection("members").doc(uid), {
    uid,
    username: profile.username,
    displayName: profile.displayName,
    photoURL: profile.photoURL,
    role: "admin",
    permissions: ADMIN_PERMISSIONS,
    joinedAt: FieldValue.serverTimestamp(),
    invitedBy: null,
    status: "active",
  });
  batch.set(db.doc(`users/${uid}/memberships/${wsRef.id}`), {
    workspaceId: wsRef.id,
    workspaceName: name,
    role: "admin",
    joinedAt: FieldValue.serverTimestamp(),
  });
  batch.set(
    activityRef(wsRef.id),
    activityDoc({
      workspaceId: wsRef.id, actorUid: uid, actorUsername: profile.username,
      action: "workspace_created", entityType: "workspace", entityId: wsRef.id, entityName: name,
    }),
  );
  await batch.commit();
  return { workspaceId: wsRef.id, name };
});

export const renameWorkspace = onCall({ region: REGION, enforceAppCheck: ENFORCE_APP_CHECK }, async (req) => {
  const uid = requireAuth(req);
  const workspaceId = requireString(req.data?.workspaceId, "workspaceId", 128);
  const name = validateWorkspaceName(req.data?.name);
  if (!name) throw new HttpsError("invalid-argument", "اسم مساحة العمل يجب أن يكون بين 2 و60 حرفاً");
  const admin = await requireAdmin(workspaceId, uid);

  const wsRef = db.doc(`workspaces/${workspaceId}`);
  const prev = (await wsRef.get()).get("name");
  const members = await wsRef.collection("members").get();
  const writer = db.bulkWriter();
  writer.update(wsRef, { name, updatedAt: FieldValue.serverTimestamp() });
  members.docs.forEach((m) => writer.set(db.doc(`users/${m.id}/memberships/${workspaceId}`), { workspaceName: name }, { merge: true }));
  writer.set(activityRef(workspaceId), activityDoc({
    workspaceId, actorUid: uid, actorUsername: admin.username, action: "workspace_renamed",
    entityType: "workspace", entityId: workspaceId, entityName: name,
    previousData: { name: prev }, newData: { name },
  }));
  await writer.close();
  return { name };
});
