package com.v2ray.ang.handler

/**
 * Local-only server collections. Only opaque server IDs are stored, never configuration contents.
 */
object KianNetServerCollections {
    private const val FAVORITES_KEY = "KIANNET_FAVORITE_SERVER_IDS"
    private const val HISTORY_KEY = "KIANNET_RECENT_SERVER_IDS"
    private const val HISTORY_LIMIT = 30

    private fun readIds(key: String): List<String> =
        MmkvManager.decodeSettingsString(key, "")
            .orEmpty()
            .split('|')
            .filter { it.isNotBlank() }
            .distinct()

    private fun writeIds(key: String, ids: List<String>) {
        MmkvManager.encodeSettings(key, ids.distinct().joinToString("|"))
    }

    @Synchronized
    fun favorites(): List<String> = readIds(FAVORITES_KEY)

    @Synchronized
    fun isFavorite(guid: String): Boolean = guid in readIds(FAVORITES_KEY)

    @Synchronized
    fun toggleFavorite(guid: String): Boolean {
        val current = readIds(FAVORITES_KEY).toMutableList()
        val added = if (guid in current) {
            current.remove(guid)
            false
        } else {
            current.add(0, guid)
            true
        }
        writeIds(FAVORITES_KEY, current)
        return added
    }

    @Synchronized
    fun addToHistory(guid: String) {
        val updated = (listOf(guid) + readIds(HISTORY_KEY).filterNot { it == guid })
            .take(HISTORY_LIMIT)
        writeIds(HISTORY_KEY, updated)
    }

    @Synchronized
    fun history(): List<String> = readIds(HISTORY_KEY)
}
