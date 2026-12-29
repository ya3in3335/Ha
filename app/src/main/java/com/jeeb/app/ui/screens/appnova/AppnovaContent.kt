package com.jeeb.app.ui.screens.appnova

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * What the in-app Appnova page shows. It is read from Appnova's own site
 * (appnovadz.com/data/content.json and apps.json, the files that site renders from), so
 * editing the site updates the app too; a copy ships in assets/appnova for offline use.
 */
data class AppnovaContent(
    val name: String = "Appnova",
    val tagline: String = "",
    val description: String = "",
    val badge: String = "",
    val heroTitle: String = "",
    val heroSubtitle: String = "",
    val stats: List<Stat> = emptyList(),
    val services: List<Service> = emptyList(),
    val projects: List<Project> = emptyList(),
    val process: List<Step> = emptyList(),
    val testimonials: List<Testimonial> = emptyList(),
    val apps: List<AppItem> = emptyList(),
    val videos: List<Video> = emptyList(),
    val partners: Partners? = null,
    val contact: Contact = Contact(),
) {
    data class Stat(val value: String, val label: String)
    data class Service(val icon: String, val title: String, val desc: String, val tags: List<String>)
    data class Project(val title: String, val desc: String, val tags: List<String>, val year: String)
    data class Step(val title: String, val desc: String)
    data class Testimonial(val name: String, val role: String, val text: String, val rating: Int)
    data class AppItem(
        val name: String, val subtitle: String, val category: String, val color: String, val hook: String,
        val description: String, val features: List<Triple<String, String, String>>, val download: String?, val size: String,
    )
    /** [poster] is an https URL, or "asset:<file>" for a picture bundled with the app. */
    data class Video(val title: String, val desc: String, val url: String, val poster: String?, val vertical: Boolean)
    data class Partners(val title: String, val subtitle: String, val commission: String, val benefits: List<String>, val steps: List<Step>, val terms: String)
    data class Contact(
        val title: String = "لنبدأ مشروعك", val subtitle: String = "",
        val whatsapp: String? = null, val email: String? = null, val telegram: String? = null,
        val hours: String = "", val address: String = "", val website: String = SITE,
    ) {
        /** wa.me link: digits for a number, or the WhatsApp username as the site does. */
        fun whatsappUrl(text: String? = null): String? {
            val w = whatsapp?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val handle = if (w.any { it.isDigit() } && w.none { it.isLetter() }) w.filter { it.isDigit() }.trimStart('0') else w.removePrefix("@")
            return "https://wa.me/$handle" + (text?.let { "?text=" + java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") } ?: "")
        }
    }

    companion object {
        const val SITE = "https://appnovadz.com"
        const val CONTENT_URL = "$SITE/data/content.json"
        const val APPS_URL = "$SITE/data/apps.json"

        /** The partners' video that is on the site today; shown when the site lists no "videos". */
        val DEFAULT_VIDEOS = listOf(
            Video(
                title = "برنامج الوسطاء: اربح من كل عميل تجلبه",
                desc = "كيف تأخذ رابطك الخاص وتربح عمولة على كل مشروع يأتي عن طريقك.",
                url = "$SITE/assets/video/partners-ad.mp4", poster = "asset:video_partners.jpg", vertical = true,
            ),
        )

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun parse(contentJson: String, appsJson: String?): AppnovaContent {
            val c = json.parseToJsonElement(contentJson).jsonObject
            val brand = c.obj("brand")
            val hero = c.obj("hero")
            val contact = c.obj("contact")
            val partners = c.obj("partners")
            val apps = appsJson?.let { runCatching { json.parseToJsonElement(it).jsonObject.arr("apps") }.getOrNull() } ?: emptyList()
            val videos = c.arr("videos").mapNotNull { v ->
                val o = v as? JsonObject ?: return@mapNotNull null
                val url = o.str("url")?.let(::absolute) ?: return@mapNotNull null
                Video(o.ar("title"), o.ar("desc"), url, o.str("poster")?.let(::absolute), o.str("orientation") != "landscape")
            }
            return AppnovaContent(
                name = brand?.str("name") ?: "Appnova",
                tagline = brand.ar("tagline"),
                description = brand.ar("description"),
                badge = hero.ar("badge"),
                heroTitle = listOf(hero.ar("titleTop"), hero.ar("titleMain"), hero.ar("titleHighlight")).filter { it.isNotBlank() }.joinToString(" "),
                heroSubtitle = hero.ar("subtitle"),
                stats = realStats(c.arr("stats").map { it.jsonObject }),
                services = c.arr("services").map { it.jsonObject }.map { Service(it.str("icon").orEmpty(), it.ar("title"), it.ar("desc"), it.strings("tags")) },
                projects = c.arr("projects").map { it.jsonObject }.map { Project(it.ar("title"), it.ar("desc"), it.strings("tags"), it.str("year").orEmpty()) },
                process = c.arr("process").map { it.jsonObject }.map { Step(it.ar("title"), it.ar("desc")) },
                testimonials = c.arr("testimonials").map { it.jsonObject }.map {
                    Testimonial(it.str("name").orEmpty(), it.ar("role"), it.ar("text"), it.str("rating")?.toIntOrNull() ?: 5)
                },
                apps = apps.map { it.jsonObject }.map { a ->
                    AppItem(
                        name = a.str("name").orEmpty(), subtitle = a.ar("subtitle"), category = a.ar("category"),
                        color = a.str("color") ?: "#1E90FF", hook = a.ar("hook"), description = a.ar("description"),
                        features = a.arr("features").mapNotNull { f ->
                            val l = (f as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: return@mapNotNull null
                            if (l.size >= 3) Triple(l[0], l[1], l[2]) else null
                        },
                        download = a.str("download")?.takeIf { it.startsWith("https://") }, size = a.str("size").orEmpty(),
                    )
                },
                videos = videos.ifEmpty { DEFAULT_VIDEOS },
                partners = partners?.let { p ->
                    Partners(
                        title = p.ar("title"), subtitle = p.ar("subtitle"), commission = p.str("commission").orEmpty(),
                        benefits = p.arr("benefits").map { (it as? JsonObject).ar("") },
                        steps = p.arr("steps").map { it.jsonObject }.map { Step(it.ar("title"), it.ar("desc")) },
                        terms = p.ar("terms"),
                    )
                },
                contact = Contact(
                    title = contact.ar("title").ifBlank { "لنبدأ مشروعك" }, subtitle = contact.ar("subtitle"),
                    whatsapp = contact?.str("whatsapp")?.takeIf { it.isNotBlank() },
                    email = contact?.str("email")?.takeIf { it.contains('@') },
                    telegram = contact?.str("telegram")?.takeIf { it.isNotBlank() },
                    hours = contact.ar("hours"), address = contact.ar("address"),
                ),
            )
        }

        /** Delivered so far: Jeeb, 2 Frères (app, 3D site, bot), SODIMAX, MED-K, Green Access, appnovadz.com. */
        const val PROJECTS_DONE = 6
        /** Paying clients: 2 Frères Emballage, SODIMAX, MED-K, Green Access. */
        const val CLIENTS = 4

        /**
         * Only numbers that are true: no "years of experience", and projects/clients counted from the
         * work actually delivered (above), whatever an older copy of the site still says.
         */
        private fun realStats(raw: List<JsonObject>): List<Stat> = raw.mapNotNull { o ->
            val label = o.ar("label")
            val id = o.str("id")
            when {
                id == "s3" || label.contains("خبرة") || label.contains("سنوات") || label.contains("سنة") -> null
                id == "s1" || label.contains("مشروع") || label.contains("مشاريع") -> Stat("$PROJECTS_DONE", "مشاريع منجزة")
                id == "s2" || label.contains("عميل") || label.contains("عملاء") -> Stat("$CLIENTS", "عملاء")
                else -> Stat("${o.str("value").orEmpty()}${o.str("suffix").orEmpty()}", label)
            }
        }

        private fun absolute(u: String) = when {
            u.startsWith("https://") || u.startsWith("asset:") -> u
            u.startsWith("/") -> SITE + u
            else -> "$SITE/$u"
        }

        private fun JsonObject.obj(k: String) = this[k] as? JsonObject
        private fun JsonObject.arr(k: String): List<JsonElement> = (this[k] as? JsonArray)?.toList() ?: emptyList()
        private fun JsonObject.str(k: String): String? = when (val v = this[k]) {
            is JsonPrimitive -> v.contentOrNull
            null, JsonNull -> null
            else -> null
        }
        private fun JsonObject.strings(k: String) = arr(k).mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

        /** An {"ar": "...", "fr": "..."} field (or a plain string); [k] "" means this object itself. */
        private fun JsonObject?.ar(k: String): String {
            if (this == null) return ""
            val v: JsonElement = if (k.isEmpty()) this else this[k] ?: return ""
            return when (v) {
                is JsonObject -> (v["ar"] as? JsonPrimitive)?.contentOrNull ?: (v["fr"] as? JsonPrimitive)?.contentOrNull ?: ""
                is JsonPrimitive -> v.contentOrNull.orEmpty()
                else -> ""
            }
        }
    }
}
