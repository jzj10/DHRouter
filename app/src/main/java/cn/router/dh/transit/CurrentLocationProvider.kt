package cn.router.dh.transit

import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

sealed interface CurrentLocationResult {
    data class Located(val location: Location) : CurrentLocationResult
    data object ProvidersDisabled : CurrentLocationResult
    data object TimedOut : CurrentLocationResult
    data object Failed : CurrentLocationResult
}

/** Requests a one-time foreground location only after the user explicitly asks for it. */
class CurrentLocationProvider(context: Context) {
    private val appContext = context.applicationContext
    private val locationManager =
        appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    suspend fun locate(timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS): CurrentLocationResult {
        val hasFinePermission = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val enabledProviders = runCatching {
            locationManager.getProviders(true)
                .filterNot { it == LocationManager.PASSIVE_PROVIDER }
        }.getOrElse { return CurrentLocationResult.Failed }

        if (enabledProviders.isEmpty()) return CurrentLocationResult.ProvidersDisabled
        val providers = enabledProviders.filter {
            hasFinePermission || it == LocationManager.NETWORK_PROVIDER
        }
        if (providers.isEmpty()) return CurrentLocationResult.Failed

        var activeListener: LocationListener? = null
        return try {
            withTimeoutOrNull<CurrentLocationResult>(timeoutMillis) {
                suspendCancellableCoroutine { continuation ->
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            if (continuation.isActive) {
                                continuation.resume(CurrentLocationResult.Located(location))
                            }
                        }
                    }
                    activeListener = listener
                    continuation.invokeOnCancellation {
                        runCatching { locationManager.removeUpdates(listener) }
                    }

                    var registered = false
                    try {
                        providers.forEach { provider ->
                            locationManager.requestLocationUpdates(
                                provider,
                                0L,
                                0f,
                                listener,
                                Looper.getMainLooper(),
                            )
                            registered = true
                        }
                        if (!registered && continuation.isActive) {
                            continuation.resume(CurrentLocationResult.Failed)
                        }
                    } catch (_: SecurityException) {
                        if (continuation.isActive) {
                            continuation.resume(CurrentLocationResult.Failed)
                        }
                    } catch (_: IllegalArgumentException) {
                        if (!registered && continuation.isActive) {
                            continuation.resume(CurrentLocationResult.Failed)
                        }
                    }
                }
            } ?: CurrentLocationResult.TimedOut
        } finally {
            activeListener?.let { listener ->
                runCatching { locationManager.removeUpdates(listener) }
            }
        }
    }

    private companion object {
        const val DEFAULT_TIMEOUT_MILLIS = 15_000L
    }
}
