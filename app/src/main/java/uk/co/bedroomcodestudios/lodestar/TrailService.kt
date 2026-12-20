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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import uk.co.bedroomcodestudios.lodestar.data.Store
import uk.co.bedroomcodestudios.lodestar.data.TrackPoint

/** Keeps laying breadcrumbs with the screen off. */
class TrailService : Service() {
    private var lm: LocationManager? = null
    private var last: Location? = null
    private val listener = LocationListener { onFix(it) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Store.init(this)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Trail recording", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Recording trail")
            .setContentText("Lodestar is laying breadcrumbs")
            .setOngoing(true)
            .setContentIntent(open)
            .build()
        ServiceCompat.startForeground(
            this, 7, n,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        )
        if (Store.recording.value == null) Store.startRecording()
        if (lm == null) {
            val m = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            try {
                m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 2f, listener, Looper.getMainLooper())
                lm = m
            } catch (_: Exception) {
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun onFix(l: Location) {
        if (l.hasAccuracy() && l.accuracy > 35f) return
        val prev = last
        if (prev != null && prev.distanceTo(l) < 4f) return
        last = l
        Store.appendPoint(TrackPoint(l.latitude, l.longitude, if (l.hasAltitude()) l.altitude else null, l.time))
    }

    override fun onDestroy() {
        lm?.removeUpdates(listener)
        Store.saveRecording()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "trail"
    }
}
