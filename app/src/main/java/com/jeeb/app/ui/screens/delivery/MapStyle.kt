package com.jeeb.app.ui.screens.delivery

/**
 * Jeeb's own map look, drawn by MapLibre from OpenFreeMap's free vector tiles (OpenStreetMap
 * data, no API key, no usage limit). Two palettes that follow the app's theme: a calm light
 * one and the deep navy of the app's dark mode, with gold main roads, Arabic place and street
 * names, and buildings raised in 3D once you zoom in.
 */
object MapStyle {
    data class Palette(
        val bg: String, val park: String, val wood: String, val water: String, val residential: String,
        val minor: String, val minorCasing: String, val major: String, val majorCasing: String,
        val motorway: String, val motorwayCasing: String, val rail: String,
        val buildingLow: String, val buildingHigh: String, val buildingFlat: String,
        val label: String, val labelHalo: String, val placeLabel: String, val waterLabel: String,
    )

    val LIGHT = Palette(
        bg = "#EEF2F9", park = "#D3EBDB", wood = "#C9E4D2", water = "#A8CBF5", residential = "#E7ECF5",
        minor = "#FFFFFF", minorCasing = "#D2DAE8", major = "#FFE4A6", majorCasing = "#E5B55A",
        motorway = "#FBC762", motorwayCasing = "#D2932F", rail = "#C3CCDD",
        buildingLow = "#DCE3F0", buildingHigh = "#BFCCE6", buildingFlat = "#E1E7F2",
        label = "#3A4560", labelHalo = "#FFFFFF", placeLabel = "#1B2540", waterLabel = "#3D6DB5",
    )

    val DARK = Palette(
        bg = "#0B1430", park = "#0E2A2B", wood = "#0D2528", water = "#0C2B66", residential = "#0E1938",
        minor = "#1D2D58", minorCasing = "#0B1430", major = "#2F4C8F", majorCasing = "#1A2D5C",
        motorway = "#C9962F", motorwayCasing = "#6B4E16", rail = "#24345E",
        buildingLow = "#17264F", buildingHigh = "#2A4482", buildingFlat = "#14214A",
        label = "#C8D3F0", labelHalo = "#0B1430", placeLabel = "#EEF2FF", waterLabel = "#7FA7EA",
    )

    const val ATTRIBUTION = "© OpenFreeMap © OpenMapTiles © OpenStreetMap"

    /** Arabic name first, then the local one. */
    private const val NAME = """["coalesce", ["get", "name:ar"], ["get", "name"]]"""

    private fun width(vararg stops: Pair<Number, Number>) =
        """["interpolate", ["exponential", 1.5], ["zoom"], ${stops.joinToString(", ") { "${it.first}, ${it.second}" }}]"""

    private fun road(id: String, classes: String, color: String, w: String, minzoom: Int = 0) = """
      {"id": "$id", "type": "line", "source": "omt", "source-layer": "transportation", "minzoom": $minzoom,
       "filter": ["all", ["match", ["get", "class"], [$classes], true, false], ["!=", ["get", "brunnel"], "tunnel"]],
       "layout": {"line-cap": "round", "line-join": "round"},
       "paint": {"line-color": "$color", "line-width": $w}}"""

