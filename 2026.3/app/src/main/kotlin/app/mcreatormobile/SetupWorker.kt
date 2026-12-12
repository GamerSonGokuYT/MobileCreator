package app.mcreatormobile

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.mcreatormobile.gradle.FailureKind
import app.mcreatormobile.gradle.Phase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Installs Java and Gradle in the background. Idempotent: components that already verified are
 * skipped, so a restart (app killed, no network, reboot) simply continues.
 */
class SetupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(applicationContext.getString(R.string.setup_title))

    private fun foregroundInfo(text: String): ForegroundInfo {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, applicationContext.getString(R.string.setup_title), NotificationManager.IMPORTANCE_LOW))
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(applicationContext.getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .build()
        // Android 14+ (targetSdk 34+) throws MissingForegroundServiceTypeException when no type is given.
        return if (android.os.Build.VERSION.SDK_INT >= 29)
            ForegroundInfo(NOTIFICATION_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION_ID, n)
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        // A restarted worker must not resume downloads after the user has revoked file access.
        if (android.os.Build.VERSION.SDK_INT >= 30 && !android.os.Environment.isExternalStorageManager()) {
            return@withContext Result.failure()
        }
        val c = (applicationContext as MobileCreatorApp).container
        setForeground(foregroundInfo(applicationContext.getString(R.string.setup_running)))
        c.initializeAfterStoragePermission()
        c.runtimeLayout.setupComplete.delete()
        c.tracker.replaceAll(c.setup.status())
        val summary = c.setup.run({ c.tracker.update(it) }, { isStopped })
        when {
            isStopped -> Result.retry()
            summary.complete -> {
                c.runtimeLayout.setupComplete.writeText("ok")
                Result.success()
            }
            summary.failed.values.any { it == FailureKind.NO_NETWORK } -> Result.retry()
            else -> Result.failure()
        }
    }

    companion object {
        const val UNIQUE_NAME = "mobile-creator-setup"
        private const val CHANNEL = "setup"
        private const val NOTIFICATION_ID = 1001

        /** Starts setup unless it is already queued or running (KEEP). */
        fun enqueue(context: Context, replace: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<SetupWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_NAME, if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request,
            )
        }

        fun cancel(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME) }
    }
}
