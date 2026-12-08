package com.jeeb.app.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** A point in time that must be written to Firestore as a Timestamp. */
data class TimeValue(val millis: Long)

/**
 * Serialises the changed-field maps stored in the outbox. Supports the value types the
 * app writes: String, Long/Int, Double, Boolean, null, List<String>, [TimeValue].
 * Doubles keep their decimal point so they round-trip as Double (quantities), while
 * integers round-trip as Long (branch order) — security rules distinguish the two.
 */
object FieldCodec {
    private const val TS = "\$ts"

    fun encode(fields: Map<String, Any?>): String = JsonObject(fields.mapValues { toJson(it.value) }).toString()

    fun decode(json: String): Map<String, Any?> =
        (Json.parseToJsonElement(json) as JsonObject).mapValues { fromJson(it.value) }

    private fun toJson(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is String -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is Int -> JsonPrimitive(v.toLong())
        is Long -> JsonPrimitive(v)
        is Double -> JsonPrimitive(v) // Double.toString() always keeps ".0"
        is Float -> JsonPrimitive(v.toDouble())
        is TimeValue -> JsonObject(mapOf(TS to JsonPrimitive(v.millis)))
        is List<*> -> JsonArray(v.map { toJson(it) })
        else -> error("Unsupported field type: ${v::class}")
    }

    private fun fromJson(e: JsonElement): Any? = when (e) {
        is JsonNull -> null
        is JsonObject -> TimeValue(e.getValue(TS).jsonPrimitive.long)
        is JsonArray -> e.map { fromJson(it) }
        is JsonPrimitive -> when {
            e.isString -> e.content
            e.booleanOrNull != null -> e.booleanOrNull
            e.content.any { it == '.' || it == 'e' || it == 'E' } -> e.content.toDouble()
            else -> e.content.toLong()
        }
    }
}
