package com.v2ray.ang.handler

object KianNetRemoteSettings {
    private const val KEY_FREE_CONFIG_REFRESH_MINUTES = "KIANET_FREE_CONFIG_REFRESH_MINUTES"

    fun configureFreeConfigRefreshMinutes(minutes: Int) {
        MmkvManager.encodeSettings(
            KEY_FREE_CONFIG_REFRESH_MINUTES,
            minutes.toLong().coerceIn(0L, 999L)
        )
    }

    fun freeConfigRefreshIntervalMs(): Long {
        val minutes = MmkvManager.decodeSettingsLong(
            KEY_FREE_CONFIG_REFRESH_MINUTES,
            0L
        ).coerceIn(0L, 999L)
        return minutes * 60_000L
    }
}
