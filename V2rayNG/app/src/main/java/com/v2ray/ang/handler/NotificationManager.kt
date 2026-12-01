package com.v2ray.ang.handler

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.CoreServiceManager
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.extension.delay
import com.v2ray.ang.extension.toSpeedString
import com.v2ray.ang.helper.NotificationHelper
import com.v2ray.ang.ui.mobile.main.MainActivity
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.min

data class TrafficStatsSnapshot(
    val downloadSpeed: Long = 0L,
    val uploadSpeed: Long = 0L,
    val downloaded: Long = 0L,
    val uploaded: Long = 0L
)

object NotificationManager {

    private const val NOTIFICATION_ID = 1
    private const val NOTIFICATION_PENDING_INTENT_CONTENT = 0
    private const val NOTIFICATION_PENDING_INTENT_STOP_V2RAY = 1
    private const val NOTIFICATION_PENDING_INTENT_RESTART_V2RAY = 2
    private const val NOTIFICATION_ICON_THRESHOLD = 3000
    private const val QUERY_INTERVAL_MS = 1000L
    private const val NOTIFICATION_INTERVAL_MS = 3000L

    private val _trafficStats = MutableStateFlow(TrafficStatsSnapshot())
    val trafficStats: StateFlow<TrafficStatsSnapshot> = _trafficStats

    private var mBuilder: NotificationCompat.Builder? = null
    private var speedNotificationJob: Job? = null
    private var mNotificationManager: NotificationManager? = null

