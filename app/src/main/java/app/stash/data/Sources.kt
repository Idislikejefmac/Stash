package app.stash.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.os.CancellationSignal
import android.os.SystemClock
import app.stash.domain.PositionRules
import app.stash.model.Extractor
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Where the phone was, and when that was measured ([at], wall-clock ms; null if unknown). Never leaves the phone. */
data class LocationFix(val lat: Double, val lon: Double, val accuracyM: Double?, val at: Long? = null)

/** The location ability behind its interface: the real one, or one that never knows (docs/cards/13 C item 10). */
interface LocationSource {
    /** A freshly measured position, or null. The caller limits how long it waits, by cancelling. */
    suspend fun current(): LocationFix?

    /** The positions the phone already has, unchecked: the caller applies `PositionRules.usable`. */
    fun lastKnown(): List<LocationFix>
}

object NoLocation : LocationSource {
    override suspend fun current(): LocationFix? = null
    override fun lastKnown(): List<LocationFix> = emptyList()
}

/** Platform `LocationManager`, one request at a time, only while the app is in use. No background location. */
class AndroidLocationSource(private val context: Context) : LocationSource {
    private fun granted() =
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    override suspend fun current(): LocationFix? {
        if (!granted()) return null
        return suspendCancellableCoroutine { cont ->
            try {
                val lm = context.getSystemService(LocationManager::class.java)
                val provider = if (lm.hasProvider(LocationManager.FUSED_PROVIDER)) LocationManager.FUSED_PROVIDER
                else LocationManager.GPS_PROVIDER
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                val request = LocationRequest.Builder(0L)
                    .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
                    .setDurationMillis(PositionRules.WAIT_MS)
                    .build()
                lm.getCurrentLocation(provider, request, signal, context.mainExecutor) { l ->
                    if (cont.isActive) cont.resume(l?.toFix())
                }
            } catch (e: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    @SuppressLint("MissingPermission")
    override fun lastKnown(): List<LocationFix> {
        if (!granted()) return emptyList()
        return try {
            val lm = context.getSystemService(LocationManager::class.java)
            lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull()?.toFix() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * The age comes from the time since boot, so [LocationFix.at] is on the same clock as a note's time even where the
     * satellite's clock differs from the phone's.
     */
    private fun Location.toFix(): LocationFix {
        val measuredAt = elapsedRealtimeNanos.takeIf { it > 0L }
            ?.let { System.currentTimeMillis() - (SystemClock.elapsedRealtimeNanos() - it) / 1_000_000L }
        return LocationFix(latitude, longitude, if (hasAccuracy()) accuracy.toDouble() else null, measuredAt)
    }
}

/** The hosted model ability behind its interface. Card 04 supplies the real one; until then there is none. */
fun interface HostedExtractorProvider {
    /** The hosted extractor, or null if none is registered. Whether the capability is on is decided by the pipeline. */
    fun extractor(): Extractor?
}

object NoHostedExtractor : HostedExtractorProvider {
    override fun extractor(): Extractor? = null
}
