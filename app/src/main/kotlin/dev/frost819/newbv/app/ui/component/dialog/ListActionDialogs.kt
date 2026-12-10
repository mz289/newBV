package dev.frost819.newbv.app.ui.component.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.settings.SettingsMenuSelectItem
import dev.frost819.newbv.core.focus.touchClickable

/**
 * 操作列表弹窗。
 *
 * 以单选行样式列出若干操作（每行点击即执行并关闭弹窗），用于「管理当前收藏夹」
 * 这类一屏内可选动作不多、不需要二级菜单的场景。
 *
 * @param title 标题
 * @param actions 操作列表：显示文案 → 点击行为
 * @param onDismiss 关闭回调（返回键 / 点击弹窗外部）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionListDialog(
    title: String,
    actions: List<Pair<String, () -> Unit>>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BasicAlertDialog(
        modifier = modifier.padding(vertical = 24.dp),
        onDismissRequest = onDismiss,
    ) {
        Surface(
            modifier =
                Modifier
                    .fillMaxWidth(0.5f)
                    .wrapContentHeight(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
        ) {
            Column(
                modifier =
                    Modifier
                        .wrapContentHeight()
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 16.dp, bottom = 12.dp),
                )
                actions.forEach { (label, action) ->
                    SettingsMenuSelectItem(
                        text = label,
                        selected = false,
                        onClick = {
                            onDismiss()
                            action()
                        },
                    )
                }
            }
        }
    }
}

/**
 * 确认弹窗。
 *
 * 标题 + 说明文案 + 两枚按钮。用于清空列表、删除收藏夹等不可撤销操作。
 * 按钮顺序为「取消」「确认」，Dialog 打开时焦点默认落在首个可聚焦控件（取消），
 * 遥控器误按确认键不会直接触发破坏性操作。
 *
 * @param title 标题
 * @param message 说明文案
 * @param confirmText 确认按钮文案（如「清空」「删除」）
 * @param busy 是否有操作执行中（确认按钮置灰，取消仅在不忙时可点）
 * @param onConfirm 确认回调
 * @param onDismiss 关闭回调
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BasicAlertDialog(
        modifier = modifier.padding(vertical = 24.dp),
        onDismissRequest = { if (!busy) onDismiss() },
    ) {
        Surface(
            modifier =
                Modifier
                    .fillMaxWidth(0.5f)
                    .wrapContentHeight(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, bottom = 20.dp),
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    androidx.tv.material3.Button(
                        modifier = Modifier.weight(1f).touchClickable(onClick = { if (!busy) onDismiss() }),
                        onClick = { if (!busy) onDismiss() },
                    ) {
                        Text(text = "取消", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    }
                    Spacer(modifier = Modifier.weight(0.15f))
                    androidx.tv.material3.Button(
                        modifier = Modifier.weight(1f).touchClickable(onClick = { if (!busy) onConfirm() }),
                        onClick = { if (!busy) onConfirm() },
                    ) {
                        Text(
                            text = if (busy) "处理中…" else confirmText,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}
