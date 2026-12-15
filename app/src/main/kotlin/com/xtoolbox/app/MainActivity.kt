package com.xtoolbox.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.xtoolbox.app.feature.appops.AppOpsScreen
import com.xtoolbox.app.feature.apps.AppListScreen
import com.xtoolbox.app.feature.apps.AppManageScreen
import com.xtoolbox.app.feature.autostart.AutoStartScreen
import com.xtoolbox.app.feature.backup.BackupScreen
import com.xtoolbox.app.feature.battery.ChargeScreen
import com.xtoolbox.app.feature.capability.CapabilityScreen
import com.xtoolbox.app.feature.components.ComponentsScreen
import com.xtoolbox.app.feature.dhizuku.DhizukuScreen
import com.xtoolbox.app.feature.display.RefreshRateScreen
import com.xtoolbox.app.feature.home.HomeScreen
import com.xtoolbox.app.feature.hosts.HostsScreen
import com.xtoolbox.app.feature.devtools.DevAssetsScreen
import com.xtoolbox.app.feature.kernel.CpuFreqScreen
import com.xtoolbox.app.feature.kernel.GpuScreen
import com.xtoolbox.app.feature.kernel.IoScreen
import com.xtoolbox.app.feature.kernel.ThermalScreen
import com.xtoolbox.app.feature.kernel.ZramScreen
import com.xtoolbox.app.feature.logcat.LogcatScreen
import com.xtoolbox.app.feature.maintenance.StorageScreen
import com.xtoolbox.app.feature.modules.ModulesScreen
import com.xtoolbox.app.feature.monitor.MonitorScreen
import com.xtoolbox.app.feature.mizone.MiZoneScreen
import com.xtoolbox.app.feature.network.NetworkScreen
import com.xtoolbox.app.feature.overlay.OverlayScreen
import com.xtoolbox.app.feature.profile.ProfileScreen
import com.xtoolbox.app.feature.root.RootEcoScreen
import com.xtoolbox.app.feature.scene.SceneScreen
import com.xtoolbox.app.feature.system.SystemTuneScreen
import com.xtoolbox.app.feature.terminal.TerminalScreen
import com.xtoolbox.app.feature.tools.ToolsScreen
import com.xtoolbox.app.feature.wifidebug.WifiDebugScreen
import com.xtoolbox.app.ui.theme.XToolboxTheme

private object Routes {
    const val HOME = "home"
    const val TOOLS = "tools"
    const val MONITOR = "monitor"
    const val MODULES = "modules"
    const val PROFILE = "profile"
    const val APPS = "apps"
    const val TERMINAL = "terminal"
    const val APPOPS = "appops"
    const val WIFI_DEBUG = "wifi_debug"
    const val CAPABILITY = "capability"
    const val LOGCAT = "logcat"
    const val COMPONENTS = "components"
    const val AUTOSTART = "autostart"
    const val CPU_FREQ = "cpu_freq"
    const val ZRAM = "zram"
    const val REFRESH_RATE = "refresh_rate"
    const val CHARGE = "charge"
    const val SCENE = "scene"
    const val DHIZUKU = "dhizuku"
    const val BACKUP = "backup"
    const val HOSTS = "hosts"
    const val SYSTEM_TUNE = "system_tune"
    const val REBOOT = "reboot"
    const val ART_COMPILE = "art_compile"
    const val APP_MANAGE = "app_manage"
    const val GPU = "gpu"
    const val IO_SCHED = "io_sched"
    const val THERMAL = "thermal"
    const val STORAGE = "storage"
    const val NETWORK = "network"
    const val ROOT_ECO = "root_eco"
    const val DEV_ASSETS = "dev_assets"
    const val OVERLAY = "overlay"
    const val MI_ZONE = "mi_zone"
}

private data class TabItem(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    TabItem(Routes.HOME, "首页", Icons.Filled.Home),
    TabItem(Routes.TOOLS, "工具", Icons.Filled.Tune),
    TabItem(Routes.MONITOR, "监控", Icons.Filled.BarChart),
    TabItem(Routes.MODULES, "模块", Icons.Filled.Inventory2),
    TabItem(Routes.PROFILE, "我的", Icons.Filled.Person),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            XToolboxTheme {
                XToolboxAppRoot()
            }
        }
    }
}

