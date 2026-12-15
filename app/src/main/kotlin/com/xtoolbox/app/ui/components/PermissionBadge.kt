package com.xtoolbox.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.ui.theme.LevelDeviceOwner
import com.xtoolbox.app.ui.theme.LevelNormal
import com.xtoolbox.app.ui.theme.LevelRoot
import com.xtoolbox.app.ui.theme.LevelShizuku

/** 权限档位徽标：普通=灰 / Shizuku=蓝 / DO=紫 / Root=金 */
@Composable
fun PermissionBadge(level: PrivilegeLevel, modifier: Modifier = Modifier) {
    val (fg, bg) = when (level) {
        PrivilegeLevel.NORMAL -> LevelNormal to Color(0x1F94A3B8)
        PrivilegeLevel.SHIZUKU -> LevelShizuku to Color(0x264F8CFF)
        PrivilegeLevel.DEVICE_OWNER -> LevelDeviceOwner to Color(0x268B5CF6)
        PrivilegeLevel.ROOT -> LevelRoot to Color(0x26FBBF24)
    }
    Row(
        modifier = modifier
            .background(bg, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = level.label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
