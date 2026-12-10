package dev.frost819.newbv.app.ui.screen.personal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.ActionChip
import dev.frost819.newbv.app.ui.component.RemoteConsoleQrContent
import dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata
import dev.frost819.newbv.core.focus.confirmImeKeyboardOptions
import dev.frost819.newbv.core.focus.confirmOpenIme
import dev.frost819.newbv.core.focus.rememberConfirmImeBehavior
import dev.frost819.newbv.core.focus.touchClickable

/** 收藏夹标题长度上限（B 站接口限制）。 */
private const val FOLDER_TITLE_MAX_LEN = 20

/** 收藏夹简介长度上限（B 站接口限制）。 */
private const val FOLDER_INTRO_MAX_LEN = 200

/**
 * 收藏夹新建 / 编辑弹窗。
 *
 * 两个输入框（标题、简介）+ 公开/私密切换 + 取消/保存。打开即聚焦标题输入框但不拉起输入法，
 * 按确认键唤起输入法后输入；电视端输入不便时可用右侧远程管理二维码在手机上输入。
 *
 * 校验：标题必填且不超过 [FOLDER_TITLE_MAX_LEN] 字；简介不超过 [FOLDER_INTRO_MAX_LEN] 字。
 * 服务端错误（如重名、权限）由 [error] 传入并显示在保存按钮上方，弹窗保持打开可重试。
 *
 * 返回键：首次收起输入法并清除输入框焦点，再次返回关闭弹窗。
 *
 * @param folder 编辑时为原收藏夹（用于回填标题/简介/隐私）；新建传 null
 * @param error 服务端/操作错误文案，null 表示无错误
 * @param busy 保存请求进行中
 * @param onConfirm 保存回调：标题、简介、是否私密
 * @param onDismiss 关闭回调
 */
@Composable
fun FavoriteFolderDialog(
    folder: FavoriteFolderMetadata?,
    error: String?,
    busy: Boolean,
    onConfirm: (title: String, intro: String, isPrivate: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    // 以 folder 实体为 key：编辑弹窗先以列表数据打开、完整信息（简介/隐私）异步回填后
    // 重建输入初值；新建（null）时只初始化一次，用户输入不会被状态刷新覆盖
    var title by remember(folder) { mutableStateOf(folder?.title.orEmpty()) }
    var intro by remember(folder) { mutableStateOf(folder?.intro.orEmpty()) }
    var isPrivate by remember(folder) { mutableStateOf(folder?.isPrivate ?: false) }
    var localError by remember { mutableStateOf<String?>(null) }
    val titleFocusRequester = remember { FocusRequester() }
    val confirmIme = rememberConfirmImeBehavior()
    val softwareKeyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    // 返回键是否已收起输入法并清除输入框焦点（此时再次返回才关闭弹窗）
    var imeCollapsed by remember { mutableStateOf(false) }

    fun trySave() {
        val trimmedTitle = title.trim()
        val trimmedIntro = intro.trim()
        when {
            trimmedTitle.isEmpty() -> localError = "标题不能为空"
            trimmedTitle.length > FOLDER_TITLE_MAX_LEN -> localError = "标题不能超过 $FOLDER_TITLE_MAX_LEN 个字"
            trimmedIntro.length > FOLDER_INTRO_MAX_LEN -> localError = "简介不能超过 $FOLDER_INTRO_MAX_LEN 个字"
            else -> onConfirm(trimmedTitle, trimmedIntro, isPrivate)
        }
    }

    LaunchedEffect(Unit) {
        runCatching { titleFocusRequester.requestFocus() }
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BackHandler {
            if (imeCollapsed) {
                if (!busy) onDismiss()
            } else {
                imeCollapsed = true
                softwareKeyboard?.hide()
                focusManager.clearFocus(force = true)
            }
        }
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) {
            androidx.tv.material3.Surface(
                colors =
                    androidx.tv.material3.SurfaceDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                shape = MaterialTheme.shapes.large,
            ) {
                Row(
                    modifier = Modifier.padding(24.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.width(420.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = if (folder == null) "新建收藏夹" else "编辑收藏夹",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        OutlinedTextField(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { if (it.isFocused) imeCollapsed = false }
                                    .confirmOpenIme(confirmIme)
                                    .focusRequester(titleFocusRequester),
                            value = title,
                            onValueChange = {
                                title = it
                                localError = null
                            },
                            singleLine = true,
                            label = { Text("标题（最多 $FOLDER_TITLE_MAX_LEN 字）") },
                            shape = MaterialTheme.shapes.large,
                            colors =
                                OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.border,
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    cursorColor = MaterialTheme.colorScheme.primary,
                                ),
                            keyboardOptions = confirmImeKeyboardOptions(confirmIme, ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = {}),
                        )
                        OutlinedTextField(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { if (it.isFocused) imeCollapsed = false }
                                    .confirmOpenIme(confirmIme),
                            value = intro,
                            onValueChange = {
                                intro = it
                                localError = null
                            },
                            singleLine = true,
                            label = { Text("简介（可不填）") },
                            shape = MaterialTheme.shapes.large,
                            colors =
                                OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.border,
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    cursorColor = MaterialTheme.colorScheme.primary,
                                ),
                            keyboardOptions = confirmImeKeyboardOptions(confirmIme, ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { trySave() }),
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "可见范围：",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            ActionChip(
                                text = "公开",
                                onClick = { isPrivate = false },
                                selected = !isPrivate,
                            )
                            ActionChip(
                                text = "仅自己可见",
                                onClick = { isPrivate = true },
                                selected = isPrivate,
                            )
                        }
                        (localError ?: error)?.let { message ->
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            androidx.tv.material3.Button(
                                modifier = Modifier.weight(1f).touchClickable(onClick = { if (!busy) onDismiss() }),
                                onClick = { if (!busy) onDismiss() },
                            ) {
                                Text("取消", modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                            androidx.tv.material3.Button(
                                modifier = Modifier.weight(1f).touchClickable(onClick = { if (!busy) trySave() }),
                                onClick = { if (!busy) trySave() },
                            ) {
                                Text(
                                    text = if (busy) "保存中…" else "保存",
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            }
                        }
                    }

                    // 右列：远程管理二维码（电视输入不便时扫码用手机输入）
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RemoteConsoleQrContent(qrSize = 150.dp, showUrl = true)
                        Text(
                            text = "输入不便？扫码用手机输入",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
