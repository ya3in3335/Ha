import { logger } from "firebase-functions/v2";
import { onDocumentWrittenWithAuthContext } from "firebase-functions/v2/firestore";
import { diffFields, logActivity } from "../lib/activity";
import { db, REGION } from "../lib/firebase";
import { notifyWorkspace } from "../lib/notify";

type Data = Record<string, unknown> | undefined;

/** Actor = authenticated client that made the write; falls back to the doc's updatedBy stamp. */
function actorOf(authType: string | undefined, authId: string | undefined, after: Data): string | null {
  if (authType === "app_user" && authId) return authId;
  return (after?.updatedBy as string | undefined) ?? null;
}

const ITEM_STATUS_AR: Record<string, string> = {
  not_ordered: "لم يتم طلبها", ordered: "تم إرسال الطلب", preparing: "قيد التجهيز",
  partial: "تم إحضار جزء", received: "تم الإحضار", unavailable: "غير متوفرة", cancelled: "ملغاة",
};

// ── branches ────────────────────────────────────────────────────────────────
export const onBranchWritten = onDocumentWrittenWithAuthContext(
  { document: "workspaces/{ws}/branches/{branchId}", region: REGION },
  async (event) => {
    const before = event.data?.before.data();
    const after = event.data?.after.data();
    const { ws, branchId } = event.params;
    const actorUid = actorOf(event.authType, event.authId, after);
    const action = !before ? "branch_created" : !after ? "branch_deleted" : "branch_updated";
    const diff = diffFields(before, after);
    if (action === "branch_updated" && diff.keys.length === 0) return;
    await logActivity({
      workspaceId: ws, actorUid, action, entityType: "branch", entityId: branchId,
      entityName: (after?.name ?? before?.name) as string,
      previousData: before ? diff.previous : null, newData: after ? diff.next : null,
    });
  },
);

// ── lists ───────────────────────────────────────────────────────────────────
export const onListWritten = onDocumentWrittenWithAuthContext(
  { document: "workspaces/{ws}/lists/{listId}", region: REGION },
  async (event) => {
    const before = event.data?.before.data();
    const after = event.data?.after.data();
    const { ws, listId } = event.params;
    const actorUid = actorOf(event.authType, event.authId, after);
    const title = (after?.title ?? before?.title) as string;
    const listRef = db.doc(`workspaces/${ws}/lists/${listId}`);

    if (!after) {
      // List deleted → remove its items subcollection server-side.
      await db.recursiveDelete(listRef.collection("items"));
      await logActivity({ workspaceId: ws, actorUid, action: "list_deleted", entityType: "list", entityId: listId, entityName: title });
      return;
    }
    if (!before) {
      await logActivity({ workspaceId: ws, actorUid, action: "list_created", entityType: "list", entityId: listId, entityName: title, listId });
      await notifyWorkspace({
        workspaceId: ws, type: "listCreated", excludeUid: actorUid, listId,
        title: "قائمة جديدة", body: `تم إنشاء قائمة «${title}»`,
      });
      return;
    }

    const diff = diffFields(before, after);
    if (diff.keys.length === 0) return;

    if (diff.keys.includes("archived")) {
      // Propagate archive flag to items so the active-items collection-group query stays small.
      const items = await listRef.collection("items").get();
      const writer = db.bulkWriter();
      items.docs.forEach((d) => writer.update(d.ref, { listArchived: after.archived === true }));
      await writer.close();
    }

    const action = diff.keys.includes("archived")
      ? (after.archived ? "list_archived" : "list_unarchived")
      : diff.keys.includes("status") && after.status === "completed" ? "list_completed" : "list_updated";

    await logActivity({
      workspaceId: ws, actorUid, action, entityType: "list", entityId: listId, entityName: title, listId,
      previousData: diff.previous, newData: diff.next,
    });

    if (action === "list_completed") {
      await notifyWorkspace({ workspaceId: ws, type: "listCompleted", excludeUid: actorUid, listId, title: "تم إتمام الطلب", body: `اكتملت قائمة «${title}»` });
    } else if (action === "list_updated") {
      await notifyWorkspace({ workspaceId: ws, type: "listUpdated", excludeUid: actorUid, listId, title: "تعديل قائمة", body: `تم تعديل قائمة «${title}»` });
    }
  },
);

// ── items ───────────────────────────────────────────────────────────────────
export const onItemWritten = onDocumentWrittenWithAuthContext(
  { document: "workspaces/{ws}/lists/{listId}/items/{itemId}", region: REGION },
  async (event) => {
    const before = event.data?.before.data();
    const after = event.data?.after.data();
    const { ws, listId, itemId } = event.params;
    const diff = diffFields(before, after);

    // Server-side bookkeeping writes (archive propagation) are not user activity.
    if (before && after && diff.keys.every((k) => k === "listArchived")) return;
    // Items removed as part of a list deletion are covered by list_deleted.
    if (!after) {
      const listExists = (await db.doc(`workspaces/${ws}/lists/${listId}`).get()).exists;
      if (!listExists) return;
    }

    const actorUid = actorOf(event.authType, event.authId, after);
    const name = (after?.name ?? before?.name) as string;
    let action: string;
    if (!before) action = "item_added";
    else if (!after) action = "item_deleted";
    else if (diff.keys.includes("status") || diff.keys.includes("receivedQuantity")) action = "item_status_changed";
    else if (diff.keys.includes("quantity")) action = "item_quantity_changed";
    else action = "item_updated";

    if (before && after && diff.keys.length === 0) return;

    await logActivity({
      workspaceId: ws, actorUid, action, entityType: "item", entityId: itemId, entityName: name, listId,
      previousData: before ? diff.previous : null, newData: after ? diff.next : null,
    });

    try {
      const listTitle = (await db.doc(`workspaces/${ws}/lists/${listId}`).get()).get("title") ?? "";
      if (action === "item_added") {
        await notifyWorkspace({ workspaceId: ws, type: "itemAdded", excludeUid: actorUid, listId, title: "سلعة جديدة", body: `أضيفت «${name}» إلى «${listTitle}»` });
      } else if (action === "item_status_changed" && after) {
        const s = ITEM_STATUS_AR[after.status as string] ?? after.status;
        await notifyWorkspace({ workspaceId: ws, type: "itemStatusChanged", excludeUid: actorUid, listId, title: `«${name}»: ${s}`, body: `في قائمة «${listTitle}»` });
      }
    } catch (e) {
      logger.warn("notification failed", e);
    }
  },
);
