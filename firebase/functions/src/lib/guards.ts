import { CallableRequest, HttpsError } from "firebase-functions/v2/https";
import { db } from "./firebase";
import { Role } from "./model";

export function requireAuth(req: CallableRequest): string {
  if (!req.auth?.uid) throw new HttpsError("unauthenticated", "يجب تسجيل الدخول أولاً");
  return req.auth.uid;
}

export function requireString(v: unknown, field: string, max = 200): string {
  if (typeof v !== "string" || v.trim().length === 0 || v.length > max) {
    throw new HttpsError("invalid-argument", `قيمة غير صالحة: ${field}`);
  }
  return v.trim();
}

export interface MemberDoc {
  uid: string;
  role: Role;
  status: string;
  username?: string;
  displayName?: string;
  permissions?: Record<string, boolean>;
}

export async function getActiveMember(workspaceId: string, uid: string): Promise<MemberDoc | null> {
  const snap = await db.doc(`workspaces/${workspaceId}/members/${uid}`).get();
  if (!snap.exists) return null;
  const data = snap.data() as MemberDoc;
  return data.status === "active" ? data : null;
}

export async function requireMember(workspaceId: string, uid: string): Promise<MemberDoc> {
  const m = await getActiveMember(workspaceId, uid);
  if (!m) throw new HttpsError("permission-denied", "لست عضواً في مساحة العمل هذه");
  return m;
}

export async function requireAdmin(workspaceId: string, uid: string): Promise<MemberDoc> {
  const m = await requireMember(workspaceId, uid);
  if (m.role !== "admin") throw new HttpsError("permission-denied", "هذه العملية متاحة للمسؤول فقط");
  return m;
}

export async function requireUsername(uid: string): Promise<{ username: string; displayName: string; photoURL: string | null }> {
  const snap = await db.doc(`users/${uid}`).get();
  const d = snap.data();
  if (!d?.username) throw new HttpsError("failed-precondition", "يجب إنشاء اسم مستخدم أولاً");
  return { username: d.username, displayName: d.displayName ?? d.username, photoURL: d.photoURL ?? null };
}
