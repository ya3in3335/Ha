import { HttpsError, onCall } from "firebase-functions/v2/https";
import { activityDoc, activityRef, logActivity } from "../lib/activity";
import { db, ENFORCE_APP_CHECK, FieldValue, REGION, Timestamp } from "../lib/firebase";
import { requireAdmin, requireAuth, requireString, requireUsername } from "../lib/guards";
import {
  INVITE_PROBLEM_AR, InviteState, inviteProblem, isRole, parseInviteOptions, sanitizePermissions,
} from "../lib/model";
import { notifyWorkspace } from "../lib/notify";
import { generateInviteToken, hashToken, isWellFormedToken } from "../lib/tokens";

const opts = { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK };

function toState(d: FirebaseFirestore.DocumentData): InviteState {
  return {
    status: d.status,
    expiresAt: d.expiresAt ? (d.expiresAt as FirebaseFirestore.Timestamp).toDate() : null,
    maxUses: d.maxUses ?? null,
    usedCount: d.usedCount ?? 0,
  };
}

async function resolveToken(token: unknown) {
  if (!isWellFormedToken(token)) throw new HttpsError("invalid-argument", "رمز الدعوة غير صالح");
  const lookup = await db.doc(`inviteLookup/${hashToken(token)}`).get();
  if (!lookup.exists) throw new HttpsError("not-found", "الدعوة غير موجودة");
  const { workspaceId, inviteId } = lookup.data() as { workspaceId: string; inviteId: string };
  return { workspaceId, inviteId, inviteRef: db.doc(`workspaces/${workspaceId}/invitations/${inviteId}`) };
}

/** Admin creates an invitation. The raw token is returned ONCE; only its SHA-256 hash is stored. */
export const createInvitation = onCall(opts, async (req) => {
  const uid = requireAuth(req);
  const workspaceId = requireString(req.data?.workspaceId, "workspaceId", 128);
  const admin = await requireAdmin(workspaceId, uid);
  const role = isRole(req.data?.role) ? req.data.role : "member";
  const permissions = sanitizePermissions(req.data?.permissions, role);
  const { expiresInHours, maxUses } = parseInviteOptions(req.data ?? {});

  const token = generateInviteToken();
  const tokenHash = hashToken(token);
  const inviteRef = db.collection(`workspaces/${workspaceId}/invitations`).doc();
  const expiresAt = expiresInHours ? Timestamp.fromMillis(Date.now() + expiresInHours * 3600_000) : null;

  const batch = db.batch();
  batch.set(inviteRef, {
    tokenHash,
    tokenHint: token.slice(-4),
    role,
    permissions,
    createdBy: uid,
    createdByUsername: admin.username ?? null,
    createdAt: FieldValue.serverTimestamp(),
    expiresAt,
    maxUses,
    usedCount: 0,
    status: "active",
  });
  batch.set(db.doc(`inviteLookup/${tokenHash}`), { workspaceId, inviteId: inviteRef.id });
  batch.set(activityRef(workspaceId), activityDoc({
    workspaceId, actorUid: uid, actorUsername: admin.username, action: "invite_created",
    entityType: "invitation", entityId: inviteRef.id, entityName: `…${token.slice(-4)}`,
    newData: { role, maxUses, expiresAt: expiresAt?.toDate().toISOString() ?? null },
  }));
  await batch.commit();
  return { inviteId: inviteRef.id, token, expiresAt: expiresAt?.toMillis() ?? null, maxUses, role };
});

export const revokeInvitation = onCall(opts, async (req) => {
  const uid = requireAuth(req);
  const workspaceId = requireString(req.data?.workspaceId, "workspaceId", 128);
  const inviteId = requireString(req.data?.inviteId, "inviteId", 128);
  const admin = await requireAdmin(workspaceId, uid);
  const ref = db.doc(`workspaces/${workspaceId}/invitations/${inviteId}`);
  const snap = await ref.get();
  if (!snap.exists) throw new HttpsError("not-found", "الدعوة غير موجودة");
  if (snap.get("status") === "revoked") return { ok: true };
  await ref.update({ status: "revoked", revokedAt: FieldValue.serverTimestamp(), revokedBy: uid });
  await logActivity({
    workspaceId, actorUid: uid, actorUsername: admin.username ?? null, action: "invite_revoked",
    entityType: "invitation", entityId: inviteId, entityName: `…${snap.get("tokenHint") ?? ""}`,
  });
  await notifyWorkspace({
    workspaceId, type: "inviteRevoked", onlyAdmins: true, excludeUid: uid,
    title: "تم إلغاء دعوة", body: `ألغى @${admin.username} دعوة انضمام`,
  });
  return { ok: true };
});

