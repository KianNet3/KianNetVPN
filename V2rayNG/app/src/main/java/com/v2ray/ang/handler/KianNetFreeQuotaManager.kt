package com.v2ray.ang.handler

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object KianNetFreeQuotaManager {
    private const val KEY_DATE = "KIANET_FREE_QUOTA_DATE"
    private const val KEY_USED = "KIANET_FREE_QUOTA_USED_MS"
    private const val FIRST_LIMIT = 40L * 60L * 1000L
    private const val TOTAL_LIMIT = 70L * 60L * 1000L
    private const val TICK_MS = 1000L

    private val lock = Any()
    private val handler = Handler(Looper.getMainLooper())

    private var active = false
    private var baseUsed = 0L
    private var startedAt = 0L
    private var callback: ((Boolean) -> Unit)? = null
    private var ticker: Runnable? = null

    private fun today(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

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
            .coerceIn(0L, TOTAL_LIMIT)
    }

    fun remainingMs(): Long {
        synchronized(lock) {
            val used = if (active) {
                resetDayLocked()
                val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L)
                (baseUsed + elapsed).coerceAtMost(TOTAL_LIMIT)
            } else {
                usedLocked()
            }
            return (TOTAL_LIMIT - used).coerceAtLeast(0L)
        }
    }

    fun canStart(guid: String): Boolean {
        if (!MmkvManager.isKianNetFreeServer(guid)) return true
        synchronized(lock) {
            return usedLocked() < TOTAL_LIMIT
        }
    }

    fun start(guid: String, onLimitReached: (Boolean) -> Unit) {
        if (!MmkvManager.isKianNetFreeServer(guid)) return

        synchronized(lock) {
            if (active) return
            val current = usedLocked()
            if (current >= TOTAL_LIMIT) return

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
                        val total = (baseUsed + elapsed).coerceAtMost(TOTAL_LIMIT)
                        MmkvManager.encodeSettings(KEY_USED, total)

                        val limit = if (baseUsed < FIRST_LIMIT) {
                            FIRST_LIMIT
                        } else {
                            TOTAL_LIMIT
                        }

                        if (total >= limit) {
                            MmkvManager.encodeSettings(KEY_USED, limit)
                            reached = (limit == TOTAL_LIMIT)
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
                val total = (baseUsed + elapsed).coerceAtMost(TOTAL_LIMIT)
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
