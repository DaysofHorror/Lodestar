package uk.co.bedroomcodestudios.lodestar.util

import uk.co.bedroomcodestudios.lodestar.data.Pin
import uk.co.bedroomcodestudios.lodestar.data.Store
import uk.co.bedroomcodestudios.lodestar.data.TrackPoint
import uk.co.bedroomcodestudios.lodestar.data.Trail
import java.time.Instant
import java.util.Locale

object Gpx {
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun unesc(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    fun write(trail: Trail?, pins: List<Pin>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<gpx version=\"1.1\" creator=\"Lodestar - Bedroom Code Studios\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        pins.forEach { p ->
            append(String.format(Locale.US, "  <wpt lat=\"%.7f\" lon=\"%.7f\">", p.lat, p.lon))
            p.alt?.let { append(String.format(Locale.US, "<ele>%.1f</ele>", it)) }
            append("<name>${esc(p.name)}</name></wpt>\n")
        }
        if (trail != null) {
            append("  <trk><name>${esc(trail.name)}</name><trkseg>\n")
            trail.points.forEach { p ->
                append(String.format(Locale.US, "    <trkpt lat=\"%.7f\" lon=\"%.7f\">", p.lat, p.lon))
                p.alt?.let { append(String.format(Locale.US, "<ele>%.1f</ele>", it)) }
                if (p.time > 0) append("<time>${Instant.ofEpochMilli(p.time)}</time>")
                append("</trkpt>\n")
            }
            append("  </trkseg></trk>\n")
        }
        append("</gpx>\n")
    }

    private val pointRe = Regex("""<(wpt|trkpt|rtept)\b([^>]*?)(/>|>(.*?)</\1>)""", RegexOption.DOT_MATCHES_ALL)
    private val latRe = Regex("""lat\s*=\s*["']([-0-9.eE+]+)["']""")
    private val lonRe = Regex("""lon\s*=\s*["']([-0-9.eE+]+)["']""")
    private val nameRe = Regex("""<name>(.*?)</name>""", RegexOption.DOT_MATCHES_ALL)
    private val eleRe = Regex("""<ele>([-0-9.eE+]+)</ele>""")
    private val timeRe = Regex("""<time>([^<]+)</time>""")
    private val blockRe = Regex("""<(trk|rte)\b.*?</\1>""", RegexOption.DOT_MATCHES_ALL)

    /** Waypoints become pins (group "Imported"); each track or route becomes a trail. */
    fun read(text: String, fileName: String): Pair<List<Pin>, List<Trail>> {
        val pins = mutableListOf<Pin>()
        val trails = mutableListOf<Trail>()
        val withoutBlocks = blockRe.replace(text, "")
        pointRe.findAll(withoutBlocks).filter { it.groupValues[1] == "wpt" }.forEachIndexed { i, m ->
            val lat = latRe.find(m.groupValues[2])?.groupValues?.get(1)?.toDoubleOrNull() ?: return@forEachIndexed
            val lon = lonRe.find(m.groupValues[2])?.groupValues?.get(1)?.toDoubleOrNull() ?: return@forEachIndexed
            val body = m.groupValues[4]
            val name = nameRe.find(body)?.groupValues?.get(1)?.let { unesc(it.trim()) } ?: "Waypoint ${i + 1}"
            val ele = eleRe.find(body)?.groupValues?.get(1)?.toDoubleOrNull()
            pins += Store.newPin(lat, lon, ele, null, name, "Imported")
        }
        blockRe.findAll(text).forEachIndexed { i, b ->
            val block = b.value
            val inner = pointRe.findAll(block).toList()
            val name = nameRe.find(block.substringBefore("<trkpt").substringBefore("<rtept"))?.groupValues?.get(1)?.let { unesc(it.trim()) }
                ?: "${fileName.substringBeforeLast('.')} ${i + 1}"
            val pts = inner.mapNotNull { m ->
                val lat = latRe.find(m.groupValues[2])?.groupValues?.get(1)?.toDoubleOrNull() ?: return@mapNotNull null
                val lon = lonRe.find(m.groupValues[2])?.groupValues?.get(1)?.toDoubleOrNull() ?: return@mapNotNull null
                val body = m.groupValues[4]
                val ele = eleRe.find(body)?.groupValues?.get(1)?.toDoubleOrNull()
                val time = timeRe.find(body)?.groupValues?.get(1)?.let { runCatching { Instant.parse(it.trim()).toEpochMilli() }.getOrNull() } ?: 0L
                TrackPoint(lat, lon, ele, time)
            }
            if (pts.size >= 2) trails += Trail(Store.newId(), name, pts, System.currentTimeMillis())
        }
        return pins to trails
    }
}
