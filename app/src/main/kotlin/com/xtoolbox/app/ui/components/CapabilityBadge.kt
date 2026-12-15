package com.xtoolbox.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtoolbox.app.core.capability.CapabilityStatus
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.ui.theme.CapNeedRoot
import com.xtoolbox.app.ui.theme.CapPartial
import com.xtoolbox.app.ui.theme.CapSupported
import com.xtoolbox.app.ui.theme.CapUnsupported

/**
 * 能力徽章四态（技术规范 §6.1）：
 * 可用（绿）/ 部分可用（黄）/ 不支持（灰）/ 需 Root（紫）。
 *
 * 徽章必带「查看原因」入口（onShowReason），禁止只置灰不解释。
 *
 * @param status      能力三态
 * @param minPrivilege 该能力最低档位（用于「需 Root」态判断）
 * @param onShowReason 点击原因入口回调；传 null 时不渲染原因图标
 */
@Composable
fun CapabilityBadge(
    status: CapabilityStatus,
    minPrivilege: PrivilegeLevel,
    modifier: Modifier = Modifier,
    onShowReason: (() -> Unit)? = null,
) {
    // 需 Root 态：不支持 且 最低档位为 ROOT（紫）
    val needsRoot = status != CapabilityStatus.SUPPORTED && minPrivilege == PrivilegeLevel.ROOT
    val label: String
    val fg: Color
    val bg: Color
    when {
        status == CapabilityStatus.SUPPORTED -> {
            label = "可用"; fg = CapSupported; bg = Color(0x2622C55E)
        }
        status == CapabilityStatus.PARTIAL -> {
            label = "部分可用"; fg = CapPartial; bg = Color(0x26EAB308)
        }
        needsRoot -> {
            label = "需 Root"; fg = CapNeedRoot; bg = Color(0x268B5CF6)
        }
        else -> {
            label = "不支持"; fg = CapUnsupported; bg = Color(0x2694A3B8)
        }
    }

    Row(
        modifier = modifier
            .background(bg, RoundedCornerShape(50))
            .padding(start = 10.dp, end = if (onShowReason != null) 4.dp else 10.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
        if (onShowReason != null) {
            Icon(
                Icons.Filled.Info,
                contentDescription = "查看原因",
                tint = fg,
                modifier = Modifier
                    .padding(start = 2.dp, end = 4.dp)
                    .clickable(onClick = onShowReason)
                    .padding(2.dp),
            )
        }
    }
}
