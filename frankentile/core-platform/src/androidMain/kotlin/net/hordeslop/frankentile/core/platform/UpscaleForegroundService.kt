// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.platform

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

/**
 * Pure, framework-free state snapshot for Android foreground service progress notifications.
 */
internal data class UpscaleForegroundSnapshot(
    val isActive: Boolean = false,
    val generation: Long = 0L,
    val title: String = DEFAULT_TITLE,
    val subtitle: String = "",
    val progressFraction: Float = 0f,
    val progressPercent: Int = 0,
) {
    val isIndeterminate: Boolean
        get() = progressPercent <= 0 && subtitle.isBlank()

    val contentText: String
        get() = when {
            subtitle.isNotBlank() -> subtitle
            progressPercent > 0 -> "$progressPercent% complete"
            else -> "Preparing tiles…"
        }

    companion object {
        const val DEFAULT_TITLE: String = "Upscaling image"
    }
}

/**
 * Thread-safe state machine coordinating [AndroidBackgroundGuard] and [UpscaleForegroundService].
 */
internal class UpscaleForegroundStateStore {
    private val lock = Any()
    private var state = UpscaleForegroundSnapshot()

    fun begin(jobTitle: String, progressFraction: Float): UpscaleForegroundSnapshot = synchronized(lock) {
        val clamped = clampFraction(progressFraction)
        val next = UpscaleForegroundSnapshot(
            isActive = true,
            generation = state.generation + 1L,
            title = jobTitle.trim().ifEmpty { UpscaleForegroundSnapshot.DEFAULT_TITLE },
            subtitle = "",
            progressFraction = clamped,
            progressPercent = (clamped * 100f).roundToInt().coerceIn(0, 100),
        )
        state = next
        next
    }

    fun update(progressFraction: Float, subtitle: String): UpscaleForegroundSnapshot? = synchronized(lock) {
        if (!state.isActive) return null
        val clamped = clampFraction(progressFraction)
        val next = state.copy(
            subtitle = subtitle.trim(),
            progressFraction = clamped,
            progressPercent = (clamped * 100f).roundToInt().coerceIn(0, 100),
        )
        state = next
        next
    }

    fun end(): UpscaleForegroundSnapshot = synchronized(lock) {
        val next = UpscaleForegroundSnapshot(
            isActive = false,
            generation = state.generation + 1L,
            title = state.title,
            subtitle = "",
            progressFraction = 0f,
            progressPercent = 0,
        )
        state = next
        next
    }

    fun snapshot(): UpscaleForegroundSnapshot = synchronized(lock) { state }

    private fun clampFraction(value: Float): Float =
        if (value.isNaN()) 0f else value.coerceIn(0f, 1f)
}

internal object UpscaleForegroundCoordinator {
    const val CHANNEL_ID: String = "frankentile_upscale_progress"
    const val NOTIFICATION_ID: Int = 4102
    const val ACTION_START: String = "net.hordeslop.frankentile.action.UPSCALE_START"
    const val EXTRA_GENERATION: String = "net.hordeslop.frankentile.extra.GENERATION"

    private val store = UpscaleForegroundStateStore()

    @Volatile
    private var activeService: UpscaleForegroundService? = null

    fun snapshot(): UpscaleForegroundSnapshot = store.snapshot()

    fun begin(jobTitle: String, progressFraction: Float): UpscaleForegroundSnapshot =
        store.begin(jobTitle, progressFraction)

    fun update(progressFraction: Float, subtitle: String): UpscaleForegroundSnapshot? =
        store.update(progressFraction, subtitle)

    fun end(): UpscaleForegroundSnapshot = store.end()

    fun attachService(service: UpscaleForegroundService) {
        activeService = service
    }

    fun detachService(service: UpscaleForegroundService) {
        if (activeService === service) {
            activeService = null
        }
    }

    fun currentService(): UpscaleForegroundService? = activeService

