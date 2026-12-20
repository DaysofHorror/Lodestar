package uk.co.bedroomcodestudios.lodestar.util

import uk.co.bedroomcodestudios.lodestar.data.Pin
import uk.co.bedroomcodestudios.lodestar.data.TrackPoint
import uk.co.bedroomcodestudios.lodestar.data.Trail
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class SunTimes(val rise: ZonedDateTime?, val set: ZonedDateTime?, val note: String?)

object Geo {
    private const val R = 6371008.8

    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = p2 - p1
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2).pow(2) + cos(p1) * cos(p2) * sin(dl / 2).pow(2)
        return 2 * R * asin(min(1.0, sqrt(a)))
    }

    fun distance(a: TrackPoint, b: TrackPoint) = distance(a.lat, a.lon, b.lat, b.lon)

    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    /** Wrap any angle to [-180, 180). */
    fun wrap180(d: Double): Double = ((d % 360.0) + 540.0) % 360.0 - 180.0
    fun wrap180(d: Float): Float = ((d % 360f) + 540f) % 360f - 180f
    fun norm360(d: Double): Double = ((d % 360.0) + 360.0) % 360.0

    private val cardinals = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
    fun cardinal(deg: Double): String = cardinals[((norm360(deg) / 22.5) + 0.5).toInt() % 16]

    fun splitDistance(m: Double, metric: Boolean): Pair<String, String> {
        return if (metric) {
            when {
                m < 1000 -> "${m.roundToInt()}" to "m"
                m < 10000 -> String.format(Locale.UK, "%.2f", m / 1000) to "km"
                else -> String.format(Locale.UK, "%.1f", m / 1000) to "km"
            }
        } else {
            val mi = m / 1609.344
            when {
                mi < 0.1 -> "${(m * 3.28084).roundToInt()}" to "ft"
                mi < 10 -> String.format(Locale.UK, "%.2f", mi) to "mi"
                else -> String.format(Locale.UK, "%.1f", mi) to "mi"
            }
        }
    }

    fun formatDistance(m: Double, metric: Boolean): String = splitDistance(m, metric).let { "${it.first} ${it.second}" }

    fun formatAlt(m: Double, metric: Boolean): String =
        if (metric) "${m.roundToInt()} m" else "${(m * 3.28084).roundToInt()} ft"

    fun formatSpeed(mps: Float, metric: Boolean): Pair<String, String> =
        if (metric) String.format(Locale.UK, "%.1f", mps * 3.6f) to "km/h"
        else String.format(Locale.UK, "%.1f", mps * 2.23694f) to "mph"

    fun formatDuration(seconds: Double): String {
        val s = seconds.toLong()
        val h = s / 3600
        val m = (s % 3600) / 60
        return when {
            h > 0 -> "${h} h ${m} min"
            m > 0 -> "$m min"
            else -> "${s} s"
        }
    }

    fun formatCoords(lat: Double, lon: Double): String = String.format(
        Locale.UK, "%.5f° %s, %.5f° %s",
        abs(lat), if (lat >= 0) "N" else "S", abs(lon), if (lon >= 0) "E" else "W"
    )

    fun plainCoords(lat: Double, lon: Double): String = String.format(Locale.US, "%.6f, %.6f", lat, lon)

    private val decimalPair = Regex("""(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)""")
    private val hemiPair = Regex("""(\d{1,2}(?:\.\d+)?)°?\s*([NSns])[,\s]+(\d{1,3}(?:\.\d+)?)°?\s*([EWew])""")
    private val label = Regex("""\(([^)]+)\)""")

    /** Finds a lat/lon pair in pasted text, a geo: link or a maps URL. */
    fun parseCoords(text: String): Pair<Double, Double>? {
        val t = java.net.URLDecoder.decode(text.replace("+", " "), "UTF-8")
        hemiPair.find(t)?.let { m ->
            var lat = m.groupValues[1].toDouble()
            var lon = m.groupValues[3].toDouble()
            if (m.groupValues[2].equals("S", true)) lat = -lat
            if (m.groupValues[4].equals("W", true)) lon = -lon
            if (valid(lat, lon)) return lat to lon
        }
        for (m in decimalPair.findAll(t)) {
            val lat = m.groupValues[1].toDouble()
            val lon = m.groupValues[2].toDouble()
            if (valid(lat, lon) && !(lat == 0.0 && lon == 0.0)) return lat to lon
        }
        return null
    }

    fun parseLabel(text: String): String? = try {
        label.find(java.net.URLDecoder.decode(text.replace("+", " "), "UTF-8"))?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: Exception) {
        null
    }

    private fun valid(lat: Double, lon: Double) = lat in -90.0..90.0 && lon in -180.0..180.0

    // ---------- trails ----------
    fun length(pts: List<TrackPoint>): Double {
        var d = 0.0
        for (i in 1 until pts.size) d += distance(pts[i - 1], pts[i])
        return d
    }

    /** Climb and descent with a 3 m dead-band so GPS noise isn't counted. */
    fun climb(pts: List<TrackPoint>): Pair<Double, Double> {
        var up = 0.0
        var down = 0.0
        var ref: Double? = null
        for (p in pts) {
            val a = p.alt ?: continue
            val r = ref
            if (r == null) {
                ref = a
                continue
            }
            if (a - r >= 3) { up += a - r; ref = a }
            else if (r - a >= 3) { down += r - a; ref = a }
        }
        return up to down
    }

    fun duration(t: Trail): Long =
        if (t.points.size < 2) 0 else (t.points.last().time - t.points.first().time) / 1000

    // ---------- sun ----------
    fun sunTimes(lat: Double, lon: Double, date: LocalDate, zone: ZoneId): SunTimes {
        val n = (date.toEpochDay() + 2440588 - 2451545).toDouble() + 0.0008
        val jStar = n - lon / 360.0
        val m = (357.5291 + 0.98560028 * jStar).mod(360.0)
        val mr = Math.toRadians(m)
        val c = 1.9148 * sin(mr) + 0.02 * sin(2 * mr) + 0.0003 * sin(3 * mr)
        val lam = (m + c + 180.0 + 102.9372).mod(360.0)
        val lr = Math.toRadians(lam)
        val jTransit = 2451545.0 + jStar + 0.0053 * sin(mr) - 0.0069 * sin(2 * lr)
        val sinD = sin(lr) * sin(Math.toRadians(23.4397))
        val cosD = cos(asin(sinD))
        val phi = Math.toRadians(lat)
        val cosW = (sin(Math.toRadians(-0.833)) - sin(phi) * sinD) / (cos(phi) * cosD)
        if (cosW > 1) return SunTimes(null, null, "Sun stays down today")
        if (cosW < -1) return SunTimes(null, null, "Sun stays up today")
        val w = Math.toDegrees(acos(cosW))
        fun toZ(j: Double) = Instant.ofEpochMilli(((j - 2440587.5) * 86400000.0).toLong()).atZone(zone)
        return SunTimes(toZ(jTransit - w / 360.0), toZ(jTransit + w / 360.0), null)
    }

    fun pinDistance(p: Pin, lat: Double, lon: Double) = distance(lat, lon, p.lat, p.lon)
}
