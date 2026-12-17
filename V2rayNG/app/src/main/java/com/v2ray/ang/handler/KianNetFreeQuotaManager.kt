package com.v2ray.ang.handler

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object KianNetFreeQuotaManager {
    private const val KEY_DATE = "KIANET_FREE_QUOTA_DATE"
    private const val KEY_USED = "KIANET_FREE_QUOTA_USED_MS"
    private const val KEY_ENABLED = "KIANET_FREE_QUOTA_ENABLED"
    private const val KEY_TOTAL_MINUTES = "KIANET_FREE_QUOTA_TOTAL_MINUTES"
    private const val KEY_FIRST_MINUTES = "KIANET_FREE_QUOTA_FIRST_MINUTES"
    private const val DEFAULT_TOTAL_MINUTES = 70L
    private const val DEFAULT_FIRST_MINUTES = 40L
    private const val TICK_MS = 1000L

    private val lock = Any()
    private val handler = Handler(Looper.getMainLooper())

    private var active = false
    private var baseUsed = 0L
    private var startedAt = 0L
    private var callback: ((Boolean) -> Unit)? = null
    private var ticker: Runnable? = null

    private fun totalLimitMs(): Long =
        MmkvManager.decodeSettingsLong(KEY_TOTAL_MINUTES, DEFAULT_TOTAL_MINUTES)
            .coerceIn(2L, 1440L) * 60_000L

    private fun firstLimitMs(): Long {
        val totalMinutes = totalLimitMs() / 60_000L
        return MmkvManager.decodeSettingsLong(KEY_FIRST_MINUTES, DEFAULT_FIRST_MINUTES)
            .coerceIn(1L, (totalMinutes - 1L).coerceAtLeast(1L)) * 60_000L
    }

    fun isEnabled(): Boolean =
        MmkvManager.decodeSettingsBool(KEY_ENABLED, true)

    /**
     * Applies the latest values received from the KianNet admin policy.
     * Values are cached locally so the last valid quota still works offline.
     */
    fun configure(enabled: Boolean, totalMinutes: Int, firstSessionMinutes: Int) {
        val total = totalMinutes.toLong().coerceIn(2L, 1440L)
        val first = firstSessionMinutes.toLong().coerceIn(1L, total - 1L)
        synchronized(lock) {
            MmkvManager.encodeSettings(KEY_ENABLED, enabled)
            MmkvManager.encodeSettings(KEY_TOTAL_MINUTES, total)
            MmkvManager.encodeSettings(KEY_FIRST_MINUTES, first)
            val limit = total * 60_000L
            val used = MmkvManager.decodeSettingsLong(KEY_USED, 0L).coerceAtLeast(0L)
            if (used > limit) MmkvManager.encodeSettings(KEY_USED, limit)
            if (active && baseUsed > limit) baseUsed = limit
        }
    }

    /** Syncs the local display/first-session timer from the authoritative server quota. */
    fun syncFromCloud(remainingMs: Long, totalMs: Long, activeOnServer: Boolean = false) {
        val safeTotal = (totalMs / 60_000L).coerceIn(2L, 1440L)
        val safeRemaining = remainingMs.coerceIn(0L, safeTotal * 60_000L)
        synchronized(lock) {
            MmkvManager.encodeSettings(KEY_TOTAL_MINUTES, safeTotal)
            val configuredFirst = MmkvManager.decodeSettingsLong(KEY_FIRST_MINUTES, DEFAULT_FIRST_MINUTES)
                .coerceIn(1L, (safeTotal - 1L).coerceAtLeast(1L))
            MmkvManager.encodeSettings(KEY_FIRST_MINUTES, configuredFirst)
            MmkvManager.encodeSettings(KEY_DATE, today())
            MmkvManager.encodeSettings(KEY_USED, safeTotal * 60_000L - safeRemaining)
            if (!activeOnServer && active) stopLocked()
        }
    }

    private fun today(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Tehran")
        }.format(Date())

    private fun resetDayLocked() {
        val date = today()
        if (MmkvManager.decodeSettingsString(KEY_DATE) != date) {
            MmkvManager.encodeSettings(KEY_DATE, date)
            MmkvManager.encodeSettings(KEY_USED, 0L)
            baseUsed = 0L
            if (active) startedAt = SystemClock.elapsedRealtime()
        }
    }

    private fun usedLocked(): Long {
        resetDayLocked()
        return MmkvManager.decodeSettingsLong(KEY_USED, 0L)
            .coerceIn(0L, totalLimitMs())
    }

    fun remainingMs(): Long {
        if (!isEnabled()) return 0L
        synchronized(lock) {
            val used = if (active) {
                resetDayLocked()
                val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L)
                (baseUsed + elapsed).coerceAtMost(totalLimitMs())
            } else {
                usedLocked()
            }
            return (totalLimitMs() - used).coerceAtLeast(0L)
        }
    }

    fun canStart(guid: String): Boolean {
        if (!MmkvManager.isKianNetFreeServer(guid) || !isEnabled()) return true
        synchronized(lock) {
            return usedLocked() < totalLimitMs()
        }
    }

    fun start(guid: String, onLimitReached: (Boolean) -> Unit) {
        if (!MmkvManager.isKianNetFreeServer(guid) || !isEnabled()) return

        synchronized(lock) {
            if (active) return
            val current = usedLocked()
            if (current >= totalLimitMs()) return

            active = true
            baseUsed = current
            startedAt = SystemClock.elapsedRealtime()
            callback = onLimitReached

            val task = object : Runnable {
                override fun run() {
                    var reached: Boolean? = null
                    var reachedCallback: ((Boolean) -> Unit)? = null

                    synchronized(lock) {
                        if (!active) return
                        resetDayLocked()

                        val elapsed = (SystemClock.elapsedRealtime() - startedAt)
                            .coerceAtLeast(0L)
                        val total = (baseUsed + elapsed).coerceAtMost(totalLimitMs())
                        MmkvManager.encodeSettings(KEY_USED, total)

                        val dailyLimit = totalLimitMs()
                        val firstLimit = firstLimitMs()
                        val limit = if (baseUsed < firstLimit) firstLimit else dailyLimit

                        if (total >= limit) {
                            MmkvManager.encodeSettings(KEY_USED, limit)
                            reached = (limit >= dailyLimit)
                            reachedCallback = callback
                            stopLocked()
                        } else {
                            handler.postDelayed(this, TICK_MS)
                        }
                    }

                    reached?.let { exhausted ->
                        reachedCallback?.invoke(exhausted)
                    }
                }
            }

            ticker = task
            handler.postDelayed(task, TICK_MS)
        }
    }

    fun stop() {
        synchronized(lock) {
            if (active) {
                resetDayLocked()
                val elapsed = (SystemClock.elapsedRealtime() - startedAt)
                    .coerceAtLeast(0L)
                val total = (baseUsed + elapsed).coerceAtMost(totalLimitMs())
                MmkvManager.encodeSettings(KEY_USED, total)
            }
            stopLocked()
        }
    }

    private fun stopLocked() {
        ticker?.let { handler.removeCallbacks(it) }
        ticker = null
        active = false
        baseUsed = 0L
        startedAt = 0L
        callback = null
    }
}
