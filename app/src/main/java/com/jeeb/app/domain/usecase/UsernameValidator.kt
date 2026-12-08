package com.jeeb.app.domain.usecase

/**
 * Client-side username validation for instant feedback.
 * The authoritative check (and atomic reservation) happens in the `claimUsername` Cloud Function,
 * which uses identical rules (firebase/functions/src/lib/model.ts).
 */
object UsernameValidator {
    const val MIN = 3
    const val MAX = 20

    enum class Error(val messageAr: String) {
        EMPTY("اسم المستخدم مطلوب"),
        TOO_SHORT("اسم المستخدم يجب أن يكون $MIN أحرف على الأقل"),
        TOO_LONG("اسم المستخدم يجب ألا يتجاوز $MAX حرفاً"),
        INVALID_CHARS("يسمح فقط بالأحرف الإنجليزية والأرقام والشرطة السفلية _"),
        MUST_START_WITH_LETTER("يجب أن يبدأ اسم المستخدم بحرف إنجليزي"),
        INVALID_UNDERSCORE("لا يمكن أن ينتهي بـ _ أو يحتوي على __ متتالية"),
        RESERVED("هذا الاسم محجوز"),
    }

    val reserved = setOf(
        "admin", "administrator", "root", "system", "support", "help", "helpdesk", "moderator", "mod",
        "staff", "owner", "official", "security", "api", "null", "undefined", "anonymous", "user",
        "users", "jeeb", "jeebapp", "jeeb_app", "firebase", "google", "android", "test", "info",
        "contact", "billing", "settings", "invite", "invites", "workspace", "me", "you", "everyone",
    )

    fun normalize(raw: String): String = raw.trim().lowercase()

    fun validate(raw: String): Error? {
        val n = normalize(raw)
        if (n.isEmpty()) return Error.EMPTY
        if (n.length < MIN) return Error.TOO_SHORT
        if (n.length > MAX) return Error.TOO_LONG
        if (!n.all { it in 'a'..'z' || it in '0'..'9' || it == '_' }) return Error.INVALID_CHARS
        if (n.first() !in 'a'..'z') return Error.MUST_START_WITH_LETTER
        if (n.endsWith("_") || n.contains("__")) return Error.INVALID_UNDERSCORE
        if (n in reserved || n.startsWith("admin") || n.startsWith("support")) return Error.RESERVED
        return null
    }
}
