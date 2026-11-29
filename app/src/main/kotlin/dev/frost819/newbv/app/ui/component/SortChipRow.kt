package dev.frost819.newbv.app.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.FilterChip
import androidx.tv.material3.FilterChipDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.core.focus.ControlFocusDefaults
import dev.frost819.newbv.core.focus.touchClickable

/**
 * 排序筛选行（收藏夹 / 订阅夹 / UP主页投稿共用）。
 *
 * 行首「排序」维度标签 + 单选 chip 列表，选中态高亮；
 * 与番剧索引筛选行同款视觉。排序选择会话内记忆，不持久化。
 *
 * @param options 排序选项（值 + 展示文案）。
 * @param selected 当前选中值。
 * @param onSelect 选中回调。
 * @param focusSaver 焦点恢复器（chip 焦点位置参与恢复）。
 * @param label 行首标签文案。
 * @param keyPrefix 焦点恢复 key 前缀（各页面取值不同，避免 key 冲突）。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun <T> SortChipRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    focusSaver: FocusSaver,
    modifier: Modifier = Modifier,
    label: String = "排序",
    keyPrefix: String = "sort",
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .padding(horizontal = 24.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            modifier = Modifier.width(56.dp),
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(
            modifier =
                Modifier
                    .weight(1f)
                    .focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        ) {
            items(options.size, key = { index -> index }) { index ->
                val (value, optionLabel) = options[index]
                FilterChip(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    modifier =
                        Modifier
                            .touchClickable(onClick = { onSelect(value) })
                            .focusSaverItem(focusSaver, "${keyPrefix}_$index"),
                    shape = FilterChipDefaults.shape(shape = ControlFocusDefaults.shape),
                    scale = FilterChipDefaults.scale(focusedScale = 1f),
                    colors = ControlFocusDefaults.filterColors(),
                    border = ControlFocusDefaults.filterBorder(),
                ) {
                    Text(
                        text = optionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color =
                            if (value == selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                    )
                }
            }
        }
    }
}
