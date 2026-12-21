package com.jeeb.app.ui.screens.delivery

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.view.Gravity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.jeeb.app.domain.model.Customer
import kotlinx.coroutines.tasks.await
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

/** A point on Earth (decoupled from the map library). */
data class Geo(val latitude: Double, val longitude: Double)

/** Algiers: where the map opens when nothing is known yet. */
val DefaultCenter = Geo(36.7538, 3.0588)

/** Camera tilt of the 3D view (degrees); 0 is the flat top-down map. */
const val TILT_3D = 55.0

private val isRobolectric get() = Build.FINGERPRINT == "robolectric"

/**
 * Talks to one map once its style is loaded: the camera (2D/3D), the customers' pins, the
 * "you are here" dot. Obtained from [JeebMap]'s onReady.
 */
class MapHandle internal constructor(private val context: Context, val map: MapLibreMap, private val style: Style) {
    var onPinTap: ((String) -> Unit)? = null

    init {
        style.addSource(GeoJsonSource(SRC_ME))
        style.addLayer(CircleLayer(LYR_ME_HALO, SRC_ME).withProperties(
            PropertyFactory.circleRadius(22f), PropertyFactory.circleColor("#3B82F6"), PropertyFactory.circleOpacity(0.22f),
            PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP),
        ))
        style.addLayer(CircleLayer(LYR_ME, SRC_ME).withProperties(
            PropertyFactory.circleRadius(8f), PropertyFactory.circleColor("#2563EB"),
            PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(3f),
            PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP),
        ))
        style.addSource(GeoJsonSource(SRC_PINS))
        style.addLayer(SymbolLayer(LYR_PINS, SRC_PINS).withProperties(
            PropertyFactory.iconImage(Expression.get("icon")),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
            PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_VIEWPORT),
            PropertyFactory.symbolSortKey(Expression.get("z")),
        ))
        map.addOnMapClickListener { ll ->
            val hit = map.queryRenderedFeatures(map.projection.toScreenLocation(ll), LYR_PINS).firstOrNull()
            val id = hit?.getStringProperty("id")
            if (id != null) { onPinTap?.invoke(id); true } else false
        }
    }

    val center: Geo get() = map.cameraPosition.target?.let { Geo(it.latitude, it.longitude) } ?: DefaultCenter
    val is3d: Boolean get() = map.cameraPosition.tilt > 5

    /** Flies to [g], keeping the current tilt unless [tilt] is given. */
    fun moveTo(g: Geo, zoom: Double, animate: Boolean = true, tilt: Double? = null) {
        val cam = CameraPosition.Builder().target(LatLng(g.latitude, g.longitude)).zoom(zoom)
            .tilt(tilt ?: map.cameraPosition.tilt).bearing(map.cameraPosition.bearing).build()
        if (animate) map.animateCamera(CameraUpdateFactory.newCameraPosition(cam), 900) else map.moveCamera(CameraUpdateFactory.newCameraPosition(cam))
    }

    /** Tilts into 3D (buildings stand up) or back to the flat map, facing north. */
    fun set3d(on: Boolean) {
        val c = map.cameraPosition
        val zoom = if (on) maxOf(c.zoom, 15.5) else c.zoom
        map.animateCamera(CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder().target(c.target).zoom(zoom).tilt(if (on) TILT_3D else 0.0).bearing(if (on) c.bearing else 0.0).build()), 800)
    }

    /** One pin per located customer; the [selectedId] one is bigger and gold. */
    fun setCustomers(customers: List<Customer>, selectedId: String?, color: Int) {
        val features = customers.filter { it.hasLocation }.map { c ->
            val sel = c.id == selectedId
            val letter = c.name.trim().firstOrNull()?.toString() ?: "•"
            val key = "pin_${letter}_${if (sel) "s" else color}"
            if (style.getImage(key) == null) style.addImage(key, pinBitmap(context, letter, if (sel) GOLD else color, sel))
            Feature.fromGeometry(Point.fromLngLat(c.lng!!, c.lat!!)).apply {
                addStringProperty("id", c.id); addStringProperty("icon", key); addNumberProperty("z", if (sel) 1 else 0)
            }
        }
        style.getSourceAs<GeoJsonSource>(SRC_PINS)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    /** A single pin (the editor's preview of the chosen spot). */
    fun setPin(g: Geo?, color: Int) {
        val key = "pin_one_$color"
        if (style.getImage(key) == null) style.addImage(key, pinBitmap(context, "✓", color, true))
        val f = g?.let { listOf(Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)).apply { addStringProperty("icon", key); addNumberProperty("z", 0) }) }
        style.getSourceAs<GeoJsonSource>(SRC_PINS)?.setGeoJson(FeatureCollection.fromFeatures(f ?: emptyList()))
    }

    /** Zooms so every located customer is visible. */
    fun fit(customers: List<Customer>) {
        val pts = customers.filter { it.hasLocation }.map { LatLng(it.lat!!, it.lng!!) }
        when {
            pts.isEmpty() -> Unit
            pts.size == 1 -> moveTo(Geo(pts[0].latitude, pts[0].longitude), 16.5, animate = false)
            else -> runCatching {
                map.moveCamera(CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(pts).build(), 140))
            }
        }
    }

    /** The blue "you are here" dot. */
    fun showMe(g: Geo) {
        style.getSourceAs<GeoJsonSource>(SRC_ME)?.setGeoJson(Feature.fromGeometry(Point.fromLngLat(g.longitude, g.latitude)))
    }

    companion object {
        private const val SRC_PINS = "jeeb-customers"
        private const val LYR_PINS = "jeeb-customers-pins"
        private const val SRC_ME = "jeeb-me"
        private const val LYR_ME = "jeeb-me-dot"
        private const val LYR_ME_HALO = "jeeb-me-halo"
        private const val GOLD = 0xFFF5B83D.toInt()
    }
}

