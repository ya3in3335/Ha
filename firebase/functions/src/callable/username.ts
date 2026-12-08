import { HttpsError, onCall } from "firebase-functions/v2/https";
import { db, ENFORCE_APP_CHECK, FieldValue, REGION } from "../lib/firebase";
import { requireAuth } from "../lib/guards";
import { normalizeUsername, USERNAME_ERROR_AR, validateUsername } from "../lib/model";

/**
 * Atomically reserves a globally-unique, case-insensitive username for the caller.
 * usernames/{normalized} acts as a unique index; the transaction guarantees that two
 * concurrent callers can never both obtain the same name.
 */
export const claimUsername = onCall({ region: REGION, enforceAppCheck: ENFORCE_APP_CHECK }, async (req) => {
  const uid = requireAuth(req);
  const raw = (req.data?.username ?? "") as string;
  const error = validateUsername(raw);
  if (error) throw new HttpsError("invalid-argument", USERNAME_ERROR_AR[error], { reason: error });

  const display = String(raw).trim();
  const normalized = normalizeUsername(display);
  const nameRef = db.doc(`usernames/${normalized}`);
  const userRef = db.doc(`users/${uid}`);

  await db.runTransaction(async (tx) => {
    const [nameSnap, userSnap] = await Promise.all([tx.get(nameRef), tx.get(userRef)]);
    const existing = userSnap.get("username") as string | undefined;
    if (existing) {
      if (normalizeUsername(existing) === normalized) return; // idempotent retry
      throw new HttpsError("failed-precondition", "لديك اسم مستخدم بالفعل ولا يمكن تغييره");
    }
    if (nameSnap.exists && nameSnap.get("uid") !== uid) {
      throw new HttpsError("already-exists", "اسم المستخدم محجوز، اختر اسماً آخر", { reason: "taken" });
    }
    const token = req.auth!.token;
    tx.set(nameRef, { uid, username: display, createdAt: FieldValue.serverTimestamp() });
    tx.set(
      userRef,
      {
        uid,
        email: token.email ?? null,
        displayName: userSnap.get("displayName") ?? token.name ?? display,
        photoURL: userSnap.get("photoURL") ?? token.picture ?? null,
        username: display,
        usernameNormalized: normalized,
        createdAt: userSnap.get("createdAt") ?? FieldValue.serverTimestamp(),
        lastLoginAt: FieldValue.serverTimestamp(),
      },
      { merge: true },
    );
  });
  return { username: display, usernameNormalized: normalized };
});

/** Cheap availability check for live feedback while typing (final check is the transaction above). */
export const checkUsername = onCall({ region: REGION, enforceAppCheck: ENFORCE_APP_CHECK }, async (req) => {
  requireAuth(req);
  const error = validateUsername(req.data?.username);
  if (error) return { available: false, reason: error, message: USERNAME_ERROR_AR[error] };
  const snap = await db.doc(`usernames/${normalizeUsername(String(req.data.username))}`).get();
  return snap.exists
    ? { available: false, reason: "taken", message: "اسم المستخدم محجوز" }
    : { available: true, reason: null, message: "الاسم متاح" };
});
