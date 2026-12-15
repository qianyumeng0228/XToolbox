package com.xtoolbox.app.di

import android.app.Application
import com.xtoolbox.app.core.apps.AppManageManager
import com.xtoolbox.app.core.apps.ArtCompileManager
import com.xtoolbox.app.core.backup.BackupManager
import com.xtoolbox.app.core.battery.ChargeManager
import com.xtoolbox.app.core.capability.SystemCapabilityProbe
import com.xtoolbox.app.core.devtools.DevAssetsManager
import com.xtoolbox.app.core.display.RefreshRateManager
import com.xtoolbox.app.core.kernel.CpuFreqManager
import com.xtoolbox.app.core.kernel.GpuManager
import com.xtoolbox.app.core.kernel.IoSchedulerManager
import com.xtoolbox.app.core.kernel.ThermalManager
import com.xtoolbox.app.core.kernel.ZramManager
import com.xtoolbox.app.core.maintenance.StorageManager
import com.xtoolbox.app.core.mizone.MiZoneManager
import com.xtoolbox.app.core.net.HostsManager
import com.xtoolbox.app.core.network.NetworkControlManager
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.PrivilegeStatus
import com.xtoolbox.app.core.root.RootEcoManager
import com.xtoolbox.app.core.scene.SceneEngine
import com.xtoolbox.app.core.shell.AppFreezeManager
import com.xtoolbox.app.core.shell.AutoStartManager
import com.xtoolbox.app.core.shell.ComponentManager
import com.xtoolbox.app.core.shell.DeviceOwnerProbe
import com.xtoolbox.app.core.shell.DhizukuManager
import com.xtoolbox.app.core.shell.DhizukuProbe
import com.xtoolbox.app.core.shell.LogcatClient
import com.xtoolbox.app.core.shell.RootClient
import com.xtoolbox.app.core.shell.SelfDeviceOwnerProbe
import com.xtoolbox.app.core.shell.ShizukuClient
import com.xtoolbox.app.core.shell.ShizukuXAuth
import com.xtoolbox.app.core.system.RebootManager
import com.xtoolbox.app.core.system.SystemTuneManager
import com.xtoolbox.app.core.transaction.AuditLog

/**
 * 轻量手工依赖容器（无 Hilt，减少构建摩擦；规模上来后再迁移）。
 */
class AppContainer(app: Application) {

    private val appContext = app.applicationContext

    /** ShizukuX 专属鉴权（只接受 ShizukuX 服务端） */
    val shizukuXAuth: ShizukuXAuth = ShizukuXAuth(appContext)

    val shizukuClient: ShizukuClient = ShizukuClient(appContext, shizukuXAuth)
    val rootClient: RootClient = RootClient(shizukuXAuth)

    private val doProbes: List<DeviceOwnerProbe> = listOf(
        SelfDeviceOwnerProbe(shizukuClient, appContext.packageName),
        DhizukuProbe(shizukuXAuth),
    )

    val router: PrivilegeRouter = PrivilegeRouter(shizukuClient, rootClient, doProbes, appContext)

    /** 操作审计（全局，必须先于依赖它的 manager 初始化） */
    val auditLog: AuditLog = AuditLog()

    /** 能力审计探测器：探测全部能力并产出 CapabilityReport（P0-1） */
    val capabilityProbe: SystemCapabilityProbe = SystemCapabilityProbe(
        context = appContext,
        shizukuClient = shizukuClient,
        rootClient = rootClient,
        deviceOwnerActive = { doProbes.any { it.isActive() } },
    )

    /** Logcat 采集客户端：实时流 + 崩溃/ANR 历史（P0-2） */
    val logcatClient: LogcatClient = LogcatClient(appContext, shizukuClient)

    /** 应用冻结三态化管理：冻结 / 停用 / 休眠（P0-3） */
    val freezeManager: AppFreezeManager = AppFreezeManager(router)

    /** 组件管理（P0-4） */
    val componentManager: ComponentManager = ComponentManager(appContext, router)

    /** 自启分级（P0-5） */
    val autoStartManager: AutoStartManager = AutoStartManager(appContext, router)

    /** CPU 调频（P1-1） */
    val cpuFreqManager: CpuFreqManager = CpuFreqManager(router)

    /** ZRAM 管理（P1-2） */
    val zramManager: ZramManager = ZramManager(router)

    /** 帧率会话（P1-3） */
    val refreshRateManager: RefreshRateManager = RefreshRateManager(router)

    /** 充电控制（P1-4） */
    val chargeManager: ChargeManager = ChargeManager(router)

    /** 场景引擎（P1-5） */
    val sceneEngine: SceneEngine = SceneEngine(router, cpuFreqManager, auditLog)

    /** Dhizuku 借权深化（P2-1） */
    val dhizukuManager: DhizukuManager = DhizukuManager(shizukuClient)

    /** 备份还原（P2-2） */
    val backupManager: BackupManager = BackupManager(router)

    /** hosts 管理（P2-3） */
    val hostsManager: HostsManager = HostsManager(router)

    /** 系统微调：分辨率 / DPI / 动画倍率 / SELinux（P2 补全） */
    val systemTuneManager: SystemTuneManager = SystemTuneManager(router)

    /** 高级重启分级（P2 补全） */
    val rebootManager: RebootManager = RebootManager(router)

    /** ART 编译（P2 补全） */
    val artCompileManager: ArtCompileManager = ArtCompileManager(router)

    /** 应用治理增强：卸载 / 隐藏 / 降级安装（P2 补全） */
    val appManageManager: AppManageManager = AppManageManager(router)

    /** GPU 调频（P2 补全） */
    val gpuManager: GpuManager = GpuManager(router)

    /** IO 调度与 readahead（P2 补全） */
    val ioSchedulerManager: IoSchedulerManager = IoSchedulerManager(router)

    /** 温控映射与冷却设备（P2 补全） */
    val thermalManager: ThermalManager = ThermalManager(router)

    /** 存储分析与清理（P2 补全） */
    val storageManager: StorageManager = StorageManager(router)

    /** 联网控制矩阵 / 防火墙 / VPN 冲突（P2 补全） */
    val networkControlManager: NetworkControlManager = NetworkControlManager(router)

    /** Root 生态：Magisk / KSU / APatch 检测与模块管理（P2 补全） */
    val rootEcoManager: RootEcoManager = RootEcoManager(router)

    /** 设备资产与自检（P2 补全） */
    val devAssetsManager: DevAssetsManager = DevAssetsManager(appContext)

    /** MI专区（复刻 MIUI 定制工具：插件增强 / 桌面 / 状态栏 / 主题 / 特殊服务） */
    val miZoneManager: MiZoneManager = MiZoneManager(router)

    /** 一次完整的权限体检 */
    suspend fun privilegeStatus(): PrivilegeStatus {
        val root = rootClient.isRoot()
        val doActive = doProbes.any { it.isActive() }
        val shizuku = shizukuClient.isReady()
        val max = when {
            root -> PrivilegeLevel.ROOT
            doActive -> PrivilegeLevel.DEVICE_OWNER
            shizuku -> PrivilegeLevel.SHIZUKU
            else -> PrivilegeLevel.NORMAL
        }
        return PrivilegeStatus(max = max, shizukuReady = shizuku, rootReady = root, doActive = doActive)
    }
}