    fun hasPostNotificationsPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Active Upscale Progress",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Shows progress for ongoing FrankenTile upscaling jobs."
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    fun buildNotification(context: Context, snapshot: UpscaleForegroundSnapshot): Notification {
        ensureNotificationChannel(context)
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = launchIntent?.let { intent ->
            PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(snapshot.title)
            .setContentText(snapshot.contentText)
            .setProgress(100, snapshot.progressPercent, snapshot.isIndeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(contentIntent)
            .build()
    }

    @SuppressLint("MissingPermission")
    fun updateNotificationIfPermitted(context: Context, snapshot: UpscaleForegroundSnapshot) {
        if (!hasPostNotificationsPermission(context)) return
        runCatching {
            NotificationManagerCompat.from(context).notify(
                NOTIFICATION_ID,
                buildNotification(context, snapshot),
            )
        }
    }

    fun cancelNotification(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }
}

/**
 * Dedicated `dataSync` foreground service keeping active multi-tile upscaling jobs alive
 * with a low-importance ongoing progress notification.
 */
class UpscaleForegroundService : Service() {
    private var isForeground: Boolean = false

    override fun onCreate() {
        super.onCreate()
        UpscaleForegroundCoordinator.attachService(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val expectedGeneration = intent?.getLongExtra(UpscaleForegroundCoordinator.EXTRA_GENERATION, -1L) ?: -1L
        val snapshot = UpscaleForegroundCoordinator.snapshot()

        if (!snapshot.isActive || (expectedGeneration >= 0L && expectedGeneration != snapshot.generation)) {
            // Honor startForeground contract if invoked via startForegroundService before stopping.
            if (!isForeground && intent?.action == UpscaleForegroundCoordinator.ACTION_START) {
                startForegroundSafely(UpscaleForegroundCoordinator.buildNotification(this, snapshot))
            }
            stopForegroundAndSelf(startId)
            return START_NOT_STICKY
        }

        val notification = UpscaleForegroundCoordinator.buildNotification(this, snapshot)
        if (!startForegroundSafely(notification)) {
            stopForegroundAndSelf(startId)
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ (API 35) dataSync foreground-service timeout: degrade cleanly without crashing.
        UpscaleForegroundCoordinator.cancelNotification(this)
        stopForegroundAndSelf(startId)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        UpscaleForegroundCoordinator.detachService(this)
        if (isForeground) {
            runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
            isForeground = false
        }
        UpscaleForegroundCoordinator.cancelNotification(this)
        super.onDestroy()
    }

    internal fun stopFromGuard() {
        stopForegroundAndSelf(null)
    }

    private fun startForegroundSafely(notification: Notification): Boolean {
        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        return try {
            ServiceCompat.startForeground(
                this,
                UpscaleForegroundCoordinator.NOTIFICATION_ID,
                notification,
                foregroundType,
            )
            isForeground = true
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            // Includes ForegroundServiceStartNotAllowedException on Android 12+.
            false
        }
    }

    private fun stopForegroundAndSelf(startId: Int?) {
        if (isForeground) {
            runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
            isForeground = false
        }
        UpscaleForegroundCoordinator.cancelNotification(this)
        if (startId != null) {
            stopSelf(startId)
        } else {
            stopSelf()
        }
    }
}

internal object AndroidBackgroundGuard : BackgroundGuard {
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun beginActiveJob(jobTitle: String, progressFraction: Float) {
        val snapshot = UpscaleForegroundCoordinator.begin(jobTitle, progressFraction)
        val context = AndroidPlatformContext.appContextOrNull() ?: return
        if (!UpscaleForegroundCoordinator.hasPostNotificationsPermission(context)) {
            return
        }
        mainHandler.post {
            val latest = UpscaleForegroundCoordinator.snapshot()
            if (!latest.isActive || latest.generation != snapshot.generation) return@post
            val runningService = UpscaleForegroundCoordinator.currentService()
            if (runningService != null) {
                UpscaleForegroundCoordinator.updateNotificationIfPermitted(context, latest)
                return@post
            }
            val intent = Intent(context, UpscaleForegroundService::class.java).apply {
                action = UpscaleForegroundCoordinator.ACTION_START
                putExtra(UpscaleForegroundCoordinator.EXTRA_GENERATION, latest.generation)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: SecurityException) {
                // Missing foreground service permission or restricted state: degrade without crashing job.
            } catch (_: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException (API 31+): job continues without FGS.
            }
        }
    }

    override fun updateProgress(progressFraction: Float, subtitle: String) {
        val updated = UpscaleForegroundCoordinator.update(progressFraction, subtitle) ?: return
        val context = AndroidPlatformContext.appContextOrNull() ?: return
        if (UpscaleForegroundCoordinator.currentService() != null) {
            UpscaleForegroundCoordinator.updateNotificationIfPermitted(context, updated)
        }
    }

    override fun endActiveJob() {
        UpscaleForegroundCoordinator.end()
        val context = AndroidPlatformContext.appContextOrNull() ?: return
        mainHandler.post {
            val latest = UpscaleForegroundCoordinator.snapshot()
            if (latest.isActive) return@post
            val runningService = UpscaleForegroundCoordinator.currentService()
            if (runningService != null) {
                runningService.stopFromGuard()
            } else {
                runCatching {
                    context.stopService(Intent(context, UpscaleForegroundService::class.java))
                }
                UpscaleForegroundCoordinator.cancelNotification(context)
            }
        }
    }
}
