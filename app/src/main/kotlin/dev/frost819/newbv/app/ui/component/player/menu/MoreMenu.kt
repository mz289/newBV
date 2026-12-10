package dev.frost819.newbv.app.ui.component.player.menu

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.frost819.newbv.app.ui.component.player.menu.component.PlayerThreeLevelMenu
import dev.frost819.newbv.app.ui.component.player.menu.component.RadioMenuList
import dev.frost819.newbv.app.ui.state.player.MenuFocusState
import dev.frost819.newbv.app.ui.state.player.VideoPlayerMoreMenuItem

/**
 * 「更多」设置面板。
 *
 * 双列布局：左侧为选项值面板（RadioMenuList），右侧为子项列表：
 * - 音量均衡：关闭 / 开启（响度归一，见 player 模块 LoudnessNormalizeProcessor）
 *
 * @param loudnessNormalize 音量均衡是否开启
 * @param onLoudnessNormalizeChange 音量均衡开关回调
 * @param onFocusStateChange 焦点状态变化回调
 */
@Composable
fun MoreMenuList(
    modifier: Modifier = Modifier,
    loudnessNormalize: Boolean,
    onLoudnessNormalizeChange: (Boolean) -> Unit,
    onFocusStateChange: (MenuFocusState) -> Unit,
) {
    PlayerThreeLevelMenu(
        modifier = modifier,
        categories = VideoPlayerMoreMenuItem.entries,
        categoryLabel = { it.displayName },
        onFocusStateChange = onFocusStateChange,
    ) { selectedItem, itemModifier, backToMenu ->
        when (selectedItem) {
            VideoPlayerMoreMenuItem.LoudnessNormalize ->
                RadioMenuList(
                    modifier = itemModifier,
                    items = listOf("关闭", "开启"),
                    selected = if (loudnessNormalize) 1 else 0,
                    onSelectedChanged = { onLoudnessNormalizeChange(it == 1) },
                    onFocusBackToParent = backToMenu,
                )
        }
    }
}
