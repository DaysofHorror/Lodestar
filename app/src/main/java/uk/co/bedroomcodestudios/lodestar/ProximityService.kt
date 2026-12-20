package uk.co.bedroomcodestudios.lodestar

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import uk.co.bedroomcodestudios.lodestar.data.Store
import uk.co.bedroomcodestudios.lodestar.util.Geo

/**
 * Watches your position in the background and buzzes when you come within the
 * alert radius of any pin marked "Alert me when I'm near". Each pin alerts once,
 * then re-arms after you've moved well away from it.
 */
class ProximityService : Service() {
    private var lm: LocationManager? = null
    private val inside = mutableSetOf<String>()
    private val listener = LocationListener { onFix(it) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Store.init(this)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(WATCH_CHANNEL, "Proximity watch", NotificationManager.IMPORTANCE_MIN))
        nm.createNotificationChannel(
            NotificationChannel(ALERT_CHANNEL, "Near a pin", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                vibrationPattern = PATTERN
            }
        )
        try {
            ServiceCompat.startForeground(
                this, 8, watchNotification(),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
            )
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Store.settings.value.alertsOn) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (lm == null) {
            val m = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            try {
                m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 4000L, 5f, listener, Looper.getMainLooper())
                if (m.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    m.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 15000L, 10f, listener, Looper.getMainLooper())
                }
                lm = m
            } catch (_: Exception) {
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun watchNotification() = NotificationCompat.Builder(this, WATCH_CHANNEL)
        .setSmallIcon(R.drawable.ic_stat)
        .setContentTitle("Proximity alerts on")
        .setContentText(
            Store.pins.value.count { it.alert }.let { n -> if (n == 1) "Watching 1 pin" else "Watching $n pins" }
        )
        .setOngoing(true)
        .setContentIntent(openApp())
        .build()

    private fun openApp() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun onFix(l: Location) {
        val s = Store.settings.value
        if (!s.alertsOn) {
            stopSelf()
            return
        }
        // a rough network fix could set alerts off in the wrong place
        if (l.hasAccuracy() && l.accuracy > s.alertRadius) return
        val radius = s.alertRadius.toDouble()
        val watched = Store.pins.value.filter { it.alert }
        inside.retainAll(watched.map { it.id }.toSet())
        watched.forEach { p ->
            val d = Geo.distance(l.latitude, l.longitude, p.lat, p.lon)
            if (d <= radius && p.id !in inside) {
                inside += p.id
                alert(p.id, p.name, d, s.metric)
            } else if (d > radius * 1.5 + 20) {
                inside -= p.id
            }
        }
    }

    private fun alert(id: String, name: String, d: Double, metric: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val n = NotificationCompat.Builder(this, ALERT_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("You're near $name")
            .setContentText("${Geo.formatDistance(d, metric)} away · tap to open Lodestar")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
        try {
            nm.notify(1000 + (id.hashCode() and 0xFFFF), n)
        } catch (_: SecurityException) {
        }
        // buzz even if notifications are muted
        try {
            val v = if (Build.VERSION.SDK_INT >= 31) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            v.vibrate(VibrationEffect.createWaveform(PATTERN, -1))
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        lm?.removeUpdates(listener)
        super.onDestroy()
    }

    companion object {
        const val WATCH_CHANNEL = "watch"
        const val ALERT_CHANNEL = "near"
        private val PATTERN = longArrayOf(0, 350, 150, 350, 150, 600)

        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, ProximityService::class.java))
            } catch (_: Exception) {
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, ProximityService::class.java))
        }
    }
}
