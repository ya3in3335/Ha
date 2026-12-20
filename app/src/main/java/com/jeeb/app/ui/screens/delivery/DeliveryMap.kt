package com.jeeb.app.ui.screens.delivery

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.jeeb.app.BuildConfig
import com.jeeb.app.domain.model.Customer
import kotlinx.coroutines.tasks.await
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

/** Algiers: where the map opens when nothing is known yet. */
val DefaultCenter = GeoPoint(36.7538, 3.0588)

private var osmReady = false
private fun initOsm(context: Context) {
    if (osmReady) return
    val c = Configuration.getInstance()
    c.load(context, context.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
    // OpenStreetMap's tile policy asks every app to identify itself.
    c.userAgentValue = BuildConfig.APPLICATION_ID
    c.osmdroidBasePath = context.cacheDir.resolve("osm")
    c.osmdroidTileCache = context.cacheDir.resolve("osm/tiles")
    osmReady = true
}

/**
 * The free OpenStreetMap map (no API key). [onMap] runs whenever the composition changes so the
 * caller can update markers on the same [MapView].
 */
@Composable
fun OsmMap(modifier: Modifier = Modifier, onCreate: (MapView) -> Unit = {}, onMap: (MapView) -> Unit = {}) {
    if (LocalInspectionMode.current) { Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)); return }
    val context = LocalContext.current
    val map = remember {
        initOsm(context)
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            minZoomLevel = 4.0
            controller.setZoom(12.0)
            controller.setCenter(DefaultCenter)
            onCreate(this)
        }
    }
    DisposableEffect(map) {
        map.onResume()
        onDispose { map.onPause(); map.onDetach() }
    }
    AndroidView({ map }, modifier, update = onMap)
}

/** Puts one marker per located customer; tapping one calls [onTap]. */
fun MapView.showCustomers(customers: List<Customer>, color: Int, onTap: (Customer) -> Unit) {
    overlays.removeAll { it is Marker }
    customers.filter { it.hasLocation }.forEach { c ->
        overlays += Marker(this).apply {
            position = GeoPoint(c.lat!!, c.lng!!)
            title = c.name
            subDescription = c.address
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            icon?.mutate()?.setTint(color)
            setOnMarkerClickListener { _, _ -> onTap(c); true }
        }
    }
    invalidate()
}

/** Zooms so every located customer is visible. */
fun MapView.fitCustomers(customers: List<Customer>) {
    val pts = customers.filter { it.hasLocation }.map { GeoPoint(it.lat!!, it.lng!!) }
    when {
        pts.isEmpty() -> Unit
        pts.size == 1 -> { controller.setZoom(16.0); controller.setCenter(pts[0]) }
        else -> post {
            runCatching { zoomToBoundingBox(org.osmdroid.util.BoundingBox.fromGeoPoints(pts).increaseByScale(1.3f), false) }
        }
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
suspend fun currentLocation(context: Context): GeoPoint? {
    if (!hasLocationPermission(context)) return null
    return runCatching {
        val client = LocationServices.getFusedLocationProviderClient(context)
        val loc = client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await() ?: client.lastLocation.await()
        loc?.let { GeoPoint(it.latitude, it.longitude) }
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
