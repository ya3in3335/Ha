package com.jeeb.app.data.local

import com.jeeb.app.domain.model.Branch
import com.jeeb.app.domain.model.Item
import com.jeeb.app.domain.model.ItemStatus
import com.jeeb.app.domain.model.ListStatus
import com.jeeb.app.domain.model.Member
import com.jeeb.app.domain.model.Membership
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Priority
import com.jeeb.app.domain.model.Role
import com.jeeb.app.domain.model.ShoppingList

fun MembershipEntity.toDomain() = Membership(workspaceId, workspaceName, Role.from(role))

fun MemberEntity.toDomain() = Member(
    uid = uid, username = username, displayName = displayName, photoUrl = photoUrl,
    role = Role.from(role),
    permissions = permissions.split(',').mapNotNull { k -> Permission.entries.firstOrNull { it.key == k } }.toSet(),
    joinedAt = joinedAt,
)

fun BranchEntity.toDomain() = Branch(id, workspaceId, name, description, sortOrder, createdBy, pendingSync)

fun ListEntity.toDomain() = ShoppingList(
    id = id, workspaceId = workspaceId, title = title, description = description, notes = notes,
    createdBy = createdBy, createdAt = createdAt, requiredDate = requiredDate, status = ListStatus.from(status),
    archived = archived, branchIds = branchIds, updatedAt = updatedAt, pendingSync = pendingSync,
)

fun ItemEntity.toDomain() = Item(
    id = id, workspaceId = workspaceId, listId = listId, name = name, description = description,
    quantity = quantity, unit = unit, branchId = branchId, notes = notes, priority = Priority.from(priority),
    status = ItemStatus.from(status), receivedQuantity = receivedQuantity, createdBy = createdBy,
    createdAt = createdAt, updatedBy = updatedBy, updatedAt = updatedAt, statusUpdatedBy = statusUpdatedBy,
    statusUpdatedAt = statusUpdatedAt, pendingSync = pendingSync,
)
