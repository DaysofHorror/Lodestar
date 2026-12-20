package uk.co.bedroomcodestudios.lodestar.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class Pin(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val alt: Double?,
    val accuracy: Float?,
    val icon: String,
    val group: String,
    val favorite: Boolean,
    val created: Long,
    val note: String = "",
    /** File name of the pin's photo in filesDir/photos, or "" for none */
    val photo: String = "",
    /** Buzz when you come within the alert radius */
    val alert: Boolean = false
)

data class TrackPoint(val lat: Double, val lon: Double, val alt: Double?, val time: Long)

data class Trail(val id: String, val name: String, val points: List<TrackPoint>, val created: Long)

data class Settings(
    val metric: Boolean = true,
    val nightMode: Boolean = false,
    val amoled: Boolean = false,
    val keepScreenOn: Boolean = true,
    val haptics: Boolean = true,
    val gameBest: Int = 0,
    val alertsOn: Boolean = false,
    val alertRadius: Int = 100
)

object Store {
    private lateinit var file: File
    private lateinit var recFile: File
    private var ready = false

    val pins = MutableStateFlow<List<Pin>>(emptyList())
    val trails = MutableStateFlow<List<Trail>>(emptyList())
    val settings = MutableStateFlow(Settings())
    /** null when not recording */
    val recording = MutableStateFlow<List<TrackPoint>?>(null)
    val recordingStart = MutableStateFlow(0L)
    /** Text or geo: link shared into the app, waiting to become a pin */
    val incoming = MutableStateFlow<String?>(null)

    var lastGroup: String = ""
        private set

    @Synchronized
    fun init(ctx: Context) {
        if (ready) return
        ready = true
        file = File(ctx.filesDir, "lodestar.json")
        recFile = File(ctx.filesDir, "recording.json")
        val imperialCountries = setOf("US", "GB", "LR", "MM")
        settings.value = Settings(metric = Locale.getDefault().country !in imperialCountries)
        if (file.exists()) {
            try {
                applyJson(JSONObject(file.readText()), replace = true)
            } catch (_: Exception) {
            }
        }
        // A recording left behind by a killed app becomes a saved trail.
        if (recFile.exists()) {
            try {
                val pts = pointsFrom(JSONArray(recFile.readText()))
                if (pts.size >= 2) {
                    trails.value = listOf(Trail(newId(), "Recovered trail · " + stamp(pts.first().time), pts, pts.first().time)) + trails.value
                    save()
                }
            } catch (_: Exception) {
            }
            recFile.delete()
        }
    }

    fun newId(): String = UUID.randomUUID().toString()

    fun stamp(t: Long): String = SimpleDateFormat("d MMM HH:mm", Locale.UK).format(Date(t))

    fun newPin(lat: Double, lon: Double, alt: Double?, acc: Float?, name: String, group: String = lastGroup) =
        Pin(newId(), name, lat, lon, alt, acc, "pin", group, false, System.currentTimeMillis())

    // ---------- pins ----------
    fun upsertPin(p: Pin) {
        val list = pins.value
        pins.value = if (list.any { it.id == p.id }) list.map { if (it.id == p.id) p else it } else list + p
        lastGroup = p.group
        save()
    }

    fun deletePin(id: String) {
        pins.value = pins.value.filterNot { it.id == id }
        save()
    }

    // ---------- trails ----------
    fun renameTrail(id: String, name: String) {
        trails.value = trails.value.map { if (it.id == id) it.copy(name = name) else it }
        save()
    }

    fun deleteTrail(id: String) {
        trails.value = trails.value.filterNot { it.id == id }
        save()
    }

    fun addTrail(t: Trail) {
        trails.value = listOf(t) + trails.value
        save()
    }

    fun startRecording() {
        if (recording.value != null) return
        recording.value = emptyList()
        recordingStart.value = System.currentTimeMillis()
        saveRecording()
    }

    @Synchronized
    fun appendPoint(p: TrackPoint) {
        val cur = recording.value ?: return
        val next = cur + p
        recording.value = next
        if (next.size % 5 == 0) saveRecording()
    }

    @Synchronized
    fun saveRecording() {
        val pts = recording.value ?: return
        try {
            recFile.writeText(pointsJson(pts).toString())
        } catch (_: Exception) {
        }
    }

    /** Ends the recording; saves it as a trail if it has at least two points. */
    @Synchronized
    fun finishRecording(name: String?): Trail? {
        val pts = recording.value ?: return null
        recording.value = null
        recFile.delete()
        if (name == null || pts.size < 2) return null
        val t = Trail(newId(), name, pts, recordingStart.value)
        addTrail(t)
        return t
    }

    // ---------- settings ----------
    fun updateSettings(f: (Settings) -> Settings) {
        settings.value = f(settings.value)
        save()
    }