@Composable
private fun XToolboxAppRoot() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = tabs.any { it.route == currentRoute }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenTools = { navController.navigate(Routes.TOOLS) },
                    onOpenApps = { navController.navigate(Routes.APPS) },
                    onOpenCapability = { navController.navigate(Routes.CAPABILITY) },
                    onOpenMonitor = { navController.navigate(Routes.MONITOR) },
                )
            }
            composable(Routes.TOOLS) {
                ToolsScreen(
                    onOpenApps = { navController.navigate(Routes.APPS) },
                    onOpenTerminal = { navController.navigate(Routes.TERMINAL) },
                    onOpenMonitor = { navController.navigate(Routes.MONITOR) },
                    onOpenLogcat = { navController.navigate(Routes.LOGCAT) },
                    onOpenCapability = { navController.navigate(Routes.CAPABILITY) },
                    onOpenComponents = { navController.navigate(Routes.COMPONENTS) },
                    onOpenAutoStart = { navController.navigate(Routes.AUTOSTART) },
                    onOpenCpuFreq = { navController.navigate(Routes.CPU_FREQ) },
                    onOpenZram = { navController.navigate(Routes.ZRAM) },
                    onOpenRefreshRate = { navController.navigate(Routes.REFRESH_RATE) },
                    onOpenCharge = { navController.navigate(Routes.CHARGE) },
                    onOpenScene = { navController.navigate(Routes.SCENE) },
                    onOpenDhizuku = { navController.navigate(Routes.DHIZUKU) },
                    onOpenBackup = { navController.navigate(Routes.BACKUP) },
                    onOpenHosts = { navController.navigate(Routes.HOSTS) },
                    onOpenSystemTune = { navController.navigate(Routes.SYSTEM_TUNE) },
                    onOpenReboot = { navController.navigate(Routes.SYSTEM_TUNE) },
                    onOpenArtCompile = { navController.navigate(Routes.ART_COMPILE) },
                    onOpenAppManage = { navController.navigate(Routes.APP_MANAGE) },
                    onOpenGpu = { navController.navigate(Routes.GPU) },
                    onOpenIoSched = { navController.navigate(Routes.IO_SCHED) },
                    onOpenThermal = { navController.navigate(Routes.THERMAL) },
                    onOpenStorage = { navController.navigate(Routes.STORAGE) },
                    onOpenNetwork = { navController.navigate(Routes.NETWORK) },
                    onOpenRootEco = { navController.navigate(Routes.ROOT_ECO) },
                    onOpenDevAssets = { navController.navigate(Routes.DEV_ASSETS) },
                    onOpenOverlay = { navController.navigate(Routes.OVERLAY) },
                    onOpenMiZone = { navController.navigate(Routes.MI_ZONE) },
                )
            }
            composable(Routes.MONITOR) { MonitorScreen() }
            composable(Routes.MODULES) { ModulesScreen() }
            composable(Routes.PROFILE) {
                ProfileScreen(onOpenWifiDebug = { navController.navigate(Routes.WIFI_DEBUG) })
            }
            composable(Routes.APPS) {
                AppListScreen(
                    onBack = { navController.popBackStack() },
                    onOpenAppOps = { navController.navigate(Routes.APPOPS) },
                )
            }
            composable(Routes.TERMINAL) {
                TerminalScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.APPOPS) {
                AppOpsScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.WIFI_DEBUG) {
                WifiDebugScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.CAPABILITY) {
                CapabilityScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.LOGCAT) {
                LogcatScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.COMPONENTS) {
                ComponentsScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.AUTOSTART) {
                AutoStartScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.CPU_FREQ) {
                CpuFreqScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.ZRAM) {
                ZramScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.REFRESH_RATE) {
                RefreshRateScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.CHARGE) {
                ChargeScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.SCENE) {
                SceneScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.DHIZUKU) {
                DhizukuScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.BACKUP) {
                BackupScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.HOSTS) {
                HostsScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.SYSTEM_TUNE) {
                SystemTuneScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.ART_COMPILE) {
                AppManageScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.APP_MANAGE) {
                AppManageScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.GPU) {
                GpuScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.IO_SCHED) {
                IoScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.THERMAL) {
                ThermalScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.STORAGE) {
                StorageScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.NETWORK) {
                NetworkScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.ROOT_ECO) {
                RootEcoScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.DEV_ASSETS) {
                DevAssetsScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.OVERLAY) {
                OverlayScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.MI_ZONE) {
                MiZoneScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
