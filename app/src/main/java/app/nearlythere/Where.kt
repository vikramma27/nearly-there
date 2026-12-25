package app.nearlythere

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import app.nearlythere.engine.Fix
import app.nearlythere.engine.Spot
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull

/** The phone's position, straight from Android, so it also works on phones without Google Play services. */
class Where(private val c: Context) {
    enum class Allowed { NO, ROUGH, EXACT }

    private val m = c.getSystemService(LocationManager::class.java)
    private fun has(p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED
    val allowed get() = when { has(Manifest.permission.ACCESS_FINE_LOCATION) -> Allowed.EXACT; has(Manifest.permission.ACCESS_COARSE_LOCATION) -> Allowed.ROUGH; else -> Allowed.NO }
    val isOn get() = LocationManagerCompat.isLocationEnabled(m)

    /** Readings while someone collects them. Ends with a SecurityException when the permission is taken away. */
    @SuppressLint("MissingPermission")
    fun fixes(every: Long): Flow<Fix> = callbackFlow {
        if (allowed == Allowed.NO) throw SecurityException()
        var lastGps = 0L
        val l = object : LocationListener {
            override fun onLocationChanged(x: Location) {
                val at = x.elapsedRealtimeNanos / 1_000_000
                // The coarse network reading only helps while the exact one is silent, else the pin would hop between the two.
                if (x.provider == LocationManager.NETWORK_PROVIDER) { if (at - lastGps < 15_000) return } else lastGps = at
                @Suppress("DEPRECATION") val mock = if (Build.VERSION.SDK_INT >= 31) x.isMock else x.isFromMockProvider
                if (x.latitude in -90.0..90.0 && x.longitude in -180.0..180.0) trySend(Fix(Spot(x.latitude, x.longitude), if (x.hasAccuracy()) x.accuracy else 50f, at, mock))
            }
            override fun onProviderEnabled(p: String) {}
            override fun onProviderDisabled(p: String) {}
            @Deprecated("Only called before Android 10") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        }
        val all = m.allProviders
        val use = if (Build.VERSION.SDK_INT >= 31 && LocationManager.FUSED_PROVIDER in all) listOf(LocationManager.FUSED_PROVIDER)
            else listOfNotNull(LocationManager.GPS_PROVIDER.takeIf { it in all && allowed == Allowed.EXACT }, LocationManager.NETWORK_PROVIDER.takeIf { it in all })
        for (p in use) m.requestLocationUpdates(p, every, 0f, l, Looper.getMainLooper())
        awaitClose { m.removeUpdates(l) }
    }

    /** One reading for the start point. Takes a good one at once, otherwise the best of the time given. */
    suspend fun once(): Fix? {
        var best: Fix? = null
        val good = withTimeoutOrNull(12_000) {
            fixes(1_000).firstOrNull { f -> if (!f.mock && f.accuracy < (best?.accuracy ?: Float.MAX_VALUE)) best = f; !f.mock && f.accuracy <= 50f }
        }
        return good ?: best
    }
}
