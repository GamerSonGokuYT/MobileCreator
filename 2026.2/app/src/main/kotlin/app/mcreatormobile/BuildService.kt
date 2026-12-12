package app.mcreatormobile

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager

/**
 * Foreground service held while a build runs. A build starts a second JVM and runs for many minutes; without a
 * foreground service Android is free to freeze or kill the app as soon as it leaves the screen, which ends the build
 * half way. The service does no work itself: it only keeps the process alive and the CPU awake.
 */
class BuildService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { release(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.build_notification_channel), NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.build_notification_title))
            .setContentText(getString(R.string.build_notification_text))
            .setOngoing(true)
            .build()
        startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mcreatormobile:build")
                .apply { setReferenceCounted(false); acquire(4 * 60 * 60_000L) }
        }
        return START_NOT_STICKY
    }

    private fun release() { runCatching { wakeLock?.takeIf { it.isHeld }?.release() }; wakeLock = null }
    override fun onDestroy() { release(); super.onDestroy() }

    companion object {
        private const val CHANNEL = "build"
        private const val ID = 4207
        private const val ACTION_STOP = "app.mcreatormobile.STOP_BUILD"
        fun start(c: Context) { runCatching { c.startForegroundService(Intent(c, BuildService::class.java)) } }
        fun stop(c: Context) { runCatching { c.startService(Intent(c, BuildService::class.java).setAction(ACTION_STOP)) } }
    }
}