    fun json(dark: Boolean): String {
        val p = if (dark) DARK else LIGHT
        val minorW = width(12 to 0.6, 14 to 3, 16 to 9, 18 to 22, 20 to 48)
        val minorC = width(12 to 1, 14 to 4.5, 16 to 11, 18 to 25, 20 to 52)
        val majorW = width(8 to 0.8, 12 to 2.5, 14 to 5, 16 to 12, 18 to 28, 20 to 56)
        val majorC = width(8 to 1.4, 12 to 3.6, 14 to 7, 16 to 15, 18 to 32, 20 to 62)
        val motorW = width(6 to 1, 10 to 2.6, 13 to 5, 16 to 14, 18 to 32, 20 to 64)
        val motorC = width(6 to 1.6, 10 to 3.8, 13 to 7, 16 to 17, 18 to 36, 20 to 70)
        return """
{
  "version": 8,
  "name": "Jeeb ${if (dark) "dark" else "light"}",
  "glyphs": "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
  "light": {"anchor": "viewport", "color": "#FFFFFF", "intensity": ${if (dark) 0.35 else 0.45}, "position": [1.2, 210, 35]},
  "sources": {
    "omt": {"type": "vector", "url": "https://tiles.openfreemap.org/planet", "attribution": "$ATTRIBUTION"}
  },
  "layers": [
    {"id": "background", "type": "background", "paint": {"background-color": "${p.bg}"}},
    {"id": "residential", "type": "fill", "source": "omt", "source-layer": "landuse",
     "filter": ["match", ["get", "class"], ["residential", "suburb", "neighbourhood"], true, false],
     "paint": {"fill-color": "${p.residential}"}},
    {"id": "wood", "type": "fill", "source": "omt", "source-layer": "landcover",
     "filter": ["match", ["get", "class"], ["wood", "grass", "farmland"], true, false],
     "paint": {"fill-color": "${p.wood}", "fill-opacity": 0.8}},
    {"id": "park", "type": "fill", "source": "omt", "source-layer": "park", "paint": {"fill-color": "${p.park}"}},
    {"id": "water", "type": "fill", "source": "omt", "source-layer": "water",
     "filter": ["!=", ["get", "brunnel"], "tunnel"], "paint": {"fill-color": "${p.water}"}},
    {"id": "waterway", "type": "line", "source": "omt", "source-layer": "waterway",
     "paint": {"line-color": "${p.water}", "line-width": ${width(8 to 0.5, 14 to 2, 18 to 8)}}},
    {"id": "building-flat", "type": "fill", "source": "omt", "source-layer": "building", "minzoom": 13, "maxzoom": 14.5,
     "paint": {"fill-color": "${p.buildingFlat}"}},
    ${road("rail", "\"rail\", \"transit\"", p.rail, width(10 to 0.6, 16 to 2, 20 to 5), 10)},
    ${road("minor-casing", "\"tertiary\", \"minor\", \"service\", \"track\"", p.minorCasing, minorC, 12)},
    ${road("major-casing", "\"primary\", \"secondary\", \"trunk\"", p.majorCasing, majorC, 7)},
    ${road("motorway-casing", "\"motorway\"", p.motorwayCasing, motorC, 5)},
    ${road("minor", "\"tertiary\", \"minor\", \"service\", \"track\"", p.minor, minorW, 12)},
    ${road("major", "\"primary\", \"secondary\", \"trunk\"", p.major, majorW, 7)},
    ${road("motorway", "\"motorway\"", p.motorway, motorW, 5)},
    {"id": "building-3d", "type": "fill-extrusion", "source": "omt", "source-layer": "building", "minzoom": 14,
     "filter": ["!=", ["get", "hide_3d"], true],
     "paint": {
       "fill-extrusion-color": ["interpolate", ["linear"], ["coalesce", ["get", "render_height"], 6], 0, "${p.buildingLow}", 40, "${p.buildingHigh}"],
       "fill-extrusion-height": ["interpolate", ["linear"], ["zoom"], 14, 0, 15.2, ["coalesce", ["get", "render_height"], 6]],
       "fill-extrusion-base": ["coalesce", ["get", "render_min_height"], 0],
       "fill-extrusion-opacity": 0.92
     }},
    {"id": "water-name", "type": "symbol", "source": "omt", "source-layer": "water_name",
     "layout": {"text-field": $NAME, "text-font": ["Noto Sans Regular"], "text-size": 13, "symbol-placement": "point"},
     "paint": {"text-color": "${p.waterLabel}", "text-halo-color": "${p.labelHalo}", "text-halo-width": 1.2}},
    {"id": "road-name", "type": "symbol", "source": "omt", "source-layer": "transportation_name", "minzoom": 13,
     "layout": {"text-field": $NAME, "text-font": ["Noto Sans Regular"], "symbol-placement": "line",
                "text-size": ["interpolate", ["linear"], ["zoom"], 13, 10, 18, 14], "text-max-angle": 30},
     "paint": {"text-color": "${p.label}", "text-halo-color": "${p.labelHalo}", "text-halo-width": 1.4}},
    {"id": "place-small", "type": "symbol", "source": "omt", "source-layer": "place", "minzoom": 12,
     "filter": ["match", ["get", "class"], ["suburb", "neighbourhood", "quarter", "village", "hamlet"], true, false],
     "layout": {"text-field": $NAME, "text-font": ["Noto Sans Regular"], "text-size": ["interpolate", ["linear"], ["zoom"], 12, 11, 16, 15],
                "text-transform": "none", "text-max-width": 8},
     "paint": {"text-color": "${p.label}", "text-halo-color": "${p.labelHalo}", "text-halo-width": 1.6}},
    {"id": "place-city", "type": "symbol", "source": "omt", "source-layer": "place", "maxzoom": 15,
     "filter": ["match", ["get", "class"], ["city", "town"], true, false],
     "layout": {"text-field": $NAME, "text-font": ["Noto Sans Bold"], "text-size": ["interpolate", ["linear"], ["zoom"], 5, 12, 12, 20],
                "text-max-width": 8},
     "paint": {"text-color": "${p.placeLabel}", "text-halo-color": "${p.labelHalo}", "text-halo-width": 2}}
  ]
}
""".trimIndent()
    }
}
