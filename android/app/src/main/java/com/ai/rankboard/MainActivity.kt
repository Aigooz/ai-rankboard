package com.ai.rankboard

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.ai.rankboard.ui.about.AboutScreen
import com.ai.rankboard.ui.compare.CompareScreen
import com.ai.rankboard.ui.compare.CompareViewModel
import com.ai.rankboard.ui.chronicle.ChronicleExplorerScreen
import com.ai.rankboard.ui.detail.DetailScreen
import com.ai.rankboard.ui.favorites.FavoritesScreen
import com.ai.rankboard.ui.home.HomeScreen
import com.ai.rankboard.ui.more.MoreScreen
import com.ai.rankboard.ui.relay.RelayScreen
import com.ai.rankboard.ui.select.SelectScreen
import com.ai.rankboard.ui.settings.SettingsScreen
import com.ai.rankboard.ui.theme.RankboardTheme
import com.ai.rankboard.ui.trend.TrendScreen
import com.ai.rankboard.ui.common.AppUpdateDialog
import com.ai.rankboard.ui.common.AppWordmark
import com.ai.rankboard.ui.common.RankboardBottomBar
import com.ai.rankboard.ui.common.RankboardBottomTab
import com.ai.rankboard.data.AppUpdateStatus
import com.ai.rankboard.data.AppUpdateInfo
import com.ai.rankboard.data.AppUpdateNotifier
import com.ai.rankboard.data.AppUpdater
import com.ai.rankboard.data.DownloadProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private val TOP_LEVEL_DESTINATIONS = listOf(
    RankboardBottomTab("home", "榜单", Icons.Filled.BarChart),
    RankboardBottomTab("chronicle", "模型", Icons.Filled.History),
    RankboardBottomTab("select", "选型", Icons.Filled.Tune),
    RankboardBottomTab("more", "工具", Icons.Filled.GridView),
)

class MainActivity : ComponentActivity() {
    private var notificationCheckRequest by mutableStateOf(0)