/** A teardrop pin with the customer's first letter, drawn at the screen's density. */
internal fun pinBitmap(context: Context, letter: String, color: Int, selected: Boolean): Bitmap {
    val d = context.resources.displayMetrics.density * if (selected) 1.35f else 1f
    val w = (40 * d).toInt(); val h = (52 * d).toInt()
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val r = w / 2f - 2 * d
    val cx = w / 2f; val cy = r + 2 * d
    val path = Path().apply {
        addCircle(cx, cy, r, Path.Direction.CW)
        moveTo(cx - r * 0.62f, cy + r * 0.78f); lineTo(cx, h - 1.5f * d); lineTo(cx + r * 0.62f, cy + r * 0.78f); close()
    }
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = 0x40000000; c.save(); c.translate(0f, 1.5f * d); c.drawPath(path, p); c.restore()
    p.color = color; c.drawPath(path, p)
    p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.color = 0xFFFFFFFF.toInt(); c.drawPath(path, p)
    p.style = Paint.Style.FILL; c.drawCircle(cx, cy, r * 0.66f, p)
    p.color = color; p.textSize = r * 0.95f; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
    c.drawText(letter, cx, cy - (p.descent() + p.ascent()) / 2, p)
    return bmp
}

/**
 * Jeeb's map: OpenStreetMap data from OpenFreeMap (free, no API key) drawn by MapLibre in the
 * app's own colours, light or dark like the app, with 3D buildings. [onReady] gets a [MapHandle]
 * once the style has loaded.
 */
@Composable
fun JeebMap(
    modifier: Modifier = Modifier,
    start: Geo = DefaultCenter,
    startZoom: Double = 12.0,
    startTilt: Double = 0.0,
    interactive: Boolean = true,
    onReady: (MapHandle) -> Unit = {},
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    if (LocalInspectionMode.current || isRobolectric) { MapPlaceholder(modifier, dark); return }
    val context = LocalContext.current
    val ready = rememberUpdatedState(onReady)
    val view = remember(dark) {
        MapLibre.getInstance(context)
        val opts = MapLibreMapOptions.createFromAttributes(context)
            .camera(CameraPosition.Builder().target(LatLng(start.latitude, start.longitude)).zoom(startZoom).tilt(startTilt).build())
            .textureMode(false)
        MapView(context, opts).apply {
            onCreate(null)
            getMapAsync { map ->
                map.uiSettings.apply {
                    isLogoEnabled = false
                    isAttributionEnabled = true
                    attributionGravity = Gravity.BOTTOM or Gravity.START
                    isCompassEnabled = interactive
                    compassGravity = Gravity.TOP or Gravity.END
                    setCompassMargins(0, (110 * resources.displayMetrics.density).toInt(), (16 * resources.displayMetrics.density).toInt(), 0)
                    setAllGesturesEnabled(interactive)
                }
                map.setMinZoomPreference(4.0)
                map.setMaxZoomPreference(20.0)
                map.setStyle(Style.Builder().fromJson(MapStyle.json(dark))) { style -> ready.value(MapHandle(context, map, style)) }
            }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(view, lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); view.onPause(); view.onStop(); view.onDestroy() }
    }
    AndroidView({ view }, modifier)
}

