import { logger } from "firebase-functions/v2";
import { db, FieldValue, messaging } from "./firebase";

export type NotificationType =
  | "listCreated"
  | "itemAdded"
  | "listUpdated"
  | "listCompleted"
  | "inviteAccepted"
  | "inviteRevoked"
  | "itemStatusChanged";

export interface NotifyInput {
  workspaceId: string;
  type: NotificationType;
  title: string;
  body: string;
  excludeUid?: string | null;
  onlyAdmins?: boolean;
  listId?: string | null;
}

/**
 * Sends an in-app notification (users/{uid}/notifications) and an FCM push to every
 * active workspace member who has this notification type enabled.
 */
export async function notifyWorkspace(input: NotifyInput): Promise<void> {
  let q = db.collection(`workspaces/${input.workspaceId}/members`).where("status", "==", "active");
  if (input.onlyAdmins) q = q.where("role", "==", "admin");
  const members = await q.get();
  const recipients = members.docs.map((d) => d.id).filter((uid) => uid !== input.excludeUid);
  if (recipients.length === 0) return;

  const userSnaps = await db.getAll(...recipients.map((uid) => db.doc(`users/${uid}`)));
  const allowed = userSnaps
    .filter((s) => {
      const prefs = (s.get("notificationPrefs") ?? {}) as Record<string, boolean>;
      return prefs.enabled !== false && prefs[input.type] !== false;
    })
    .map((s) => s.id);
  if (allowed.length === 0) return;

  const batch = db.batch();
  for (const uid of allowed) {
    batch.set(db.collection(`users/${uid}/notifications`).doc(), {
      type: input.type,
      title: input.title,
      body: input.body,
      workspaceId: input.workspaceId,
      listId: input.listId ?? null,
      read: false,
      createdAt: FieldValue.serverTimestamp(),
    });
  }
  await batch.commit();

  const tokenSnaps = await Promise.all(allowed.map((uid) => db.collection(`users/${uid}/fcmTokens`).get()));
  const tokenRefs = tokenSnaps.flatMap((s) => s.docs);
  if (tokenRefs.length === 0) return;
  const tokens = tokenRefs.map((d) => d.id);

  for (let i = 0; i < tokens.length; i += 500) {
    const chunk = tokens.slice(i, i + 500);
    const res = await messaging.sendEachForMulticast({
      tokens: chunk,
      notification: { title: input.title, body: input.body },
      data: { type: input.type, workspaceId: input.workspaceId, listId: input.listId ?? "" },
      android: { priority: "high", notification: { channelId: "jeeb_updates" } },
    });
    // Remove tokens FCM reports as permanently invalid.
    const stale: Promise<unknown>[] = [];
    res.responses.forEach((r, idx) => {
      const code = r.error?.code;
      if (code === "messaging/registration-token-not-registered" || code === "messaging/invalid-registration-token") {
        stale.push(tokenRefs[i + idx].ref.delete());
      }
    });
    await Promise.all(stale);
    if (res.failureCount > 0) logger.info(`FCM: ${res.failureCount} failures for ${input.type}`);
  }
}
