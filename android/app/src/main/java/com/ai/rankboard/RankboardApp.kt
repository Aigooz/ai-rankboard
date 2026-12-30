package com.ai.rankboard

import android.app.Application
import com.ai.rankboard.data.AppDatabase
import com.ai.rankboard.data.AppUpdateMonitor
import com.ai.rankboard.data.LeaderboardRepository
import com.ai.rankboard.data.LocalSnapshotDataSource
import com.ai.rankboard.data.SettingsStore
import com.ai.rankboard.data.SnapshotStore
import com.ai.rankboard.data.ModelDirectoryStore
import com.ai.rankboard.data.ModelDirectoryCatalogStore
import com.ai.rankboard.data.AppUpdateWorker
import com.ai.rankboard.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class RankboardApp : Application() {

    val snapshotStore by lazy { SnapshotStore(this) }
    val settingsStore by lazy { SettingsStore(this) }
    val appUpdateMonitor by lazy { AppUpdateMonitor(this) }
    val modelDirectoryStore by lazy { ModelDirectoryStore(this) }
    val modelDirectoryCatalogStore by lazy { ModelDirectoryCatalogStore(this) }

    private val settingsScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val repository by lazy {
        LeaderboardRepository(
            local = LocalSnapshotDataSource(snapshotStore),
            db = AppDatabase.build(this),
            snapshotStore = snapshotStore,
            snapshotUrlProvider = {
                settingsStore.settings.value.snapshotUrl.ifBlank { BuildConfig.SNAPSHOT_URL }
            },
        )
    }

    override fun onCreate() {
        super.onCreate()
        // Parse the multi-MB snapshot off the main thread so the first frame
        // (splash) appears immediately instead of after a blocking JSON parse.
        startupScope.launch { snapshotStore.ensureInitialLoaded() }
        val settings = settingsStore.settings.value
        snapshotStore.scheduleDailyUpdate(
            settings.snapshotUrl.ifBlank { BuildConfig.SNAPSHOT_URL },
            settings.snapshotFrequency.hours,
        )

        // 更新状态跨界面共享；设置里切换提醒或更新源时也无需各界面单独重启检查。
        settingsScope.launch {
            settingsStore.settings
                .map { it.appUpdateReminders to it.appUpdateUrl.ifBlank { BuildConfig.APP_UPDATE_URL } }
                .distinctUntilChanged()
                .collect { (enabled, url) ->
                    appUpdateMonitor.start(enabled, url)
                    AppUpdateWorker.schedule(this@RankboardApp, enabled, url)
                }
        }
        settingsScope.launch {
            settingsStore.settings
                .map { it.snapshotFrequency to it.snapshotUrl.ifBlank { BuildConfig.SNAPSHOT_URL } }
                .distinctUntilChanged()
                .collect { (frequency, url) -> snapshotStore.scheduleDailyUpdate(url, frequency.hours) }
        }
    }
}
