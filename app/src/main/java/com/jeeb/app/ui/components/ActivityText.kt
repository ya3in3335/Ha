package com.jeeb.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.ui.graphics.vector.ImageVector
import com.jeeb.app.domain.model.Activity
import com.jeeb.app.domain.model.ItemStatus
import com.jeeb.app.domain.model.ListStatus
import com.jeeb.app.domain.model.Quantities
import com.jeeb.app.domain.model.Role

object ActivityText {
    fun icon(a: Activity): ImageVector = when (a.action) {
        "list_created" -> Icons.AutoMirrored.Outlined.PlaylistAdd
        "list_archived", "list_unarchived" -> Icons.Outlined.Archive
        "list_completed" -> Icons.Outlined.TaskAlt
        "item_added" -> Icons.Outlined.Inventory2
        "item_status_changed" -> Icons.Outlined.TaskAlt
        "branch_created", "branch_updated" -> Icons.Outlined.Category
        "invite_created" -> Icons.Outlined.Link
        "invite_revoked" -> Icons.Outlined.LinkOff
        "invite_accepted" -> Icons.Outlined.PersonAdd
        "member_removed", "member_left" -> Icons.Outlined.PersonRemove
        "member_role_changed" -> Icons.Outlined.ManageAccounts
        else -> if (a.action.endsWith("_deleted")) Icons.Outlined.DeleteOutline else if (a.action.endsWith("_updated") || a.action.endsWith("_changed")) Icons.Outlined.Edit else Icons.Outlined.History
    }

    fun describe(a: Activity): String {
        val who = a.actorUsername?.let { "@$it" } ?: "مستخدم"
        val what = a.entityName?.let { "«$it»" } ?: ""
        return when (a.action) {
            "workspace_created" -> "$who أنشأ مساحة العمل $what"
            "workspace_renamed" -> "$who غيّر اسم مساحة العمل إلى $what"
            "list_created" -> "$who أنشأ قائمة $what"
            "list_updated" -> "$who عدّل قائمة $what"
            "list_completed" -> "$who أتم قائمة $what"
            "list_archived" -> "$who أرشف قائمة $what"
            "list_unarchived" -> "$who أعاد قائمة $what من الأرشيف"
            "list_deleted" -> "$who حذف قائمة $what"
            "item_added" -> "$who أضاف سلعة $what"
            "item_updated" -> "$who عدّل سلعة $what"
            "item_quantity_changed" -> "$who عدّل كمية $what${change(a, "quantity")}"
            "item_status_changed" -> "$who غيّر حالة $what${statusChange(a)}"
            "item_deleted" -> "$who حذف سلعة $what"
            "branch_created" -> "$who أنشأ فرع $what"
            "branch_updated" -> "$who عدّل فرع $what"
            "branch_deleted" -> "$who حذف فرع $what"
            "invite_created" -> "$who أنشأ دعوة جديدة"
            "invite_revoked" -> "$who ألغى دعوة"
            "invite_accepted" -> "$who قبل الدعوة وانضم إلى الفريق"
            "member_role_changed" -> "$who عدّل صلاحيات @${a.entityName ?: ""}${roleChange(a)}"
            "member_removed" -> "$who أزال @${a.entityName ?: ""} من الفريق"
            "member_left" -> "$who غادر مساحة العمل"
            else -> "$who ${a.action} $what"
        }
    }

    private fun change(a: Activity, key: String): String {
        val from = a.previousData?.get(key) as? Number
        val to = a.newData?.get(key) as? Number
        return if (from != null && to != null) " من ${Quantities.format(from.toDouble())} إلى ${Quantities.format(to.toDouble())}" else ""
    }

    private fun statusChange(a: Activity): String {
        val to = a.newData?.get("status") as? String ?: return ""
        val received = (a.newData["receivedQuantity"] as? Number)?.toDouble()
        val base = " إلى «${ItemStatus.from(to).labelAr}»"
        return if (received != null && ItemStatus.from(to) == ItemStatus.PARTIAL) "$base (${Quantities.format(received)})" else base
    }

    private fun roleChange(a: Activity): String {
        val to = a.newData?.get("role") as? String ?: return ""
        return " (${Role.from(to).labelAr})"
    }

    @Suppress("unused")
    fun listStatus(s: String) = ListStatus.from(s).labelAr
}
