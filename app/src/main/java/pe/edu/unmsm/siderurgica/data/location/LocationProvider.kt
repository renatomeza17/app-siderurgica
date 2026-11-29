package pe.edu.unmsm.siderurgica.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Ubicación actual con mensajes claros cuando falta el permiso o el GPS está apagado. */
class LocationProvider(private val context: Context) {
    data class Fix(val latitude: Double, val longitude: Double, val accuracyMeters: Double, val capturedAt: Long)

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun gpsEnabled(): Boolean = LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java))

    @SuppressLint("MissingPermission")
    suspend fun current(): Fix {
        check(hasPermission()) { "Permite el acceso a la ubicación para registrar la salida o la entrega. Tu avance sigue en pantalla." }
        check(gpsEnabled()) { "Activa el GPS (ubicación) del teléfono y vuelve a intentar. Tu avance sigue en pantalla." }
        val client = LocationServices.getFusedLocationProviderClient(context)
        val cancel = CancellationTokenSource()
        val location = try {
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cancel.token).await() ?: client.lastLocation.await()
        } catch (e: CancellationException) { cancel.cancel(); throw e }
        checkNotNull(location) { "No se pudo obtener la ubicación. Sal a un lugar abierto y vuelve a intentar." }
        // La hora del fix es la de captura real; se conserva aunque la sincronización ocurra después.
        return Fix(location.latitude, location.longitude, location.accuracy.toDouble(),
            if (location.time > 0) location.time else System.currentTimeMillis())
    }
}
