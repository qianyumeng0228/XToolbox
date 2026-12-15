package com.xtoolbox.app.feature.monitor

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.devtools.DevAssetsManager
import com.xtoolbox.app.core.kernel.GpuManager
import com.xtoolbox.app.core.shell.SystemProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 单核状态（由首页处理器区块移入监控页） */
data class CpuCore(
    val index: Int,
    val pct: Int?,
    val curMhz: Int?,
    val rangeText: String?,
)

/** 电池三指标（由首页温度卡片移入监控页） */
data class BatteryStats(
    val levelPct: Int?,
    val tempC: Double?,
    val currentMa: Int?,
    val voltageMv: Int?,
    val powerW: Double?,
    val charging: Boolean?, // true=充电中（含已充满），false=放电中，null=未知
)

/**
 * 监控页真实采集（设备监控面板）：
 * - 处理器总体 + 每核（CPU 占用受限时 ShizukuX shell 兜底）
 * - GPU / 内部存储 / 正在运行 / 交换 / 电池温度 / 设备详情（自首页移入）
 * 帧率 / 全局帧率 / 热区温度采集已随卡片移除。
 */
class MonitorViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = (getApplication<Application>() as XToolboxApp).container

    // ---- CPU 总体占用 ----
    private val _cpu = MutableStateFlow<Double?>(null)
    val cpu: StateFlow<Double?> = _cpu

    // ---- 内部存储 / 正在运行 / 交换 ----
    private val _storage = MutableStateFlow<Pair<Long, Long>?>(null) // used,total bytes
    val storage: StateFlow<Pair<Long, Long>?> = _storage

    private val _mem = MutableStateFlow<Pair<Long, Long>?>(null) // used,total bytes
    val mem: StateFlow<Pair<Long, Long>?> = _mem

    private val _swap = MutableStateFlow<Pair<Long, Long>?>(null) // used,total bytes
    val swap: StateFlow<Pair<Long, Long>?> = _swap

    // ---- GPU ----
    private val _gpu = MutableStateFlow<GpuManager.GpuInfo?>(null)
    val gpu: StateFlow<GpuManager.GpuInfo?> = _gpu

    // ---- 处理器每核 ----
    private val _cores = MutableStateFlow<List<CpuCore>>(emptyList())
    val cores: StateFlow<List<CpuCore>> = _cores

    // ---- 电池（温度 / 电流 / 功耗，自首页移入） ----
    private val _battery = MutableStateFlow<BatteryStats?>(null)
    val battery: StateFlow<BatteryStats?> = _battery

    // ---- 设备详情 ----
    private val _assets = MutableStateFlow<DevAssetsManager.DeviceAssets?>(null)
    val assets: StateFlow<DevAssetsManager.DeviceAssets?> = _assets

    private val _slot = MutableStateFlow<String?>(null)
    val slot: StateFlow<String?> = _slot

    private val _buildDate = MutableStateFlow<String?>(null)
    val buildDate: StateFlow<String?> = _buildDate

    private val _rootLabel = MutableStateFlow<String?>(null)
    val rootLabel: StateFlow<String?> = _rootLabel

    private val _moduleCount = MutableStateFlow<Int?>(null)
    val moduleCount: StateFlow<Int?> = _moduleCount

    // ---- 设备详情扩展（型号 / 补丁 / 系统 / 基带 / 内核 / IMEI） ----
    private val _marketName = MutableStateFlow<String?>(null)
    val marketName: StateFlow<String?> = _marketName

    private val _securityPatch = MutableStateFlow<String?>(null)
    val securityPatch: StateFlow<String?> = _securityPatch

    private val _systemVersion = MutableStateFlow<String?>(null)
    val systemVersion: StateFlow<String?> = _systemVersion

    private val _baseband = MutableStateFlow<String?>(null)
    val baseband: StateFlow<String?> = _baseband

    private val _kernel = MutableStateFlow<String?>(null)
    val kernel: StateFlow<String?> = _kernel

    private val _imei = MutableStateFlow<String?>(null)
    val imei: StateFlow<String?> = _imei

    // ---- 屏幕刷新率（Display 直读；设备详情 FPS 同源） ----
    private val _screenRefreshRate = MutableStateFlow<Float?>(null)
    val screenRefreshRate: StateFlow<Float?> = _screenRefreshRate

    private var tickerJob: Job? = null

    private val prevCores = Array(16) { readCoreStat(it) }
    private var staticTick = 0

    init {
        // 设备详情等静态信息 + 存储总览：进入即刷新，随后低频兜底
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                refreshDeviceStatic()
                readStorage()
            }
        }
    }

    /** 设备详情静态信息（进入即读，随后每 15s 低频刷新） */
    private suspend fun refreshDeviceStatic() = withContext(Dispatchers.IO) {
        _assets.value = container.devAssetsManager.assets()
        _slot.value = runCatching { getprop("ro.boot.slot_suffix") }.getOrNull()?.take(4)
        _buildDate.value = runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(Build.TIME))
        }.getOrNull()
        val rootStatus = runCatching { container.rootEcoManager.probeFrameworks() }.getOrNull()
        val ps = container.privilegeStatus()
        _rootLabel.value = when {
            rootStatus?.kernelSu == true -> "KernelSU"
            rootStatus?.magisk == true -> "Magisk"
            rootStatus?.apatch == true -> "APatch"
            ps.rootReady -> "Root"
            ps.shizukuReady -> "ShizukuX"
            else -> "未授权"
        }
        _moduleCount.value = runCatching { container.rootEcoManager.listModules().size }.getOrNull()
        _screenRefreshRate.value = SystemProbe.screenRefreshRate(getApplication())
        // 设备详情扩展字段
        _marketName.value = getprop("ro.product.marketname") ?: Build.MODEL
        _securityPatch.value = runCatching { Build.VERSION.SECURITY_PATCH }.getOrNull()?.takeIf { it.isNotBlank() }
        _systemVersion.value = getprop("ro.build.display.id") ?: Build.DISPLAY
        _baseband.value = getprop("gsm.version.baseband")
        _kernel.value = readKernelVersion()
        _imei.value = readImei()
    }

    /** 页面可见时启动采集（生命周期挂钩） */
    fun attach(activity: Activity) {
        if (tickerJob != null) return
        startTicker()
    }

    fun detach() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun startTicker() {
        tickerJob = viewModelScope.launch {
            var prevCpu: SystemProbe.CpuSample? = null
            var tick = 0
            while (true) {
                tick++
                // 每 2 拍（1s）：CPU 总体 / 每核 / 内存 / 交换 / GPU
                if (tick % 2 == 0) {
                    val cpuSample = SystemProbe.readCpuSampleWithFallback(container.shizukuClient)
                    if (cpuSample != null) {
                        val pct = SystemProbe.cpuUsagePercent(prevCpu, cpuSample)
                        if (pct != null) _cpu.value = pct
                        prevCpu = cpuSample
                    }
                    readCores()
                    readMemSwap()
                    _gpu.value = readGpu()
                }
                // 每 4 拍（2s）：电池（同首页口径）
                if (tick % 4 == 0) {
                    _battery.value = readBattery()
                }
                // 每 30 拍（15s）：存储总览 + 设备静态
                staticTick++
                if (staticTick % 30 == 0) {
                    readStorage()
                    refreshDeviceStatic()
                }
                delay(500)
            }
        }
    }

    /** 内部存储总览（df /data，普通权限可读；低频） */
    private suspend fun readStorage() = withContext(Dispatchers.IO) {
        _storage.value = container.storageManager.overview().let {
            val used = it.usedBytes ?: return@let null
            val total = it.totalBytes ?: return@let null
            used to total
        }
    }

    /** 正在运行（内存） + 交换（同首页口径） */
    private suspend fun readMemSwap() = withContext(Dispatchers.IO) {
        val am = getApplication<Application>().getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        _mem.value = (mi.totalMem - mi.availMem) to mi.totalMem

        val memInfo = runCatching { File("/proc/meminfo").readText() }.getOrNull()
        val swapTotalKb = memInfo?.let { parseMeminfo(it, "SwapTotal") }
        val swapFreeKb = memInfo?.let { parseMeminfo(it, "SwapFree") }
        if (swapTotalKb != null && swapFreeKb != null) {
            _swap.value = ((swapTotalKb - swapFreeKb) * 1024L) to (swapTotalKb * 1024L)
        }
    }

    /** 处理器每核状态（/proc/stat 差分 + 频率直读，同首页口径） */
    private suspend fun readCores() = withContext(Dispatchers.IO) {
        val nowCores = (0 until 16).map { readCoreStat(it) }
        val coreRows = mutableListOf<CpuCore>()
        nowCores.forEachIndexed { i, now ->
            val prev = prevCores[i]
            prevCores[i] = now
            if (now != null && prev != null) {
                val dTotal = (now.first - prev.first).coerceAtLeast(0)
                val dIdle = (now.second - prev.second).coerceAtLeast(0)
                val pct = if (dTotal > 0) ((dTotal - dIdle) * 100 / dTotal).toInt() else 0
                coreRows += CpuCore(i, pct, coreFreqMhz(i), coreRangeText(i))
            } else {
                coreRows += CpuCore(i, null, coreFreqMhz(i), coreRangeText(i))
            }
        }
        _cores.value = coreRows
    }

    private var gpuShellTick = 0
    private var gpuShellCache: GpuManager.GpuInfo? = null

    /** GPU：直读完整则直接用；残缺（SELinux 拦截典型）则每 5 拍经 shell 兜底并缓存完整值，避免退回残缺显示 */
    private suspend fun readGpu(): GpuManager.GpuInfo? {
        val direct = runCatching { container.gpuManager.probe() }.getOrNull()
        val complete = direct != null &&
            direct.freqKHz != null && direct.governor != null && direct.name != null
        if (complete) {
            gpuShellCache = null
            return direct
        }
        gpuShellTick++
        if (gpuShellTick % 5 == 0) {
            val shell = runCatching { container.gpuManager.probeWithShell(container.router) }.getOrNull()
            if (shell != null && (shell.freqKHz != null || shell.name != null || shell.governor != null)) {
                gpuShellCache = shell
            }
            return shell ?: gpuShellCache ?: direct
        }
        return gpuShellCache ?: direct
    }

    /** 电池三指标（同首页口径；功耗按电流绝对值计算，充电方向不显示负数） */
    private fun readBattery(): BatteryStats? = runCatching {
        val ctx = getApplication<Application>()
        val sticky = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)?.takeIf { it >= 0 }
        val tempC = sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)?.takeIf { it >= 0 }?.div(10.0)
        val voltage = sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.takeIf { it >= 0 }
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val currentUa = runCatching { bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) }.getOrNull()
        val currentMa = currentUa?.div(1000)
        // 电流为有符号（放电为负，部分固件充电为负）；功耗一律按绝对值计算
        val powerW = if (currentMa != null && voltage != null) Math.abs(currentMa) * voltage / 1_000_000.0 else null
        val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING, BatteryManager.BATTERY_STATUS_FULL -> true
            BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> false
            else -> null
        }
        BatteryStats(level, tempC, currentMa, voltage, powerW, charging)
    }.getOrNull()

    private fun parseMeminfo(text: String, key: String): Long? =
        text.lineSequence().firstOrNull { it.startsWith(key) }
            ?.split(":")
            ?.getOrNull(1)
            ?.trim()
            ?.split(" ")
            ?.firstOrNull()
            ?.toLongOrNull()

    private fun readCoreStat(index: Int): Pair<Long, Long>? = runCatching {
        val line = File("/proc/stat").readLines().firstOrNull { it.startsWith("cpu$index ") } ?: return null
        val parts = line.split(" ").filter { it.isNotBlank() }
        if (parts.size < 5) return null
        val user = parts[1].toLong()
        val nice = parts[2].toLong()
        val system = parts[3].toLong()
        val idle = parts[4].toLong()
        val ioWait = parts.getOrNull(5)?.toLongOrNull() ?: 0L
        (user + nice + system + idle + ioWait) to idle
    }.getOrNull()

    private fun coreFreqMhz(index: Int): Int? = runCatching {
        File("/sys/devices/system/cpu/cpu$index/cpufreq/scaling_cur_freq").readText().trim().toLong().div(1000).toInt()
    }.getOrNull()

    private fun coreRangeText(index: Int): String? = runCatching {
        val min = File("/sys/devices/system/cpu/cpu$index/cpufreq/scaling_min_freq").readText().trim().toLong().div(1000).toInt()
        val max = File("/sys/devices/system/cpu/cpu$index/cpufreq/scaling_max_freq").readText().trim().toLong().div(1000).toInt()
        "${min}~${max}MHz"
    }.getOrNull()

    private fun getprop(key: String): String? = runCatching {
        val p = Runtime.getRuntime().exec(arrayOf("getprop", key))
        p.inputStream.bufferedReader().readText().trim().ifEmpty { null }
    }.getOrNull()

    /** 内核版本：/proc/version 解析，兜底 System.getProperty("os.version") */
    private fun readKernelVersion(): String? {
        val fromProc = runCatching {
            File("/proc/version").readLines().firstOrNull()
                ?.substringAfter("Linux version ")
                ?.substringBefore(" (")
                ?.trim()
        }.getOrNull()
        return fromProc?.takeIf { it.isNotBlank() }
            ?: runCatching { System.getProperty("os.version") }.getOrNull()
    }

    /**
     * IMEI：① 设备属性（部分机型开放 ro.ril.oem.imei*）→ ② TelephonyManager 直读
     * （需 READ_PHONE_STATE，Android 10+ 普通应用通常受限）→ ③ ShizukuX 设备所有者
     * 借权（service call iphonesubinfo，DO 身份有 READ_PHONE_STATE）→ ④ ShizukuX shell
     * dumpsys 兜底。全部失败返回 null，界面显示 "--"。
     */
    private suspend fun readImei(): String? {
        for (key in listOf("ro.ril.oem.imei1", "ro.ril.oem.imei", "ro.ril.oem.imei2", "gsm.imei")) {
            val v = runCatching { getprop(key) }.getOrNull()
            if (!v.isNullOrBlank()) return v
        }
        val direct = runCatching {
            val tm = getApplication<Application>().getSystemService(Context.TELEPHONY_SERVICE) as android.telephony.TelephonyManager
            if (Build.VERSION.SDK_INT >= 29) tm.imei else tm.deviceId
        }.getOrNull()
        if (!direct.isNullOrBlank()) return direct
        // 3) ShizukuX 内置设备所有者借权（DO 级 shell），service call 直读 IMEI
        val doImei = runCatching {
            val binder = rikka.shizuku.ShizukuXAPI.Dhizuku.getBinder() ?: return@runCatching null
            val svc = moe.shizuku.server.IShizukuService.Stub.asInterface(binder)
            val proc = svc.newProcess(
                arrayOf("service", "call", "iphonesubinfo", "1", "s16", getApplication<Application>().packageName),
                null,
                null,
            )
            val out = android.os.ParcelFileDescriptor.AutoCloseInputStream(proc.inputStream)
                .bufferedReader().readText()
            runCatching { proc.destroy() }
            parseServiceCallImei(out)
        }.getOrNull()
        if (!doImei.isNullOrBlank()) return doImei
        // 4) ShizukuX shell 直读 IMEI 属性（MIUI ro.miui.restrict_imei 只拦截应用域，shell/root 可读）
        val shellImei = runCatching {
            val res = container.shizukuClient.exec(
                com.xtoolbox.app.core.privilege.ShellCommand(
                    "getprop ro.ril.oem.imei1; getprop ro.ril.oem.imei; getprop persist.radio.imei; getprop ro.ril.oem.imei2"
                )
            )
            res.stdout.lineSequence().map { it.trim() }
                .firstOrNull { it.length in 14..20 && it.all { ch -> ch.isDigit() } }
        }.getOrNull()
        if (!shellImei.isNullOrBlank()) return shellImei
        // 5) 兜底：ShizukuX shell dumpsys telephony.registry
        return runCatching {
            val res = container.shizukuClient.exec(com.xtoolbox.app.core.privilege.ShellCommand("dumpsys telephony.registry"))
            val line = res.stdout.lineSequence().firstOrNull { it.contains("mImei=") }
            line?.substringAfter("mImei=")?.substringBefore(" ")?.trim()?.takeIf { it.length in 8..20 }
        }.getOrNull()
    }

    /** 解析 service call 输出的 Parcel 十六进制为 IMEI 数字串 */
    private fun parseServiceCallImei(out: String): String? = runCatching {
        val words = Regex("[0-9a-fA-F]{8}").findAll(out).map { it.value.toLong(16) }.toList()
        if (words.size < 2) return@runCatching null
        val sb = StringBuilder()
        for (w in words.drop(1)) { // 跳过首个 parcel size 字
            val c1 = ((w shr 16) and 0xFFFF).toInt().toChar()
            val c2 = (w and 0xFFFF).toInt().toChar()
            if (c1.code == 0 && c2.code == 0) break
            if (c1.isDigit()) sb.append(c1)
            if (c2.isDigit()) sb.append(c2)
        }
        sb.toString().takeIf { it.length in 14..20 }
    }.getOrNull()

    override fun onCleared() {
        detach()
        super.onCleared()
    }
}
