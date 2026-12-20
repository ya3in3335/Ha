package com.jeeb.app.data.remote

object FirestorePaths {
    fun user(uid: String) = "users/$uid"
    fun memberships(uid: String) = "users/$uid/memberships"
    fun notifications(uid: String) = "users/$uid/notifications"
    fun fcmToken(uid: String, token: String) = "users/$uid/fcmTokens/$token"
    fun username(normalized: String) = "usernames/$normalized"
    fun workspace(ws: String) = "workspaces/$ws"
    fun members(ws: String) = "workspaces/$ws/members"
    fun branches(ws: String) = "workspaces/$ws/branches"
    fun branch(ws: String, id: String) = "workspaces/$ws/branches/$id"
    fun lists(ws: String) = "workspaces/$ws/lists"
    fun list(ws: String, id: String) = "workspaces/$ws/lists/$id"
    fun items(ws: String, listId: String) = "workspaces/$ws/lists/$listId/items"
    fun item(ws: String, listId: String, id: String) = "workspaces/$ws/lists/$listId/items/$id"
    fun invitations(ws: String) = "workspaces/$ws/invitations"
    fun activity(ws: String) = "workspaces/$ws/activity"
    fun workspaceInvites(uid: String) = "users/$uid/workspaceInvites"
    fun pendingInvites(ws: String) = "workspaces/$ws/pendingInvites"
    fun customers(ws: String) = "workspaces/$ws/customers"
    const val INVITES = "invites"
}
