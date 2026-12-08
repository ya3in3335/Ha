# Data model & security

## Firestore layout

| Path | Written by | Notes |
|---|---|---|
| `users/{uid}` | client (own profile fields only) / functions (`username`) | display name, notification prefs |
| `users/{uid}/fcmTokens/{token}` | client (own) | FCM registration |
| `users/{uid}/memberships/{ws}` | **functions only** | mirror of membership for fast workspace listing |
| `users/{uid}/notifications/{id}` | functions create; client may mark read / delete own | in‑app notifications |
| `usernames/{normalized}` | **functions only** (`claimUsername`, transaction) | unique, case-insensitive username reservation |
| `inviteLookup/{sha256(token)}` | **functions only** | maps hashed token → invitation; raw token never stored |
| `workspaces/{ws}` | functions | name, owner |
| `workspaces/{ws}/members/{uid}` | **functions only** | role (`admin`/`member`) + permission keys |
| `workspaces/{ws}/invitations/{id}` | **functions only** | role, permissions, expiry, maxUses, usedCount, status |
| `workspaces/{ws}/activity/{id}` | **functions only** (triggers) | immutable audit log |
| `workspaces/{ws}/branches/{id}` | client, rules-validated | name, description, order |
| `workspaces/{ws}/lists/{id}` | client, rules-validated | title, dates, branchIds, notes, status, archived |
| `workspaces/{ws}/lists/{id}/items/{id}` | client, rules-validated | name, quantity, unit, branchId, priority, status, receivedQuantity, remainingQuantity |

Every client-written document carries `version`, `updatedBy`, `updatedAt`. Rules require
`updatedBy == request.auth.uid`, `updatedAt == request.time`, `version == old + 1`, a strict field
schema, and the right role/permission.

## Permissions

`createLists, editLists, addItems, editItems, deleteItems, updateStatus, manageBranches, viewActivity`.
Admins hold all of them implicitly. Member defaults: `createLists, addItems, updateStatus`.
The last admin can't be demoted or removed; the owner can't be removed.

## Wire values

- List status: `open, in_progress, completed, cancelled`
- Item status: `not_ordered, ordered, preparing, partial, received, unavailable, cancelled`
- Priority: `normal, important, urgent`

## Offline & sync

- **Room is the single source of truth for the UI.** Firestore uses a memory cache only.
- A local edit writes the Room row **and** a `PendingOp` outbox row in one transaction.
- `SyncWorker` (WorkManager, network-constrained, unique work) drains the outbox FIFO. Each op runs
  in a Firestore transaction: field-level merge onto the server copy, version bump, and
  `remainingQuantity` recomputed from the merged state. An op leaves the outbox only after the
  server commit succeeds.
- Transient errors retry with backoff. Permanent errors (permission denied, validation) drop the
  op, record a `SyncFailure` shown to the user, and refetch server truth.
- An edit to a document deleted remotely is dropped and the user is told.
- Snapshot listeners (`WorkspaceSyncManager`) write server data into Room but never overwrite a
  document that still has pending local ops.
