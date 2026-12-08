package com.jeeb.app.data.remote

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.jeeb.app.data.local.ActivityEntity
import com.jeeb.app.data.local.BranchEntity
import com.jeeb.app.data.local.ItemEntity
import com.jeeb.app.data.local.ListEntity
import com.jeeb.app.data.local.MemberEntity
import com.jeeb.app.data.local.MembershipEntity
import com.jeeb.app.data.local.NotificationEntity
import com.jeeb.app.domain.model.Invitation
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Role
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Server timestamps are null in local snapshots until acknowledged → fall back to "now".
private fun DocumentSnapshot.millis(field: String): Long? = getTimestamp(field)?.toDate()?.time
private fun DocumentSnapshot.millisOrNow(field: String): Long = millis(field) ?: System.currentTimeMillis()
private fun DocumentSnapshot.str(field: String): String = getString(field) ?: ""
private fun DocumentSnapshot.num(field: String): Double = (get(field) as? Number)?.toDouble() ?: 0.0

fun DocumentSnapshot.toMembership(ownerUid: String) = MembershipEntity(
    ownerUid = ownerUid, workspaceId = id, workspaceName = str("workspaceName"), role = str("role"),
)

@Suppress("UNCHECKED_CAST")
fun DocumentSnapshot.toMember(workspaceId: String): MemberEntity {
    val perms = (get("permissions") as? Map<String, Any?>).orEmpty()
    return MemberEntity(
        workspaceId = workspaceId, uid = id, username = str("username"), displayName = getString("displayName"),
        photoUrl = getString("photoURL"), role = str("role"),
        permissions = perms.filterValues { it == true }.keys.joinToString(","),
        joinedAt = millis("joinedAt"),
    )
}

fun DocumentSnapshot.toBranch(workspaceId: String) = BranchEntity(
    id = id, workspaceId = workspaceId, name = str("name"), description = str("description"),
    sortOrder = (getLong("order") ?: 0L).toInt(), createdBy = str("createdBy"),
    version = getLong("version") ?: 1L, pendingSync = false,
)

@Suppress("UNCHECKED_CAST")
fun DocumentSnapshot.toList(workspaceId: String) = ListEntity(
    id = id, workspaceId = workspaceId, title = str("title"), description = str("description"), notes = str("notes"),
    createdBy = str("createdBy"), createdAt = millisOrNow("createdAt"), requiredDate = millis("requiredDate"),
    status = str("status"), archived = getBoolean("archived") ?: false,
    branchIds = (get("branchIds") as? List<String>).orEmpty(), updatedAt = millisOrNow("updatedAt"),
    version = getLong("version") ?: 1L, pendingSync = false,
)

fun DocumentSnapshot.toItem() = ItemEntity(
    id = id, workspaceId = str("workspaceId"), listId = str("listId"), name = str("name"),
    description = str("description"), quantity = num("quantity"), unit = str("unit"), branchId = str("branchId"),
    notes = str("notes"), priority = str("priority"), status = str("status"), receivedQuantity = num("receivedQuantity"),
    createdBy = str("createdBy"), createdAt = millisOrNow("createdAt"), updatedBy = getString("updatedBy"),
    updatedAt = millisOrNow("updatedAt"), statusUpdatedBy = getString("statusUpdatedBy"),
    statusUpdatedAt = millis("statusUpdatedAt"), listArchived = getBoolean("listArchived") ?: false,
    version = getLong("version") ?: 1L, pendingSync = false,
)

@Suppress("UNCHECKED_CAST")
fun DocumentSnapshot.toActivity(workspaceId: String) = ActivityEntity(
    id = id, workspaceId = workspaceId, actorUid = getString("actorUid"), actorUsername = getString("actorUsername"),
    action = str("action"), entityType = str("entityType"), entityId = str("entityId"),
    entityName = getString("entityName"), listId = getString("listId"),
    previousJson = (get("previousData") as? Map<String, Any?>)?.let { toJsonString(it) },
    newJson = (get("newData") as? Map<String, Any?>)?.let { toJsonString(it) },
    createdAt = millisOrNow("createdAt"),
)

fun DocumentSnapshot.toNotification(ownerUid: String) = NotificationEntity(
    id = id, ownerUid = ownerUid, type = str("type"), title = str("title"), body = str("body"),
    workspaceId = getString("workspaceId"), listId = getString("listId"), read = getBoolean("read") ?: false,
    createdAt = millisOrNow("createdAt"),
)

@Suppress("UNCHECKED_CAST")
fun DocumentSnapshot.toInvitation() = Invitation(
    id = id, role = Role.from(getString("role")),
    permissions = Permission.fromMap((get("permissions") as? Map<String, Boolean>)),
    createdByUsername = getString("createdByUsername"), createdAt = millis("createdAt"),
    expiresAt = millis("expiresAt"), maxUses = getLong("maxUses")?.toInt(),
    usedCount = (getLong("usedCount") ?: 0L).toInt(), status = str("status"), tokenHint = getString("tokenHint"),
)

// ── generic JSON helpers for activity previous/new data ─────────────────────
private fun anyToJson(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is String -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is Timestamp -> JsonPrimitive(v.toDate().time)
    is Map<*, *> -> JsonObject(v.entries.associate { it.key.toString() to anyToJson(it.value) })
    is List<*> -> JsonArray(v.map { anyToJson(it) })
    else -> JsonPrimitive(v.toString())
}

fun toJsonString(map: Map<String, Any?>): String = anyToJson(map).toString()

fun jsonToMap(json: String?): Map<String, Any?>? = json?.let {
    runCatching { (Json.parseToJsonElement(it) as JsonObject).mapValues { (_, v) -> plain(v) } }.getOrNull()
}

private fun plain(e: JsonElement): Any? = when (e) {
    is JsonNull -> null
    is JsonPrimitive -> if (e.isString) e.content else e.content.toBooleanStrictOrNull() ?: e.content.toDoubleOrNull() ?: e.content
    is JsonArray -> e.map { plain(it) }
    is JsonObject -> e.mapValues { plain(it.value) }
}
