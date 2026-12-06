package com.ai.rankboard.data

import android.content.Context
import com.ai.rankboard.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal interface AppUpdateDismissedVersionStore {
    fun read(): Int?
    fun write(versionCode: Int)
}

private object NoopDismissedVersionStore : AppUpdateDismissedVersionStore {
    override fun read(): Int? = null
    override fun write(versionCode: Int) = Unit
}

private class SharedPreferencesDismissedVersionStore(context: Context) :
    AppUpdateDismissedVersionStore {
    private val prefs = context.applicationContext
        .getSharedPreferences("app_update_prompt", Context.MODE_PRIVATE)

    override fun read(): Int? = prefs.getInt(KEY_DISMISSED_VERSION, 0).takeIf { it > 0 }

    override fun write(versionCode: Int) {
        prefs.edit().putInt(KEY_DISMISSED_VERSION, versionCode).apply()
    }

    private companion object {
        const val KEY_DISMISSED_VERSION = "dismissed_version_code"
    }
}

/** 防止同一次更新被用户关闭后又被轮询重新弹出来。 */
internal class AppUpdatePromptPolicy(
    initialDismissedVersionCode: Int? = null,
    private val onDismiss: (Int) -> Unit = {},
) {
    private val dismissedVersionCodes = mutableSetOf<Int>().apply {
        initialDismissedVersionCode?.let(::add)
    }

    @Synchronized
    fun shouldShow(info: AppUpdateInfo?, currentVersionCode: Int, manual: Boolean = false): Boolean {
        return info != null &&
            info.versionCode > currentVersionCode &&
            (manual || info.versionCode !in dismissedVersionCodes)
    }

    @Synchronized
    fun dismiss(versionCode: Int) {
        dismissedVersionCodes.add(versionCode)
        onDismiss(versionCode)
    }
}

data class AppUpdateCheckState(
    val checking: Boolean = false,
    val checkedAt: Long = 0L,
    val result: AppUpdateResult? = null,
)

class AppUpdateMonitor internal constructor(
    private val check: suspend (String) -> AppUpdateResult,
    private val currentVersionCode: Int,
    dismissedVersionStore: AppUpdateDismissedVersionStore = NoopDismissedVersionStore,
    private val now: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(
        check = { url -> AppUpdater.checkUpdate(context.applicationContext, url) },
        currentVersionCode = BuildConfig.VERSION_CODE,
        dismissedVersionStore = SharedPreferencesDismissedVersionStore(context),
    )

    private val promptPolicy = AppUpdatePromptPolicy(
        initialDismissedVersionCode = dismissedVersionStore.read(),
        onDismiss = dismissedVersionStore::write,
    )
    private val checkMutex = Mutex()

    private val _pendingUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val pendingUpdate: StateFlow<AppUpdateInfo?> = _pendingUpdate.asStateFlow()
    private val _state = MutableStateFlow(AppUpdateCheckState())
    val state: StateFlow<AppUpdateCheckState> = _state.asStateFlow()
    @Volatile private var automaticEnabled = true
    @Volatile private var sourceUrl: String? = null

    fun start(enabled: Boolean, url: String) {
        automaticEnabled = enabled
        if (sourceUrl != null && sourceUrl != url) {
            _state.value = AppUpdateCheckState()
            clearPending()
        }
        sourceUrl = url

        if (!enabled || url.isBlank()) {
            clearPending()
        }
    }

    suspend fun checkNow(enabled: Boolean, url: String, manual: Boolean = false): AppUpdateResult? {
        if (!enabled && !manual) return null

        return checkMutex.withLock {
            _state.value = _state.value.copy(checking = true)
            try {
                val result = check(url)
                if (!manual && sourceUrl != null && sourceUrl != url) return@withLock result
                _state.value = AppUpdateCheckState(checkedAt = now(), result = result)
                if (result.status == AppUpdateStatus.AVAILABLE && (manual || automaticEnabled)) {
                    setAvailable(result.info, manual)
                } else if (result.status == AppUpdateStatus.UP_TO_DATE) {
                    clearPending()
                }
                result
            } finally {
                _state.value = _state.value.copy(checking = false)
            }
        }
    }

    fun setAvailable(info: AppUpdateInfo?, manual: Boolean = false) {
        if (!promptPolicy.shouldShow(info, currentVersionCode, manual)) return
        _pendingUpdate.value = info
    }

    fun dismiss(info: AppUpdateInfo?) {
        info?.let { promptPolicy.dismiss(it.versionCode) }
        clearPending()
    }

    fun clearPending() {
        _pendingUpdate.value = null
    }

}
