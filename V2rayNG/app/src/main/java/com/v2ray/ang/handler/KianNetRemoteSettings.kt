package com.v2ray.ang.handler

object KianNetRemoteSettings {
    private const val KEY_FREE_CONFIG_REFRESH_MINUTES = "KIANET_FREE_CONFIG_REFRESH_MINUTES"
    private const val DEFAULT_FREE_CONFIG_REFRESH_MINUTES = 30L

    fun configureFreeConfigRefreshMinutes(minutes: Int) {
        MmkvManager.encodeSettings(
            KEY_FREE_CONFIG_REFRESH_MINUTES,
            minutes.toLong().coerceIn(5L, 360L)
        )
    }

    fun freeConfigRefreshIntervalMs(): Long {
        val minutes = MmkvManager.decodeSettingsLong(
            KEY_FREE_CONFIG_REFRESH_MINUTES,
            DEFAULT_FREE_CONFIG_REFRESH_MINUTES
        ).coerceIn(5L, 360L)
        return minutes * 60_000L
    }
}
