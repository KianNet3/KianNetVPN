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
    private const val DEFAULT_TOTAL_MINUTES = 100L
    private const val DEFAULT_FIRST_MINUTES = 50L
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
            .coerceIn(0L, 150_000_000_000L) * 60_000L

    private fun firstLimitMs(): Long {
        val totalMinutes = totalLimitMs() / 60_000L
        return MmkvManager.decodeSettingsLong(KEY_FIRST_MINUTES, DEFAULT_FIRST_MINUTES)
            .coerceIn(0L, totalMinutes) * 60_000L
    }

    fun isEnabled(): Boolean =
        MmkvManager.decodeSettingsBool(KEY_ENABLED, true)

    /**
     * Applies the latest values received from the KianNet admin policy.
     * Values are cached locally so the last valid quota still works offline.
     */
    fun configure(enabled: Boolean, totalMinutes: Long, firstSessionMinutes: Long) {
        val total = totalMinutes.coerceIn(0L, 150_000_000_000L)
        val first = firstSessionMinutes.coerceIn(0L, total)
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

    /** Mirrors the authoritative daily balance returned by the KianNet API. */
    fun syncFromCloud(remainingMs: Long, dailyLimitMs: Long, sessionActive: Boolean) {
        val total = dailyLimitMs.coerceIn(0L, 9_000_000_000_000_000L)
        val remaining = remainingMs.coerceIn(0L, total)
        synchronized(lock) {
            ticker?.let { handler.removeCallbacks(it) }
            ticker = null
            callback = null
            val used = total - remaining
            MmkvManager.encodeSettings(KEY_ENABLED, true)
            MmkvManager.encodeSettings(KEY_TOTAL_MINUTES, total / 60_000L)
            MmkvManager.encodeSettings(KEY_USED, used)
            active = sessionActive && remaining > 0L
            baseUsed = used
            startedAt = if (active) SystemClock.elapsedRealtime() else 0L
        }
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