    // ---------- persistence ----------
    @Synchronized
    fun save() {
        if (!ready) return
        try {
            val tmp = File(file.parentFile, "lodestar.tmp")
            tmp.writeText(toJson().toString())
            tmp.renameTo(file)
        } catch (_: Exception) {
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("app", "Lodestar")
        put("version", 1)
        put("pins", JSONArray().apply { pins.value.forEach { put(pinJson(it)) } })
        put("trails", JSONArray().apply { trails.value.forEach { put(trailJson(it)) } })
        val s = settings.value
        put("settings", JSONObject().apply {
            put("metric", s.metric); put("night", s.nightMode); put("amoled", s.amoled)
            put("screenOn", s.keepScreenOn); put("haptics", s.haptics); put("best", s.gameBest)
            put("alertsOn", s.alertsOn); put("alertRadius", s.alertRadius)
        })
        put("lastGroup", lastGroup)
    }

    /** Import: replace=false merges by id (used for backups). Returns counts. */
    fun applyJson(o: JSONObject, replace: Boolean): Pair<Int, Int> {
        val newPins = mutableListOf<Pin>()
        o.optJSONArray("pins")?.let { a -> for (i in 0 until a.length()) newPins += pinFrom(a.getJSONObject(i)) }
        val newTrails = mutableListOf<Trail>()
        o.optJSONArray("trails")?.let { a -> for (i in 0 until a.length()) newTrails += trailFrom(a.getJSONObject(i)) }
        if (replace) {
            pins.value = newPins
            trails.value = newTrails
            o.optJSONObject("settings")?.let { s ->
                settings.value = Settings(
                    metric = s.optBoolean("metric", settings.value.metric),
                    nightMode = s.optBoolean("night"),
                    amoled = s.optBoolean("amoled"),
                    keepScreenOn = s.optBoolean("screenOn", true),
                    haptics = s.optBoolean("haptics", true),
                    gameBest = s.optInt("best"),
                    alertsOn = s.optBoolean("alertsOn"),
                    alertRadius = s.optInt("alertRadius", 100)
                )
            }
            lastGroup = o.optString("lastGroup", "")
        } else {
            val pinIds = pins.value.map { it.id }.toSet()
            val trailIds = trails.value.map { it.id }.toSet()
            pins.value = pins.value + newPins.filter { it.id !in pinIds }
            trails.value = trails.value + newTrails.filter { it.id !in trailIds }
            save()
        }
        return newPins.size to newTrails.size
    }

    fun addImported(newPins: List<Pin>, newTrails: List<Trail>) {
        pins.value = pins.value + newPins
        trails.value = newTrails + trails.value
        save()
    }

    private fun pinJson(p: Pin) = JSONObject().apply {
        put("id", p.id); put("name", p.name); put("lat", p.lat); put("lon", p.lon)
        p.alt?.let { put("alt", it) }
        p.accuracy?.let { put("acc", it.toDouble()) }
        put("icon", p.icon); put("group", p.group); put("fav", p.favorite)
        put("created", p.created); put("note", p.note)
        if (p.photo.isNotBlank()) put("photo", p.photo)
        put("alert", p.alert)
    }

    private fun pinFrom(o: JSONObject) = Pin(
        id = o.optString("id").ifBlank { newId() },
        name = o.optString("name", "Pin"),
        lat = o.getDouble("lat"),
        lon = o.getDouble("lon"),
        alt = if (o.has("alt")) o.getDouble("alt") else null,
        accuracy = if (o.has("acc")) o.getDouble("acc").toFloat() else null,
        icon = o.optString("icon", "pin"),
        group = o.optString("group", ""),
        favorite = o.optBoolean("fav"),
        created = o.optLong("created"),
        note = o.optString("note", ""),
        photo = o.optString("photo", ""),
        alert = o.optBoolean("alert")
    )

    private fun trailJson(t: Trail) = JSONObject().apply {
        put("id", t.id); put("name", t.name); put("created", t.created)
        put("points", pointsJson(t.points))
    }

    private fun trailFrom(o: JSONObject) = Trail(
        o.optString("id").ifBlank { newId() },
        o.optString("name", "Trail"),
        pointsFrom(o.optJSONArray("points") ?: JSONArray()),
        o.optLong("created")
    )

    private fun pointsJson(pts: List<TrackPoint>) = JSONArray().apply {
        pts.forEach { p ->
            put(JSONArray().put(p.lat).put(p.lon).put(p.alt ?: JSONObject.NULL).put(p.time))
        }
    }

    private fun pointsFrom(a: JSONArray): List<TrackPoint> {
        val out = ArrayList<TrackPoint>(a.length())
        for (i in 0 until a.length()) {
            val p = a.getJSONArray(i)
            out += TrackPoint(p.getDouble(0), p.getDouble(1), if (p.isNull(2)) null else p.getDouble(2), p.optLong(3))
        }
        return out
    }
}
