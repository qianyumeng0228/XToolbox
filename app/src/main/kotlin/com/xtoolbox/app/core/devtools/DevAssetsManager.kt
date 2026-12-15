package com.xtoolbox.app.core.devtools

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 设备资产与自检（§3.2 开发辅助：设备资产只读画像、CPU/存储测速、传感器自检）。
 *
 * 全部只读（L0）；测速仅 CPU 计算 + 临时文件读写（不触碰用户数据）。
 * 屏幕自检（色块）在 UI 层实现全屏色块切换。
 */
class DevAssetsManager(private val context: Context) {

    data class DeviceAssets(
        val manufacturer: String,
        val model: String,
        val device: String,
        val board: String,
        val hardware: String,
        val socModel: String,
        val socManufacturer: String,
        val sdkInt: Int,
        val androidVersion: String,
        val buildId: String,
        val abi: String,
        val fingerprint: String,
    )

    data class BenchmarkResult(
        val cpuScore: Double,       // 单线程相对分（越大越快）
        val writeMbps: Double,
        val readMbps: Double,
    )

    fun assets(): DeviceAssets = DeviceAssets(
        manufacturer = Build.MANUFACTURER,
        model = Build.MODEL,
        device = Build.DEVICE,
        board = Build.BOARD,
        hardware = Build.HARDWARE,
        socModel = Build.SOC_MODEL,
        socManufacturer = Build.SOC_MANUFACTURER,
        sdkInt = Build.VERSION.SDK_INT,
        androidVersion = Build.VERSION.RELEASE,
        buildId = Build.ID,
        abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown",
        fingerprint = Build.FINGERPRINT,
    )

    /** 传感器列表（SensorManager，只读） */
    fun sensors(): List<Pair<String, String>> {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        return sm.getSensorList(Sensor.TYPE_ALL)
            .map { it.name to sensorTypeName(it.type) }
            .distinctBy { it.first }
            .take(60)
    }

    /** CPU 测速：素数筛（多次取优），相对分 */
    suspend fun cpuBenchmark(): Double = withContext(Dispatchers.Default) {
        var best = 0L
        repeat(3) {
            val start = System.nanoTime()
            sievePrimeCount(2_000_000)
            val elapsed = System.nanoTime() - start
            if (best == 0L || elapsed < best) best = elapsed
        }
        // 归一化：耗时越小分越高
        (5_000_000_000.0 / best).coerceAtMost(100.0)
    }

    /** 存储测速：应用私有目录临时文件读写（不触碰用户数据） */
    suspend fun storageBenchmark(): Pair<Double, Double> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "bench")
        dir.mkdirs()
        val file = File(dir, "bench_${System.currentTimeMillis()}.tmp")
        val buf = ByteArray(4 * 1024 * 1024)
        val rounds = 8
        val sizeBytes = buf.size.toLong() * rounds
        try {
            val wStart = System.nanoTime()
            file.outputStream().use { out ->
                repeat(rounds) { out.write(buf) }
            }
            val wElapsed = System.nanoTime() - wStart
            val rStart = System.nanoTime()
            file.inputStream().use { inp ->
                var total = 0
                val chunk = ByteArray(64 * 1024)
                while (true) {
                    val n = inp.read(chunk)
                    if (n < 0) break
                    total += n
                }
            }
            val rElapsed = System.nanoTime() - rStart
            val writeMbps = sizeBytes / 1024.0 / 1024.0 / (wElapsed / 1e9)
            val readMbps = sizeBytes / 1024.0 / 1024.0 / (rElapsed / 1e9)
            writeMbps to readMbps
        } finally {
            file.delete()
        }
    }

    private fun sievePrimeCount(n: Int): Int {
        if (n < 2) return 0
        val sieve = BooleanArray(n + 1)
        sieve[0] = true
        sieve[1] = true
        var count = 0
        var i = 2
        while (i * i <= n) {
            if (!sieve[i]) {
                var j = i * i
                while (j <= n) {
                    sieve[j] = true
                    j += i
                }
            }
            i++
        }
        for (k in 2..n) if (!sieve[k]) count++
        return count
    }

    private fun sensorTypeName(type: Int): String = when (type) {
        Sensor.TYPE_ACCELEROMETER -> "加速度"
        Sensor.TYPE_GYROSCOPE -> "陀螺仪"
        Sensor.TYPE_MAGNETIC_FIELD -> "磁力"
        Sensor.TYPE_LIGHT -> "光线"
        Sensor.TYPE_PROXIMITY -> "距离"
        Sensor.TYPE_PRESSURE -> "气压"
        Sensor.TYPE_TEMPERATURE -> "温度"
        Sensor.TYPE_RELATIVE_HUMIDITY -> "湿度"
        Sensor.TYPE_STEP_COUNTER -> "计步"
        Sensor.TYPE_HEART_RATE -> "心率"
        Sensor.TYPE_ROTATION_VECTOR -> "旋转矢量"
        Sensor.TYPE_GAME_ROTATION_VECTOR -> "游戏旋转矢量"
        Sensor.TYPE_AMBIENT_TEMPERATURE -> "环境温度"
        Sensor.TYPE_GRAVITY -> "重力"
        Sensor.TYPE_LINEAR_ACCELERATION -> "线性加速度"
        else -> "其他($type)"
    }
}