/** Stand-in drawn in previews and JVM screenshot tests, where the native map can't run. */
@Composable
private fun MapPlaceholder(modifier: Modifier, dark: Boolean) {
    val p = if (dark) MapStyle.DARK else MapStyle.LIGHT
    fun col(h: String) = Color(android.graphics.Color.parseColor(h))
    val bg = col(p.bg); val road = col(p.minor); val major = col(p.major); val block = col(p.buildingFlat); val park = col(p.park)
    ComposeCanvas(modifier.background(bg)) {
        val step = 64.dp.toPx()
        var y = 0f; var row = 0
        while (y < size.height) {
            var x = 0f; var col = 0
            while (x < size.width) {
                val c = if ((row * 7 + col * 3) % 11 == 0) park else block
                drawRect(c, Offset(x + 8.dp.toPx(), y + 8.dp.toPx()), androidx.compose.ui.geometry.Size(step - 16.dp.toPx(), step - 16.dp.toPx()))
                x += step; col++
            }
            y += step; row++
        }
        for (i in 0..(size.width / step).toInt()) drawLine(road, Offset(i * step, 0f), Offset(i * step, size.height), 6.dp.toPx())
        for (i in 0..(size.height / step).toInt()) drawLine(road, Offset(0f, i * step), Offset(size.width, i * step), 6.dp.toPx())
        drawLine(major, Offset(0f, size.height * .8f), Offset(size.width, size.height * .25f), 10.dp.toPx())
    }
}

/** The pin drawn over the middle of the location picker. */
@Composable
fun CenterPin() {
    Icon(
        Icons.Filled.Place, null, tint = MaterialTheme.colorScheme.error,
        modifier = Modifier.size(48.dp).offset(y = (-22).dp),
    )
}

// ── location & intents ───────────────────────────────────────────────────────

fun hasLocationPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** The phone's current position, or null (no permission, location off, or no fix). */
@SuppressLint("MissingPermission")
suspend fun currentLocation(context: Context): Geo? {
    if (!hasLocationPermission(context)) return null
    return runCatching {
        val client = LocationServices.getFusedLocationProviderClient(context)
        val loc = client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await() ?: client.lastLocation.await()
        loc?.let { Geo(it.latitude, it.longitude) }
    }.getOrNull()
}

/** Asks for the location permission, then runs [onGranted]. */
@Composable
fun rememberLocationPermission(onResult: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> onResult(r.values.any { it }) }
    return {
        if (hasLocationPermission(context)) onResult(true)
        else launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
}

object DeliveryIntents {
    fun call(context: Context, phone: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.filter { it.isDigit() || it == '+' }))) }
    }

    /** Turn-by-turn route in Google Maps, else any map app, else the browser. */
    fun navigate(context: Context, c: Customer) {
        val lat = c.lat ?: return
        val lng = c.lng ?: return
        val tries = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$lat,$lng")).setPackage("com.google.android.apps.maps"),
            Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(c.name)})")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$lat,$lng")),
        )
        for (i in tries) {
            try { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: ActivityNotFoundException) {}
        }
    }

    /** Sends the customer's details and location link (WhatsApp, SMS…). */
    fun share(context: Context, c: Customer) {
        val text = buildString {
            append(c.name)
            if (c.phone.isNotBlank()) append("\n📞 ").append(c.phone)
            if (c.address.isNotBlank()) append("\n📍 ").append(c.address)
            if (c.hasLocation) append("\nhttps://maps.google.com/?q=${c.lat},${c.lng}")
        }
        runCatching {
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
        }
    }
}