    override fun onResume() {
        super.onResume()
        val app = applicationContext as RankboardApp
        val settings = app.settingsStore.settings.value
        val url = settings.snapshotUrl.ifBlank { BuildConfig.SNAPSHOT_URL }
        lifecycleScope.launch(Dispatchers.IO) {
            app.snapshotStore.refreshIfForegroundDue(url)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(AppUpdateNotifier.EXTRA_CHECK_UPDATE, false)) {
            notificationCheckRequest++
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra(AppUpdateNotifier.EXTRA_CHECK_UPDATE, false)) {
            notificationCheckRequest++
        }
        enableEdgeToEdge()
        setContent {
            val app = applicationContext as RankboardApp
            val settings by app.settingsStore.settings.collectAsState()
            val snapshotReady by app.snapshotStore.ready.collectAsState()
            RankboardTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
            ) {
            if (!snapshotReady) {
                SnapshotLoadingScreen()
                return@RankboardTheme
            }
            val navController = rememberNavController()
            val backStackEntry by navController.currentBackStackEntryAsState()
            val currentRoute = backStackEntry?.destination?.route
            val selectedTopRoute = if (currentRoute?.startsWith("chronicle/") == true) "chronicle" else currentRoute
            val context = LocalContext.current
            val pendingUpdate by app.appUpdateMonitor.pendingUpdate.collectAsState()
            var updateInstalling by remember { mutableStateOf(false) }
            var downloadProgress by remember { mutableStateOf<DownloadProgress?>(null) }
            var updateMessage by remember { mutableStateOf("") }
            val updateScope = rememberCoroutineScope()
            val snackbar = remember { SnackbarHostState() }
            fun toggleCompare(slug: String) {
                val current = app.settingsStore.settings.value.compareModels
                when {
                    slug in current -> app.settingsStore.setCompareModels(current - slug)
                    current.size < CompareViewModel.MAX_MODELS -> app.settingsStore.setCompareModels(current + slug)
                    else -> updateScope.launch { snackbar.showSnackbar("最多同时对比 ${CompareViewModel.MAX_MODELS} 个模型") }
                }
            }
            fun openCompare() = navController.navigate("compare") { launchSingleTop = true }
            fun openModel(slug: String) = navController.navigate("model/${android.net.Uri.encode(slug)}")
            var awaitingInstallPermission by rememberSaveable { mutableStateOf(false) }
            var permissionVersionCode by rememberSaveable { mutableStateOf(0) }

            fun installUpdate(info: AppUpdateInfo) {
                updateScope.launch {
                    updateInstalling = true
                    downloadProgress = DownloadProgress(0L, info.sizeBytes, 0L)
                    updateMessage = ""
                    try {
                        val result = AppUpdater.downloadAndInstall(context, info) { progress ->
                            downloadProgress = progress
                        }
                        if (result.status == AppUpdateStatus.DOWNLOADED) {
                            app.appUpdateMonitor.clearPending()
                        } else {
                            updateMessage = result.message
                        }
                    } finally {
                        downloadProgress = null
                        updateInstalling = false
                    }
                }
            }

            val installPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult(),
            ) {
                val info = app.appUpdateMonitor.pendingUpdate.value
                val shouldContinue = awaitingInstallPermission
                awaitingInstallPermission = false
                if (shouldContinue && info != null && info.versionCode == permissionVersionCode) {
                    if (AppUpdater.canInstall(context)) {
                        installUpdate(info)
                    } else {
                        updateMessage = "未获得安装权限，未开始下载。可重新授权后重试。"
                    }
                }
            }
            LaunchedEffect(pendingUpdate?.versionCode) {
                updateMessage = ""
            }
            LaunchedEffect(notificationCheckRequest) {
                if (notificationCheckRequest > 0) {
                    app.appUpdateMonitor.checkNow(
                        enabled = settings.appUpdateReminders,
                        url = settings.appUpdateUrl.ifBlank { BuildConfig.APP_UPDATE_URL },
                        manual = true,
                    )
                }
            }

                Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { SnackbarHost(snackbar) },
                    bottomBar = {
                        if (TOP_LEVEL_DESTINATIONS.any { it.route == selectedTopRoute }) {
                            RankboardBottomBar(
                                currentRoute = selectedTopRoute,
                                tabs = TOP_LEVEL_DESTINATIONS,
                                onNavigate = { route ->
                                    navController.navigate(route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                            )
                        }
                    },
                ) { padding ->
                    NavHost(
                        navController = navController,
                        startDestination = "home",
                        modifier = Modifier.padding(padding),
                    ) {
                        composable("home") {
                            HomeScreen(
                                onOpenModel = ::openModel,
                                onOpenFavorites = {
                                    navController.navigate("favorites") {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenModelHistory = {
                                    navController.navigate("chronicle/$it") {
                                        launchSingleTop = true
                                    }
                                },
                                defaultTab = settings.defaultTab,
                                compactList = settings.compactList,
                                showOverview = settings.showOverview,
                            )
                        }
                        composable("chronicle") {
                            ChronicleExplorerScreen(onOpenModel = ::openModel)
                        }
                        composable("chronicle/{mode}") { entry ->
                            val mode = entry.arguments?.getString("mode").orEmpty()
                            ChronicleExplorerScreen(onOpenModel = ::openModel, initialMode = mode)
                        }
                        composable("more") {
                            MoreScreen(
                                onOpenCompare = { navController.navigate("compare") },
                                onOpenTrends = { navController.navigate("trends") },
                                onOpenFavorites = { navController.navigate("favorites") },
                                onOpenRelay = { navController.navigate("relay") },
                                onOpenSettings = { navController.navigate("settings") },
                                onOpenAbout = { navController.navigate("about") },
                            )
                        }
                        composable("settings") {
                            SettingsScreen(
                                onBack = { navController.popBackStack() },
                                onOpenAbout = { navController.navigate("about") },
                                onOpenFavorites = { navController.navigate("favorites") },
                            )
                        }
                        composable("about") {
                            AboutScreen(
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable("model/{slug}") { entry ->
                            DetailScreen(
                                slug = entry.arguments?.getString("slug").orEmpty(),
                                onOpenModel = { slug -> navController.navigate("model/${android.net.Uri.encode(slug)}") },
                                onBack = { navController.popBackStack() },
                                compareSelection = settings.compareModels,
                                onToggleCompare = ::toggleCompare,
                                onOpenCompare = ::openCompare,
                            )
                        }
                        composable("favorites") {
                            FavoritesScreen(
                                onOpenModel = { slug -> navController.navigate("model/$slug") },
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable("compare") {
                            CompareScreen(
                                onBack = { navController.popBackStack() },
                                isRoot = false,
                                onOpenModel = { slug -> navController.navigate("model/$slug") },
                            )
                        }
                        composable("select") {
                            SelectScreen(
                                onOpenModel = { slug -> navController.navigate("model/$slug") },
                                onBack = {},
                                isRoot = true,
                            )
                        }
                        composable("relay") {
                            RelayScreen(
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable("trends") {
                            TrendScreen(
                                onOpenModel = { slug -> navController.navigate("model/$slug") },
                                onBack = {},
                                isRoot = true,
                            )
                        }
                    }
                }

                pendingUpdate?.let { info ->
                    AppUpdateDialog(
                        info = info,
                        installing = updateInstalling || awaitingInstallPermission,
                        progress = downloadProgress,
                        message = updateMessage,
                        onDismiss = {
                            if (!updateInstalling && !awaitingInstallPermission) {
                                app.appUpdateMonitor.dismiss(info)
                                updateMessage = ""
                            }
                        },
                        onConfirm = {
                            if (!AppUpdater.canInstall(context)) {
                                awaitingInstallPermission = true
                                permissionVersionCode = info.versionCode
                                installPermissionLauncher.launch(AppUpdater.installPermissionIntent(context))
                            } else {
                                installUpdate(info)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SnapshotLoadingScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            AppWordmark(compact = true)
            CircularProgressIndicator()
        }
    }
}
