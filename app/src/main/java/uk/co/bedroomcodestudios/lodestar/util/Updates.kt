package uk.co.bedroomcodestudios.lodestar.util

import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Asks GitHub whether a newer build of Lodestar has been published.
 * Only runs when you tap "Check for updates"; nothing about you is sent.
 */
object Updates {
    private const val API = "https://api.github.com/repos/DaysofHorror/Lodestar/releases/tags/latest"
    const val PAGE = "https://github.com/DaysofHorror/Lodestar/releases/latest"

    sealed interface Result {
        data class Available(val build: Int, val url: String) : Result
        data object UpToDate : Result
        data class Failed(val why: String) : Result
    }

    fun installedBuild(ctx: Context): Int = try {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else @Suppress("DEPRECATION") info.versionCode
    } catch (_: Exception) {
        0
    }

    fun installedName(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "1.0"
    } catch (_: Exception) {
        "1.0"
    }

    /** Blocking — call off the main thread. */
    fun check(ctx: Context): Result {
        val conn = try {
            URL(API).openConnection() as HttpURLConnection
        } catch (_: Exception) {
            return Result.Failed("Couldn't reach GitHub")
        }
        return try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "Lodestar-Android")
            val code = conn.responseCode
            if (code != 200) return Result.Failed("GitHub said $code — try again later")
            val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val build = Regex("""Build (\d+)""").find(o.optString("body"))?.groupValues?.get(1)?.toIntOrNull()
                ?: return Result.Failed("Couldn't read the latest build number")
            val assets = o.optJSONArray("assets")
            var url = PAGE
            if (assets != null) for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk")) url = a.optString("browser_download_url", PAGE)
            }
            if (build > installedBuild(ctx)) Result.Available(build, url) else Result.UpToDate
        } catch (_: java.io.IOException) {
            Result.Failed("No internet connection")
        } catch (_: Exception) {
            Result.Failed("Something went wrong checking for updates")
        } finally {
            conn.disconnect()
        }
    }
}
