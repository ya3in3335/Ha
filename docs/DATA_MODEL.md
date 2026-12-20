# Data model & security

## Firestore layout

No Cloud Functions: the app runs on Firebase's free **Spark** plan. Every multi-document operation is a
client batch/transaction, and `firestore.rules` checks each part against the others with `getAfter()`
(see `ServerlessBackend.kt`). The old TypeScript functions in `firebase/functions` are kept for
reference only and are **not deployed**.

| Path | Written by | Notes |
|---|---|---|
| `users/{uid}` | owner; `username` only once, in the same batch as its `usernames/{name}` reservation | display name, notification prefs |
| `users/{uid}/fcmTokens/{token}` | client (own) | FCM registration; the Jeeb server (`/notify`) pushes to it and deletes dead tokens |
| `users/{uid}/memberships/{ws}` | the member (only while a member) / workspace admins (name & role sync) | cache for the workspace switcher; access itself is decided by `members` |
| `users/{uid}/notifications/{id}` | any active member of `workspaceId` (as `senderUid`), never to self; owner marks read / deletes | in‑app notifications; the sender then asks the Jeeb server to push them (`pushedAt` set by the server) |
| `usernames/{normalized}` | create-only, validated name, first writer wins | unique, case-insensitive username reservation |
| `invites/{sha256(token)}` | admins create/revoke; invitee bumps `usedCount` only in the batch that creates their member doc | role, permissions, expiry, maxUses, usedCount, status; raw token never stored; listing = admins only |
| `workspaces/{ws}` | creator (with their admin member doc, same batch) / admins rename | name, owner |
| `workspaces/{ws}` plan fields | `plan`, `planUntil`, `paidOnce`, `launchLocked`: billing server only. Client: one 30-day `trial` (once per user, `users/{uid}.trialUsedAt`), own `referralCode`, one `referredBy` **or** `partnerCode` before the first payment | effective plan = `plan` while `planUntil` > now, else free |
| `referralCodes/{code}` | admin of `ws`, with `workspaces/{ws}.referralCode` (same batch) | `{ws, createdBy}` |
| `partners/{code}` (+ `/earnings/{id}`) | app owner (admin app) / billing server | `{name, rate, active}`, commissions; owner marks `paid` |
| `config/billing` | app owner (admin app); readable when signed in | prices (DZD + `pricesUsd` in cents), launch places, partner discount, `sale`, `promo`, `whatsapp`, `usdEnabled`, `baridi{name,rip,note}`, `serverUrl` (Jeeb server, written by `scripts/cloudshell-server.sh`) |
| `payments/{id}` | billing server / app owner (activation after a message `msg_<time>_<ws>`) | one per paid activation (Chargily, Paddle or manual) |
| `support/{uid}` (+ `/messages/{id}`) | the user (own thread, `from: user`, optional activation `request` for a shop they administer); the owner replies (`from: owner`) | in-app support chat; `unreadOwner` / `unreadUser` |
| `paymentRequests/{id}` | shop admin creates (`status: pending`, exact fields); only the app owner confirms/rejects | manual BaridiMob/CCP transfer with its reference |
| `ownerDevices/{token}` | the app owner (admin app), `{token, email, updatedAt}` | phones that get "a customer wrote" pushes |
| `owners/{email}` | never by clients (only `scripts/cloudshell-admin.sh` via gcloud) | app owners; a verified Google email listed here gets owner powers in the rules |
| `workspaces/{ws}/members/{uid}` | founder (admin) or invitee (exact invited role, valid invite); admins change roles/remove | the owner always stays admin and can't be removed or leave → never zero admins |
| `workspaces/{ws}` `kind` | creator only, fixed: `shop` (default) or `delivery` | a delivery company gets no trial; its owner activates plan `delivery` from the admin app after a message |
| `users/{uid}/workspaceInvites/{ws}` | an admin of `ws` (as themselves) for a user with a username who isn't a member yet, with its mirror in the same batch; the invitee or an admin deletes it | invitation **by username**: `{workspaceId, workspaceName, kind, role, permissions, invitedBy, invitedByUsername, inviteeUid, inviteeUsername, createdAt}`; read by the invitee or admins |
| `workspaces/{ws}/pendingInvites/{uid}` | same batch as the invitation above | lets admins list invitations still waiting for an answer |
| `workspaces/{ws}/members/{uid}` (accept by username) | the invitee, with exactly the invited role/permissions, and only in the batch that deletes the invitation and its mirror | `joinsByUsernameInvite` in the rules |
| `workspaces/{ws}/customers/{id}` | any active member while the company's `delivery` plan runs (`kind == delivery`, `plan == delivery`, `planUntil` > now); `created*` never change; delete = creator or admin | `{name, phone, address, notes, lat, lng, createdBy, createdByUsername, createdAt, updatedBy, updatedAt}`; `lat`/`lng` both null or both in range |
| `workspaces/{ws}/activity/{id}` | the acting member, as themselves; append-only | audit log |
| `workspaces/{ws}/branches/{id}` | client, rules-validated | name, description, order |
| `workspaces/{ws}/lists/{id}` | client, rules-validated | title, dates, branchIds, notes, status, archived |
| `workspaces/{ws}/lists/{id}/items/{id}` | client, rules-validated | name, quantity, unit, branchId, priority, status, receivedQuantity, remainingQuantity |

Every client-written document carries `version`, `updatedBy`, `updatedAt`. Rules require
`updatedBy == request.auth.uid`, `updatedAt == request.time`, `version == old + 1`, a strict field
schema, and the right role/permission.

## Permissions

`createLists, editLists, addItems, editItems, deleteItems, updateStatus, manageBranches, viewActivity`.
Admins hold all of them implicitly. Member defaults: `createLists, addItems, updateStatus`.
The owner is always an admin: they can't be demoted, removed, or leave, so a workspace never loses its last admin.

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
