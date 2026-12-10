package dev.frost819.newbv.app.ui.component

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.core.focus.ControlFocusDefaults
import dev.frost819.newbv.core.focus.outerFocusBorder
import dev.frost819.newbv.core.focus.touchClickable

/**
 * 通用胶囊操作按钮：外描边聚焦、不放大；[selected] 时使用主题强调色底。
 *
 * 用于收藏夹页/收藏夹管理弹窗的「＋新建」「管理」等轻量操作。
 *
 * @param text 按钮文案
 * @param onClick 点击回调
 * @param selected 是否高亮（选中态）
 * @param enabled 是否可点（禁用时半透明并保留焦点能力，便于遥控器扫过）
 */
@Composable
fun ActionChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
) {
    // 禁用态只做视觉与行为拦截，不移除可聚焦性（遥控器扫过时仍能落焦并读出禁用文案）
    val guardedClick = { if (enabled) onClick() }
    Surface(
        onClick = guardedClick,
        modifier =
            modifier
                .touchClickable(onClick = guardedClick)
                .alpha(if (enabled) 1f else 0.45f),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
        border = ClickableSurfaceDefaults.border(focusedBorder = outerFocusBorder(50.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors =
            ControlFocusDefaults.surfaceColors(
                containerColor =
                    if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                contentColor =
                    if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
            ),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}
