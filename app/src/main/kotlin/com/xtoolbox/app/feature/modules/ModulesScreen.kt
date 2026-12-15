package com.xtoolbox.app.feature.modules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 模块中心（P3 实现）。
 * 沿用「打包成 Magisk 模块」范式：module.prop + system/ 目录 + service.sh，
 * 输出标准 zip；安装路径探测 /data/adb/modules → /data/adb/ksu/modules。
 */
@Composable
fun ModulesScreen(modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("模块中心", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "P3 版本开放（需 ShizukuXX / Root）",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                fontSize = 13.sp,
            )
        }
        item {
            PlanCard("模块管理", "Magisk / KernelSU / APatch 模块列表、安装、卸载、启停")
        }
        item {
            PlanCard("模块模板生成", "选择能力（system 文件替换 / service.sh / 键位映射）→ 生成标准 zip")
        }
        item {
            PlanCard("framework 转模块", "把已改过的系统文件差异打包为 systemless 模块")
        }
        item {
            PlanCard("系统化", "模块内容反向刷入系统分区（需 remount）")
        }
    }
}

@Composable
private fun PlanCard(title: String, desc: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Spacer(Modifier.height(3.dp))
            Text(desc, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        }
    }
}
