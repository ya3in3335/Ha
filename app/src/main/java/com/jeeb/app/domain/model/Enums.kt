package com.jeeb.app.domain.model

/** Wire values are the strings stored in Firestore (validated by security rules). */
enum class Role(val wire: String, val labelAr: String) {
    ADMIN("admin", "مسؤول"),
    MEMBER("member", "عضو");

    companion object {
        fun from(wire: String?) = entries.firstOrNull { it.wire == wire } ?: MEMBER
    }
}

enum class ListStatus(val wire: String, val labelAr: String) {
    OPEN("open", "مفتوحة"),
    IN_PROGRESS("in_progress", "قيد التنفيذ"),
    COMPLETED("completed", "مكتملة"),
    CANCELLED("cancelled", "ملغاة");

    companion object {
        fun from(wire: String?) = entries.firstOrNull { it.wire == wire } ?: OPEN
    }
}

enum class ItemStatus(val wire: String, val labelAr: String, val shortAr: String) {
    NOT_ORDERED("not_ordered", "لم يتم طلبها", "لم يتم"),
    ORDERED("ordered", "تم إرسال الطلب", "مطلوبة"),
    PREPARING("preparing", "قيد التجهيز", "قيد التجهيز"),
    PARTIAL("partial", "تم إحضار جزء من الكمية", "جزئي"),
    RECEIVED("received", "تم إحضار الكمية كاملة", "تم"),
    UNAVAILABLE("unavailable", "غير متوفرة", "غير متوفرة"),
    CANCELLED("cancelled", "تم إلغاء الطلب", "ملغاة");

    /** Counts as "done" for progress purposes (nothing more to bring). */
    val isClosed: Boolean get() = this == RECEIVED || this == UNAVAILABLE || this == CANCELLED

    companion object {
        fun from(wire: String?) = entries.firstOrNull { it.wire == wire } ?: NOT_ORDERED
    }
}

enum class Priority(val wire: String, val labelAr: String) {
    NORMAL("normal", "عادية"),
    IMPORTANT("important", "مهمة"),
    URGENT("urgent", "عاجلة");

    companion object {
        fun from(wire: String?) = entries.firstOrNull { it.wire == wire } ?: NORMAL
    }
}

/** Built-in units; any custom unit string is also allowed. */
object Units {
    val defaults = listOf("قطعة", "حبة", "صندوق", "كرتونة", "كيلوغرام", "غرام", "لتر", "عبوة", "كيس", "حزمة")
}

enum class Permission(val key: String, val labelAr: String) {
    CREATE_LISTS("createLists", "إنشاء القوائم"),
    EDIT_LISTS("editLists", "تعديل وأرشفة كل القوائم"),
    ADD_ITEMS("addItems", "إضافة السلع"),
    EDIT_ITEMS("editItems", "تعديل كل السلع"),
    DELETE_ITEMS("deleteItems", "حذف السلع"),
    UPDATE_STATUS("updateStatus", "تحديث حالة السلع والاستلام"),
    MANAGE_BRANCHES("manageBranches", "إدارة الفروع"),
    VIEW_ACTIVITY("viewActivity", "مشاهدة سجل النشاطات");

    companion object {
        val memberDefaults: Set<Permission> = setOf(CREATE_LISTS, ADD_ITEMS, UPDATE_STATUS)
        fun fromMap(map: Map<String, Boolean>?): Set<Permission> =
            entries.filter { map?.get(it.key) == true }.toSet()
        fun toMap(set: Set<Permission>): Map<String, Boolean> = entries.associate { it.key to (it in set) }
    }
}