/** Lets an invitee see what they are joining BEFORE accepting. */
export const previewInvitation = onCall(opts, async (req) => {
  const uid = requireAuth(req);
  const { workspaceId, inviteRef } = await resolveToken(req.data?.token);
  const [inv, ws, existing] = await Promise.all([
    inviteRef.get(),
    db.doc(`workspaces/${workspaceId}`).get(),
    db.doc(`workspaces/${workspaceId}/members/${uid}`).get(),
  ]);
  if (!inv.exists || !ws.exists) throw new HttpsError("not-found", "الدعوة غير موجودة");
  const problem = inviteProblem(toState(inv.data()!), new Date());
  return {
    workspaceId,
    workspaceName: ws.get("name"),
    invitedBy: inv.get("createdByUsername") ?? null,
    role: inv.get("role"),
    permissions: inv.get("permissions"),
    expiresAt: inv.get("expiresAt")?.toMillis() ?? null,
    valid: problem === null,
    problem: problem ? INVITE_PROBLEM_AR[problem] : null,
    alreadyMember: existing.exists && existing.get("status") === "active",
  };
});

/** Atomically validates the invitation and adds the caller to the workspace. */
export const acceptInvitation = onCall(opts, async (req) => {
  const uid = requireAuth(req);
  const profile = await requireUsername(uid);
  const { workspaceId, inviteId, inviteRef } = await resolveToken(req.data?.token);
  const wsRef = db.doc(`workspaces/${workspaceId}`);
  const memberRef = db.doc(`workspaces/${workspaceId}/members/${uid}`);

  const result = await db.runTransaction(async (tx) => {
    const [inv, ws, member] = await Promise.all([tx.get(inviteRef), tx.get(wsRef), tx.get(memberRef)]);
    if (!inv.exists || !ws.exists) throw new HttpsError("not-found", "الدعوة غير موجودة");
    const problem = inviteProblem(toState(inv.data()!), new Date());
    if (problem) throw new HttpsError("failed-precondition", INVITE_PROBLEM_AR[problem], { reason: problem });
    if (member.exists && member.get("status") === "active") {
      throw new HttpsError("already-exists", "أنت عضو في مساحة العمل هذه بالفعل");
    }
    const role = inv.get("role");
    const permissions = sanitizePermissions(inv.get("permissions"), role);
    const usedCount = (inv.get("usedCount") ?? 0) + 1;
    const maxUses = inv.get("maxUses") as number | null;

    tx.set(memberRef, {
      uid, username: profile.username, displayName: profile.displayName, photoURL: profile.photoURL,
      role, permissions, joinedAt: FieldValue.serverTimestamp(), invitedBy: inv.get("createdBy"), status: "active",
    });
    tx.set(db.doc(`users/${uid}/memberships/${workspaceId}`), {
      workspaceId, workspaceName: ws.get("name"), role, joinedAt: FieldValue.serverTimestamp(),
    });
    tx.update(inviteRef, {
      usedCount,
      status: maxUses != null && usedCount >= maxUses ? "exhausted" : "active",
      lastUsedAt: FieldValue.serverTimestamp(),
    });
    tx.set(activityRef(workspaceId), activityDoc({
      workspaceId, actorUid: uid, actorUsername: profile.username, action: "invite_accepted",
      entityType: "member", entityId: uid, entityName: profile.username, newData: { role, inviteId },
    }));
    return { workspaceId, workspaceName: ws.get("name") as string, role, permissions };
  });

  await notifyWorkspace({
    workspaceId, type: "inviteAccepted", onlyAdmins: true, excludeUid: uid,
    title: "عضو جديد", body: `انضم @${profile.username} إلى ${result.workspaceName}`,
  });
  return result;
});
