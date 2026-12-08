import { db, FieldValue } from "./firebase";

export type EntityType = "workspace" | "member" | "invitation" | "branch" | "list" | "item";

export interface ActivityInput {
  workspaceId: string;
  actorUid: string | null;
  actorUsername?: string | null;
  action: string;
  entityType: EntityType;
  entityId: string;
  entityName?: string | null;
  listId?: string | null;
  previousData?: Record<string, unknown> | null;
  newData?: Record<string, unknown> | null;
}

export function activityDoc(input: ActivityInput) {
  return {
    actorUid: input.actorUid ?? null,
    actorUsername: input.actorUsername ?? null,
    action: input.action,
    entityType: input.entityType,
    entityId: input.entityId,
    entityName: input.entityName ?? null,
    listId: input.listId ?? null,
    previousData: input.previousData ?? null,
    newData: input.newData ?? null,
    createdAt: FieldValue.serverTimestamp(),
  };
}

export function activityRef(workspaceId: string) {
  return db.collection(`workspaces/${workspaceId}/activity`).doc();
}

export async function logActivity(input: ActivityInput): Promise<void> {
  if (input.actorUid && input.actorUsername === undefined) {
    const m = await db.doc(`workspaces/${input.workspaceId}/members/${input.actorUid}`).get();
    input.actorUsername = (m.get("username") as string | undefined) ?? null;
  }
  await activityRef(input.workspaceId).set(activityDoc(input));
}

const BOOKKEEPING = new Set(["updatedAt", "updatedBy", "version", "createdAt", "createdBy", "statusUpdatedAt", "statusUpdatedBy"]);

/** Returns only the business fields that changed, as {previous, next}. Timestamps are stringified. */
export function diffFields(
  before: Record<string, unknown> | undefined,
  after: Record<string, unknown> | undefined,
): { previous: Record<string, unknown>; next: Record<string, unknown>; keys: string[] } {
  const previous: Record<string, unknown> = {};
  const next: Record<string, unknown> = {};
  const keys = new Set([...Object.keys(before ?? {}), ...Object.keys(after ?? {})]);
  const changed: string[] = [];
  for (const k of keys) {
    if (BOOKKEEPING.has(k)) continue;
    const a = normalize(before?.[k]);
    const b = normalize(after?.[k]);
    if (JSON.stringify(a) !== JSON.stringify(b)) {
      previous[k] = a ?? null;
      next[k] = b ?? null;
      changed.push(k);
    }
  }
  return { previous, next, keys: changed };
}

function normalize(v: unknown): unknown {
  if (v && typeof v === "object" && "toDate" in (v as object) && typeof (v as { toDate: unknown }).toDate === "function") {
    return (v as { toDate: () => Date }).toDate().toISOString();
  }
  return v;
}