    /**
     * Starts the shared traffic collector.
     *
     * The collector runs even when speed notifications are disabled,
     * because the main screen also uses these statistics.
     *
     * The first sample after every start is added to total traffic,
     * but is not used to calculate speed. This prevents screen-off
     * time from producing an inaccurate speed value after screen-on.
     */
    fun startSpeedNotification() {
        if (speedNotificationJob?.isActive == true) return
        if (!CoreServiceManager.isRunning()) return

        speedNotificationJob = CoroutineScope(Dispatchers.IO).launch {
            var previousQueryTime = System.currentTimeMillis()
            var firstSampleAfterStart = true
            var lastNotificationTime = previousQueryTime
            var lastZeroSpeed = false

            while (isActive && CoreServiceManager.isRunning()) {
                delay(QUERY_INTERVAL_MS)

                if (!isActive || !CoreServiceManager.isRunning()) {
                    break
                }

                val queryTime = System.currentTimeMillis()

                var proxyUplink = 0L
                var proxyDownlink = 0L
                var directUplink = 0L
                var directDownlink = 0L

                try {
                    CoreServiceManager.queryAllOutboundTrafficStats().forEach { stat ->
                        when {
                            stat.tag == AppConfig.TAG_DIRECT -> {
                                when (stat.direction) {
                                    AppConfig.UPLINK -> directUplink += stat.value
                                    AppConfig.DOWNLINK -> directDownlink += stat.value
                                }
                            }

                            stat.tag != AppConfig.TAG_BLOCKED -> {
                                when (stat.direction) {
                                    AppConfig.UPLINK -> proxyUplink += stat.value
                                    AppConfig.DOWNLINK -> proxyDownlink += stat.value
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    LogUtil.e(
                        AppConfig.TAG,
                        "Traffic stats query failed",
                        e
                    )
                    continue
                }

                val elapsed = (queryTime - previousQueryTime).coerceAtLeast(1L)

                val current = _trafficStats.value

                if (firstSampleAfterStart) {
                    // Count bytes accumulated since the previous polling session.
                    // Do not calculate speed from the screen-off interval.
                    _trafficStats.value = current.copy(
                        downloadSpeed = 0L,
                        uploadSpeed = 0L,
                        downloaded = current.downloaded + proxyDownlink,
                        uploaded = current.uploaded + proxyUplink
                    )

                    firstSampleAfterStart = false
                    previousQueryTime = queryTime
                    lastNotificationTime = queryTime

                    continue
                }

                val downloadSpeed = proxyDownlink * 1000L / elapsed
                val uploadSpeed = proxyUplink * 1000L / elapsed

                _trafficStats.value = current.copy(
                    downloadSpeed = downloadSpeed,
                    uploadSpeed = uploadSpeed,
                    downloaded = current.downloaded + proxyDownlink,
                    uploaded = current.uploaded + proxyUplink
                )

                previousQueryTime = queryTime

                if (
                    MmkvManager.decodeSettingsBool(AppConfig.PREF_SPEED_ENABLED) == true &&
                    queryTime - lastNotificationTime >= NOTIFICATION_INTERVAL_MS
                ) {
                    val proxyTotal = proxyUplink + proxyDownlink
                    val directTotal = directUplink + directDownlink
                    val zeroSpeed = proxyTotal + directTotal == 0L

                    if (!zeroSpeed || !lastZeroSpeed) {
                        val seconds = elapsed / 1000.0
                        val text = StringBuilder()

                        appendSpeedString(
                            text,
                            AppConfig.TAG_PROXY,
                            proxyUplink / seconds,
                            proxyDownlink / seconds
                        )

                        appendSpeedString(
                            text,
                            AppConfig.TAG_DIRECT,
                            directUplink / seconds,
                            directDownlink / seconds
                        )

                        updateNotification(
                            text.toString(),
                            proxyTotal,
                            directTotal
                        )
                    }

                    lastZeroSpeed = zeroSpeed
                    lastNotificationTime = queryTime
                }
            }

            speedNotificationJob = null
        }
    }

    /**
     * Shows the foreground notification.
     */
    fun showNotification(currentConfig: ProfileItem?) {
        val service = getService() ?: return

        val flags = PendingIntent.FLAG_IMMUTABLE or
            PendingIntent.FLAG_UPDATE_CURRENT

        val startMainIntent = Intent(service, MainActivity::class.java)

        val contentPendingIntent = PendingIntent.getActivity(
            service,
            NOTIFICATION_PENDING_INTENT_CONTENT,
            startMainIntent,
            flags
        )

        val stopV2RayIntent = Intent(AppConfig.BROADCAST_ACTION_SERVICE)
        stopV2RayIntent.`package` = AppConfig.ANG_PACKAGE
        stopV2RayIntent.putExtra("key", AppConfig.MSG_STATE_STOP)

        val stopV2RayPendingIntent = PendingIntent.getBroadcast(
            service,
            NOTIFICATION_PENDING_INTENT_STOP_V2RAY,
            stopV2RayIntent,
            flags
        )

        val restartV2RayIntent = Intent(AppConfig.BROADCAST_ACTION_SERVICE)
        restartV2RayIntent.`package` = AppConfig.ANG_PACKAGE
        restartV2RayIntent.putExtra("key", AppConfig.MSG_STATE_RESTART)

        val restartV2RayPendingIntent = PendingIntent.getBroadcast(
            service,
            NOTIFICATION_PENDING_INTENT_RESTART_V2RAY,
            restartV2RayIntent,
            flags
        )

        val channelId =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                createNotificationChannel()
            } else {
                ""
            }

        mBuilder = NotificationCompat.Builder(service, channelId)
            .setSmallIcon(R.drawable.ic_stat_kian)
            .setContentTitle(
                currentConfig?.remarks ?: service.getString(R.string.app_name)
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentPendingIntent)
            .addAction(
                R.drawable.ic_delete_24dp,
                service.getString(R.string.notification_action_stop_v2ray),
                stopV2RayPendingIntent
            )
            .addAction(
                R.drawable.ic_restore_24dp,
                service.getString(R.string.title_service_restart),
                restartV2RayPendingIntent
            )

        service.startForeground(
            NOTIFICATION_ID,
            mBuilder?.build()
        )
    }

    /**
     * Refreshes the foreground-service notification if needed.
     */
    fun ensureForeground() {
        val service = getService() ?: return
        val notification = mBuilder?.build()

        if (notification == null) {
            showNotification(null)
        } else {
            service.startForeground(NOTIFICATION_ID, notification)
        }
    }

    /**
     * Cancels the notification and resets traffic for a new connection.
     */
    fun cancelNotification() {
        speedNotificationJob?.cancel()
        speedNotificationJob = null

        _trafficStats.value = TrafficStatsSnapshot()

        val service = getService()
        service?.stopForeground(Service.STOP_FOREGROUND_REMOVE)

        mBuilder = null
        mNotificationManager = null
    }

    /**
     * Pauses traffic polling while the screen is off.
     * Accumulated totals are intentionally preserved.
     */
    fun stopSpeedNotification() {
        speedNotificationJob?.cancel()
        speedNotificationJob = null

        _trafficStats.value = _trafficStats.value.copy(
            downloadSpeed = 0L,
            uploadSpeed = 0L
        )

        updateNotification("", 0L, 0L)
    }

    /**
     * Creates the notification channel.
     */
    @RequiresApi(Build.VERSION_CODES.O)
    private fun createNotificationChannel(): String {
        val channelId = AppConfig.RAY_NG_CHANNEL_ID
        val service = getService() ?: return channelId

        NotificationHelper.ensureNotificationChannel(
            context = service,
            channelId = channelId,
            channelNameRes = R.string.notification_channel_service,
            importance = NotificationManager.IMPORTANCE_LOW
        ) {
            lightColor = Color.DKGRAY
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        return channelId
    }

    /**
     * Updates the notification with traffic information.
     */
    private fun updateNotification(
        contentText: String?,
        proxyTraffic: Long,
        directTraffic: Long
    ) {
        if (mBuilder != null) {
            when {
                proxyTraffic < NOTIFICATION_ICON_THRESHOLD &&
                    directTraffic < NOTIFICATION_ICON_THRESHOLD -> {
                    mBuilder?.setSmallIcon(R.drawable.ic_stat_kian)
                }

                proxyTraffic > directTraffic -> {
                    mBuilder?.setSmallIcon(R.drawable.ic_stat_proxy)
                }

                else -> {
                    mBuilder?.setSmallIcon(R.drawable.ic_stat_direct)
                }
            }

            mBuilder?.setStyle(
                NotificationCompat.BigTextStyle().bigText(contentText)
            )

            mBuilder?.setContentText(contentText)

            getNotificationManager()?.notify(
                NOTIFICATION_ID,
                mBuilder?.build()
            )
        }
    }

    /**
     * Gets the Android notification manager.
     */
    private fun getNotificationManager(): NotificationManager? {
        if (mNotificationManager == null) {
            val service = getService() ?: return null

            mNotificationManager =
                service.getSystemService(Context.NOTIFICATION_SERVICE)
                    as NotificationManager
        }

        return mNotificationManager
    }

    /**
     * Appends formatted upload and download speeds.
     */
    private fun appendSpeedString(
        text: StringBuilder,
        name: String?,
        up: Double,
        down: Double
    ) {
        var n = name ?: "no tag"
        n = n.take(min(n.length, 6))

        text.append(n)

        for (i in n.length..6 step 2) {
            text.append("\t")
        }

        text.append(
            "•  ${up.toLong().toSpeedString()}↑  ${down.toLong().toSpeedString()}↓\n"
        )
    }

    /**
     * Gets the service instance.
     */
    private fun getService(): Service? {
        return CoreServiceManager.serviceControl?.get()?.getService()
    }
}
