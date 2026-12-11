package com.hexbot.app.phone

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.hexbot.app.brain.Net
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.Locale
import kotlin.coroutines.resume

/** Finds where the phone is. Uses Android's own location service; nothing is stored or sent except the lookups below. */
object LocationHelper {
    enum class Status { OK, NO_PERMISSION, OFF }

    data class Place(val line: String, val city: String?)

    private fun granted(ctx: Context, p: String) =
        ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun hasPermission(ctx: Context) =
        granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION) || granted(ctx, Manifest.permission.ACCESS_COARSE_LOCATION)

    fun status(ctx: Context): Status {
        if (!hasPermission(ctx)) return Status.NO_PERMISSION
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return Status.OFF
        return if (LocationManagerCompat.isLocationEnabled(lm)) Status.OK else Status.OFF
    }

    @SuppressLint("MissingPermission")
    suspend fun current(ctx: Context): Location? {
        if (status(ctx) != Status.OK) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        val enabled = lm.getProviders(true)
        val now = System.currentTimeMillis()

        val last = enabled.mapNotNull { p ->
            try { lm.getLastKnownLocation(p) } catch (e: Exception) { null }
        }.maxByOrNull { it.time }
        if (last != null && now - last.time < 120_000L) return last

        val fine = granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)
        val order = buildList {
            if (LocationManager.NETWORK_PROVIDER in enabled) add(LocationManager.NETWORK_PROVIDER to 8_000L)
            if (fine && LocationManager.GPS_PROVIDER in enabled) add(LocationManager.GPS_PROVIDER to 15_000L)
        }
        for ((provider, timeout) in order) {
            val fix = fix(ctx, lm, provider, timeout)
            if (fix != null) return fix
        }
        return last
    }

    @SuppressLint("MissingPermission")
    private suspend fun fix(ctx: Context, lm: LocationManager, provider: String, timeoutMs: Long): Location? =
        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Location?> { cont ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val cs = CancellationSignal()
                    cont.invokeOnCancellation { cs.cancel() }
                    lm.getCurrentLocation(provider, cs, ContextCompat.getMainExecutor(ctx)) { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                } else {
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            if (cont.isActive) cont.resume(location)
                        }

                        override fun onProviderEnabled(provider: String) {}
                        override fun onProviderDisabled(provider: String) {}

                        @Deprecated("Deprecated in Java")
                        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    }
                    cont.invokeOnCancellation { lm.removeUpdates(listener) }
                    @Suppress("DEPRECATION")
                    lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                }
            }
        }

    /** Street / area / city for a coordinate. Android's Geocoder first, OpenStreetMap's Nominatim as backup. */
    suspend fun describe(ctx: Context, lat: Double, lon: Double): Place? = withContext(Dispatchers.IO) {
        try {
            if (Geocoder.isPresent()) {
                @Suppress("DEPRECATION")
                val list = Geocoder(ctx, Locale.getDefault()).getFromLocation(lat, lon, 1)
                val a = list?.firstOrNull()
                if (a != null) {
                    val city = a.locality ?: a.subAdminArea
                    val line = listOfNotNull(a.thoroughfare ?: a.featureName, a.subLocality, city, a.adminArea, a.countryName)
                        .filter { it.isNotBlank() }.distinct().joinToString(", ")
                    if (line.isNotBlank()) return@withContext Place(line, city)
                }
            }
        } catch (e: Exception) {
            // fall through to Nominatim
        }
        try {
            val j = JSONObject(
                Net.get("https://nominatim.openstreetmap.org/reverse?format=jsonv2&addressdetails=1&zoom=18&lat=$lat&lon=$lon")
            )
            val ad = j.optJSONObject("address") ?: return@withContext null
            val city = listOf("city", "town", "village", "municipality", "county").map { ad.optString(it) }.firstOrNull { it.isNotBlank() }
            val line = listOf(
                ad.optString("road"),
                ad.optString("suburb").ifBlank { ad.optString("neighbourhood") },
                city.orEmpty(),
                ad.optString("state"),
                ad.optString("country"),
            ).filter { it.isNotBlank() }.distinct().joinToString(", ")
            if (line.isBlank()) null else Place(line, city)
        } catch (e: Exception) {
            null
        }
    }

    /** What to tell the person when no location could be found. */
    fun problem(ctx: Context): String = when (status(ctx)) {
        Status.NO_PERMISSION -> "I need Location permission for that. You can allow it in HexBot's Setup tab."
        Status.OFF -> "Your phone's Location is switched off. Turn it on, then ask me again."
        Status.OK -> "I couldn't get a location fix. Try again in a moment, ideally near a window or outdoors."
    }
}
