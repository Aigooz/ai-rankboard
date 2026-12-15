package com.ai.rankboard.data

import android.content.Context
import com.google.gson.JsonParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class SnapshotFrequency(val hours: Int, val label: String) {
    HOURLY(1, "每小时"),
    EVERY_SIX_HOURS(6, "每 6 小时"),
    EVERY_TWELVE_HOURS(12, "每 12 小时"),
    DAILY(24, "每日"),
    EVERY_TWO_DAYS(48, "每 2 天"),
    WEEKLY(168, "每周"),
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val defaultTab: String = "overall",
    val compactList: Boolean = false,
    val showOverview: Boolean = true,
    val updateReminders: Boolean = true,
    val appUpdateReminders: Boolean = true,
    val snapshotFrequency: SnapshotFrequency = SnapshotFrequency.HOURLY,
    val snapshotUrl: String = "",
    val appUpdateUrl: String = "",
    val relayUrl: String = "",
    val relayUrls: List<String> = emptyList(),
    val compareModels: List<String> = emptyList(),
)

class SettingsStore(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _settings.value = _settings.value.copy(themeMode = mode)
    }

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply()
        _settings.value = _settings.value.copy(dynamicColor = enabled)
    }

    fun setDefaultTab(tab: String) {
        val normalized = tab.trim()
        prefs.edit().putString(KEY_DEFAULT_TAB, normalized).apply()
        _settings.value = _settings.value.copy(defaultTab = normalized)
    }

    fun setCompactList(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_COMPACT_LIST, enabled).apply()
        _settings.value = _settings.value.copy(compactList = enabled)
    }

    fun setShowOverview(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_OVERVIEW, enabled).apply()
        _settings.value = _settings.value.copy(showOverview = enabled)
    }

    fun setUpdateReminders(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_UPDATE_REMINDERS, enabled).apply()
        _settings.value = _settings.value.copy(updateReminders = enabled)
    }

    fun setAppUpdateReminders(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_APP_UPDATE_REMINDERS, enabled).apply()
        _settings.value = _settings.value.copy(appUpdateReminders = enabled)
    }

    fun setSnapshotFrequency(frequency: SnapshotFrequency) {
        prefs.edit().putString(KEY_SNAPSHOT_FREQUENCY, frequency.name).apply()
        _settings.value = _settings.value.copy(snapshotFrequency = frequency)
    }

    fun setSnapshotUrl(url: String) {
        val normalized = url.trim()
        prefs.edit().putString(KEY_SNAPSHOT_URL, normalized).apply()
        _settings.value = _settings.value.copy(snapshotUrl = normalized)
    }

    fun setAppUpdateUrl(url: String) {
        val normalized = url.trim()
        prefs.edit().putString(KEY_APP_UPDATE_URL, normalized).apply()
        _settings.value = _settings.value.copy(appUpdateUrl = normalized)
    }

    fun setRelay(url: String) {
        val normalizedUrl = url.trim()
        val urls = (
            listOf(normalizedUrl) +
                _settings.value.relayUrls.filterNot { it == normalizedUrl }
            ).take(MAX_RELAY_URLS)
        prefs.edit()
            .putString(KEY_RELAY_URL, normalizedUrl)
            .putString(KEY_RELAY_URLS, urls.joinToString("\n"))
            .apply()
        _settings.value = _settings.value.copy(
            relayUrl = normalizedUrl,
            relayUrls = urls,
        )
    }

    fun removeRelayUrl(url: String) {
        val normalizedUrl = url.trim()
        val removed = _settings.value.relayUrls.firstOrNull { it == normalizedUrl }
        val urls = _settings.value.relayUrls.filterNot { it == normalizedUrl }
        prefs.edit()
            .putString(KEY_RELAY_URLS, urls.joinToString("\n"))
            .apply()
        val clearedCurrent = removed != null && _settings.value.relayUrl == normalizedUrl
        _settings.value = _settings.value.copy(
            relayUrl = if (clearedCurrent) "" else _settings.value.relayUrl,
            relayUrls = urls,
        )
    }

    fun hasCompareModelSelection(): Boolean = prefs.contains(KEY_COMPARE_MODELS)

    fun setCompareModels(slugs: List<String>) {
        prefs.edit().putString(KEY_COMPARE_MODELS, slugs.joinToString(",")).apply()
        _settings.value = _settings.value.copy(compareModels = slugs)
    }

    fun reset() {
        prefs.edit().clear().apply()
        _settings.value = read()
    }

    private fun read(): AppSettings {
        val themeName = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
        val savedRelayUrl = prefs.getString(KEY_RELAY_URL, "").orEmpty().trim()
        val savedRelayUrls = readRelayUrls(
            prefs.getString(KEY_RELAY_URLS, null),
            prefs.getString(KEY_RELAY_ENDPOINTS, null),
        )
        val relayUrls = if (
            savedRelayUrl.isNotBlank() &&
            savedRelayUrls.none { it == savedRelayUrl }
        ) {
            listOf(savedRelayUrl) + savedRelayUrls
        } else {
            savedRelayUrls
        }.take(MAX_RELAY_URLS)
        prefs.edit()
            .remove(KEY_RELAY_API_KEY)
            .remove(KEY_RELAY_ENDPOINTS)
            .apply()

        return AppSettings(
            themeMode = ThemeMode.entries.firstOrNull { it.name == themeName } ?: ThemeMode.SYSTEM,
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, false),
            defaultTab = prefs.getString(KEY_DEFAULT_TAB, "overall").orEmpty().ifBlank { "overall" },
            compactList = prefs.getBoolean(KEY_COMPACT_LIST, false),
            showOverview = prefs.getBoolean(KEY_SHOW_OVERVIEW, true),
            updateReminders = prefs.getBoolean(KEY_UPDATE_REMINDERS, true),
            appUpdateReminders = prefs.getBoolean(
                KEY_APP_UPDATE_REMINDERS,
                prefs.getBoolean(KEY_UPDATE_REMINDERS, true),
            ),
            snapshotFrequency = SnapshotFrequency.entries.firstOrNull {
                it.name == prefs.getString(KEY_SNAPSHOT_FREQUENCY, null)
            } ?: SnapshotFrequency.HOURLY,
            snapshotUrl = prefs.getString(KEY_SNAPSHOT_URL, "").orEmpty().trim(),
            appUpdateUrl = prefs.getString(KEY_APP_UPDATE_URL, "").orEmpty().trim(),
            relayUrl = savedRelayUrl,
            relayUrls = relayUrls,
            compareModels = prefs.getString(KEY_COMPARE_MODELS, "").orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotBlank() },
        )
    }

    companion object {
        private const val PREFS_NAME = "rankboard_settings"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_DEFAULT_TAB = "default_tab"
        private const val KEY_COMPACT_LIST = "compact_list"
        private const val KEY_SHOW_OVERVIEW = "show_overview"
        private const val KEY_UPDATE_REMINDERS = "update_reminders"
        private const val KEY_APP_UPDATE_REMINDERS = "app_update_reminders"
        private const val KEY_SNAPSHOT_FREQUENCY = "snapshot_frequency"
        private const val KEY_SNAPSHOT_URL = "snapshot_url"
        private const val KEY_APP_UPDATE_URL = "app_update_url"
        private const val KEY_RELAY_URL = "relay_url"
        private const val KEY_RELAY_API_KEY = "relay_api_key"
        private const val KEY_RELAY_ENDPOINTS = "relay_endpoints"
        private const val KEY_RELAY_URLS = "relay_urls"
        private const val KEY_COMPARE_MODELS = "compare_models"
        private const val MAX_RELAY_URLS = 10

        private fun readRelayUrls(json: String?, legacyJson: String?): List<String> {
            val currentUrls = json.orEmpty()
                .split('\n')
                .map { it.trim() }
                .filter { it.isNotBlank() }
            val legacyUrls = if (legacyJson.isNullOrBlank()) {
                emptyList()
            } else {
                runCatching {
                    JsonParser.parseString(legacyJson).asJsonArray
                        .mapNotNull { item ->
                            item.takeIf { it.isJsonObject }?.asJsonObject
                                ?.get("url")?.takeIf { it.isJsonPrimitive }?.asString
                        }
                }.getOrDefault(emptyList())
            }
            return (currentUrls + legacyUrls)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(MAX_RELAY_URLS)
        }
    }
}
