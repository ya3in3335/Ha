package com.jeeb.app.ui

import com.jeeb.app.ui.screens.delivery.MapStyle
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MapStyleTest {
    @Test fun bothPalettesAreValidStylesWith3dBuildingsAndArabicNames() {
        for (dark in listOf(false, true)) {
            val raw = MapStyle.json(dark)
            val style = Json.parseToJsonElement(raw).jsonObject
            assertEquals("8", style["version"]!!.jsonPrimitive.content)
            val layers = style["layers"]!!.jsonArray.map { it.jsonObject }
            val ids = layers.map { it["id"]!!.jsonPrimitive.content }
            assertEquals("layer ids are unique", ids.size, ids.toSet().size)
            assertTrue(layers.any { it["type"]!!.jsonPrimitive.content == "fill-extrusion" })
            assertTrue(raw.contains("name:ar"))
            assertTrue((style["sources"] as JsonObject)["omt"].toString().contains("OpenStreetMap"))
            // kept for a visual check in a browser (build/ is not committed)
            File("build/mapstyle").apply { mkdirs() }.resolve(if (dark) "dark.json" else "light.json").writeText(raw)
        }
    }
}
