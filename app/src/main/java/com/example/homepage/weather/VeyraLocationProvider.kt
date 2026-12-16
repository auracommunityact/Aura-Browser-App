package com.example.homepage.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Genuine Android location resolver for VEYRA Live Weather:
 * - Prefers approximate location (ACCESS_COARSE_LOCATION / PRIORITY_BALANCED_POWER_ACCURACY).
 * - Uses precise location only when necessary and explicitly permitted.
 * - Uses FusedLocationProviderClient when Play Services is available, falling back cleanly to
 *   Android's native LocationManager.
 * - Never fabricates or hardcodes any city or coordinates.
 */
class VeyraLocationProvider(private val context: Context) {

    fun hasApproximateLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasPreciseLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasAnyLocationPermission(): Boolean =
        hasApproximateLocationPermission() || hasPreciseLocationPermission()

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentLocation(): DeviceLocationFix? {
        if (!hasAnyLocationPermission()) return null

        val preferApproximate = hasApproximateLocationPermission()
        val hasPrecise = hasPreciseLocationPermission()

        // 1. Try FusedLocationProviderClient (preferred on Play-certified Android devices)
        val fusedFix = runCatching {
            fetchViaFusedProvider(
                useHighAccuracy = !preferApproximate && hasPrecise
            )
        }.onFailure {
            Log.d(TAG, "FusedLocationProvider unavailable, falling back to LocationManager: ${it.javaClass.simpleName}")
        }.getOrNull()

        if (fusedFix != null) {
            return DeviceLocationFix(
                latitude = fusedFix.latitude,
                longitude = fusedFix.longitude,
                isPrecise = hasPrecise && !preferApproximate
            )
        }

        // 2. Fallback to Android platform LocationManager (network/passive first, GPS only if precise granted)
        val platformFix = fetchViaLocationManager(allowFineGps = hasPrecise)
        if (platformFix != null) {
            return DeviceLocationFix(
                latitude = platformFix.latitude,
                longitude = platformFix.longitude,
                isPrecise = platformFix.provider == LocationManager.GPS_PROVIDER
            )
        }

        return null
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchViaFusedProvider(useHighAccuracy: Boolean): Location? {
        val client = LocationServices.getFusedLocationProviderClient(context)

        // Try cached lastLocation first for instant sub-100ms response if fresh enough (< 45 min)
        val lastKnown = withTimeoutOrNull(2500L) {
            suspendCancellableCoroutine<Location?> { cont ->
                client.lastLocation
                    .addOnSuccessListener { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        }
        if (lastKnown != null && isLocationReasonablyFresh(lastKnown)) {
            return lastKnown
        }

        // Request an active single fix using Balanced Power (approximate-friendly) by default
        val priority = if (useHighAccuracy) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }
        val request = CurrentLocationRequest.Builder()
            .setPriority(priority)
            .setMaxUpdateAgeMillis(15 * 60 * 1000L)
            .setDurationMillis(7_000L)
            .build()

        return withTimeoutOrNull(8_000L) {
            suspendCancellableCoroutine<Location?> { cont ->
                val cts = CancellationTokenSource()
                cont.invokeOnCancellation { cts.cancel() }
                client.getCurrentLocation(request, cts.token)
                    .addOnSuccessListener { loc ->
                        if (cont.isActive) cont.resume(loc ?: lastKnown)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(lastKnown)
                    }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchViaLocationManager(allowFineGps: Boolean): Location? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val candidateProviders = buildList {
            if (manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
            add(LocationManager.PASSIVE_PROVIDER)
            if (allowFineGps && manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                add(LocationManager.GPS_PROVIDER)
            }
        }
        var best: Location? = null
        for (provider in candidateProviders) {
            val loc = runCatching { manager.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) {
                best = loc
            }
        }
        return best
    }

    private fun isLocationReasonablyFresh(location: Location): Boolean {
        val ageMs = System.currentTimeMillis() - location.time
        return ageMs in 0..(45 * 60 * 1000L)
    }

    /**
     * Resolves a human-readable city/locality name from GPS coordinates using Android's Geocoder
     * first, with a fallback to Open/BigDataCloud reverse geocoding when Geocoder is unavailable.
     */
    suspend fun resolvePlaceName(latitude: Double, longitude: Double): ResolvedPlaceName {
        val platformName = withContext(Dispatchers.IO) {
            resolveWithAndroidGeocoder(latitude, longitude)
        }
        if (platformName != null && platformName.city.isNotBlank()) {
            return platformName
        }

        val networkName = withContext(Dispatchers.IO) {
            runCatching {
                val resp = WeatherApiClient.reverseGeocodingService.reverseGeocode(latitude, longitude)
                if (resp.isSuccessful) {
                    resp.body()?.string()?.let(WeatherApiClient::parseReverseGeocodeJson)
                } else {
                    null
                }
            }.getOrNull()
        }
        if (networkName != null && networkName.city.isNotBlank()) {
            return networkName
        }

        return ResolvedPlaceName(
            city = String.format(Locale.US, "%.2f°, %.2f°", latitude, longitude)
        )
    }

    @Suppress("DEPRECATION")
    private suspend fun resolveWithAndroidGeocoder(latitude: Double, longitude: Double): ResolvedPlaceName? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.getDefault())
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            withTimeoutOrNull(3_000L) {
                suspendCancellableCoroutine<ResolvedPlaceName?> { cont ->
                    runCatching {
                        geocoder.getFromLocation(latitude, longitude, 1) { addresses ->
                            val addr = addresses.firstOrNull()
                            val resolved = addr?.let {
                                val city = it.locality ?: it.subAdminArea ?: it.adminArea ?: ""
                                ResolvedPlaceName(
                                    city = city.trim(),
                                    region = it.adminArea.orEmpty().trim(),
                                    country = it.countryName.orEmpty().trim()
                                )
                            }
                            if (cont.isActive) cont.resume(resolved)
                        }
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        } else {
            runCatching {
                val addr = geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull() ?: return null
                val city = addr.locality ?: addr.subAdminArea ?: addr.adminArea ?: ""
                ResolvedPlaceName(
                    city = city.trim(),
                    region = addr.adminArea.orEmpty().trim(),
                    country = addr.countryName.orEmpty().trim()
                )
            }.getOrNull()
        }
    }

    companion object {
        private const val TAG = "VeyraLocationProvider"
    }
}
