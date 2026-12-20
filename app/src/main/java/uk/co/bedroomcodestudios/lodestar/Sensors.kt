package uk.co.bedroomcodestudios.lodestar

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Live position from the phone's own GPS chip. Works with no signal or data. */
object LocationTracker {
    val location = MutableStateFlow<Location?>(null)
    private var lm: LocationManager? = null
    private var running = false

    private val gpsListener = LocationListener { onFix(it) }
    private val netListener = LocationListener { onFix(it) }

    private fun onFix(l: Location) {
        val cur = location.value
        val isGps = l.provider == LocationManager.GPS_PROVIDER
        val curStale = cur == null || System.currentTimeMillis() - cur.time > 10_000
        if (isGps || curStale || l.accuracy < cur!!.accuracy) {
            location.value = l
            Heading.updateDeclination(l)
        }
    }

    fun start(ctx: Context) {
        if (running) return
        val m = ctx.applicationContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        lm = m
        try {
            if (location.value == null) {
                (m.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: m.getLastKnownLocation(LocationManager.NETWORK_PROVIDER))?.let { location.value = it }
            }
            if (m.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, gpsListener, Looper.getMainLooper())
            }
            if (m.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                m.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 0f, netListener, Looper.getMainLooper())
            }
            running = true
        } catch (_: SecurityException) {
        } catch (_: IllegalArgumentException) {
        }
    }

    fun stop() {
        lm?.removeUpdates(gpsListener)
        lm?.removeUpdates(netListener)
        running = false
    }

    fun restart(ctx: Context) {
        stop()
        start(ctx)
    }
}

/** True-north heading from the rotation-vector sensor (magnetometer + gyro fused). */
object Heading : SensorEventListener {
    val heading = MutableStateFlow(0f)
    /** SensorManager accuracy: 0 unreliable .. 3 high */
    val accuracy = MutableStateFlow(SensorManager.SENSOR_STATUS_ACCURACY_HIGH)
    val available = MutableStateFlow(true)
    private var declination = 0f
    private var sm: SensorManager? = null
    private var sx = 0.0
    private var sy = 0.0
    private var primed = false
    private val r = FloatArray(9)
    private val remapped = FloatArray(9)
    private val o = FloatArray(3)

    fun updateDeclination(l: Location) {
        declination = GeomagneticField(l.latitude.toFloat(), l.longitude.toFloat(), l.altitude.toFloat(), System.currentTimeMillis()).declination
    }

    fun start(ctx: Context) {
        val m = ctx.applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        sm = m
        val s = m.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: m.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
        available.value = s != null
        if (s != null) m.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        sm?.unregisterListener(this)
        primed = false
    }

    override fun onSensorChanged(e: SensorEvent) {
        try {
            SensorManager.getRotationMatrixFromVector(r, e.values)
        } catch (_: IllegalArgumentException) {
            SensorManager.getRotationMatrixFromVector(r, e.values.copyOf(4))
        }
        // r[8] ~ how flat the phone is. When held upright, use the direction the back of the phone faces.
        val upright = abs(r[8]) < 0.45f
        if (upright) {
            SensorManager.remapCoordinateSystem(r, SensorManager.AXIS_X, SensorManager.AXIS_Z, remapped)
            SensorManager.getOrientation(remapped, o)
        } else {
            SensorManager.getOrientation(r, o)
        }
        val az = o[0].toDouble()
        val a = 0.18
        if (!primed) {
            sx = cos(az); sy = sin(az); primed = true
        } else {
            sx += a * (cos(az) - sx)
            sy += a * (sin(az) - sy)
        }
        val deg = Math.toDegrees(atan2(sy, sx)) + declination
        heading.value = (((deg % 360.0) + 360.0) % 360.0).toFloat()
    }

    override fun onAccuracyChanged(sensor: Sensor?, acc: Int) {
        accuracy.value = acc
    }
}
