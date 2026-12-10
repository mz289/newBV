package dev.frost819.newbv.app.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.core.focus.ControlFocusDefaults
import dev.frost819.newbv.core.focus.outerFocusBorder
import dev.frost819.newbv.core.focus.touchClickable

/**
 * 批量管理入口按钮。
 *
 * 列表页右上方的「批量管理」胶囊按钮，点击后进入多选模式。
 *
 * @param onClick 点击回调
 */
@Composable
fun BatchModeEntryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ActionChip(
        text = "批量管理",
        onClick = onClick,
        modifier = modifier,
    )
}

/**
 * 多选模式下的操作栏。
 *
 * 从左到右：全选/取消全选、删除所选、清空、完成。所选数量随文案实时变化；
 * 执行中的操作（网络请求未返回）期间按钮置灰，避免重复提交。
 *
 * @param selectedCount 已选数量
 * @param allSelected 是否已全选（决定首项文案为「取消全选」）
 * @param busy 是否有操作执行中
 * @param onSelectAll 全选/取消全选
 * @param onDeleteSelected 删除所选
 * @param onClear 清空全部
 * @param onCancel 退出多选模式
 */
@Composable
fun BatchActionBar(
    selectedCount: Int,
    allSelected: Boolean,
    busy: Boolean,
    onSelectAll: () -> Unit,
    onDeleteSelected: () -> Unit,
    onClear: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ActionChip(
            text = if (allSelected) "取消全选" else "全选",
            onClick = onSelectAll,
            selected = allSelected,
            enabled = !busy,
        )
        ActionChip(
            text = "删除所选 ($selectedCount)",
            onClick = onDeleteSelected,
            enabled = !busy && selectedCount > 0,
        )
        ActionChip(
            text = "清空",
            onClick = onClear,
            enabled = !busy,
        )
        ActionChip(
            text = "完成",
            onClick = onCancel,
            enabled = !busy,
        )
    }
}

/**
 * 卡片多选状态蒙层。
 *
 * 叠在视频卡片上（[Modifier.matchParentSize]）：多选模式下未选中为浅暗色提示，
 * 选中为深暗色 + 强调色描边 + 右上角对勾。本身不消费点击，点击仍由下层卡片处理。
 *
 * @param selected 是否选中
 */
@Composable
fun SelectionOverlay(
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .background(
                    Color.Black.copy(alpha = if (selected) 0.45f else 0.12f),
                    shape = RoundedCornerShape(10.dp),
                )
                .then(
                    if (selected) {
                        Modifier.border(
                            width = 3.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(10.dp),
                        )
                    } else {
                        Modifier
                    },
                ),
    ) {
        Box(
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(28.dp)
                    .background(
                        color =
                            if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                            },
                        shape = CircleShape,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    modifier = Modifier.size(18.dp),
                    imageVector = Icons.Filled.Check,
                    contentDescription = "已选中",
                    tint = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}

/**
 * 通用胶囊操作按钮。
 *
 * 与收藏夹 Tab 同款的 tv Surface 胶囊：外描边聚焦、不放大；[selected] 时使用主题强调色底。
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
