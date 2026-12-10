package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import dev.frost819.newbv.app.ui.component.BatchEmptyFocusHandOff
import dev.frost819.newbv.app.ui.component.BatchToolbar
import dev.frost819.newbv.app.ui.component.EmptyTip
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.dialog.ConfirmDialog
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.screen.home.VideoFeedGrid
import dev.frost819.newbv.app.viewmodel.personal.PersonalViewModel
import dev.frost819.newbv.app.viewmodel.personal.historyItemKey

/**
 * 历史记录页面。
 *
 * 4 列网格 + 无限滚动，距离底部 20 条时触发加载更多。
 * 卡片底部显示播放进度条（progress/duration）。
 *
 * 首行「批量管理」入口：进入多选后工具栏吸顶常驻，卡片点击切换选中，返回键退出多选，
 * 可批量删除（二次确认）或一键清空；删除按条调用历史删除接口
 * （Web 通道 `POST /x/v2/history/delete`，App 通道 gRPC `History.Delete`）。
 *
 * @param viewModel 个人页 ViewModel。
 * @param navController 导航控制器。
 * @param focusSaver 焦点恢复器（由 MainScreen 共享传入）。
 * @param topNavFocusRequester 顶部 Tab 的焦点请求器：列表被删空、网格卸载时用它接住焦点。
 */
@Composable
fun HistoryScreen(
    modifier: Modifier = Modifier,
    viewModel: PersonalViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
    topNavFocusRequester: FocusRequester? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showClearConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val gridFocus = remember { mutableStateOf(false) }

    // 网格因清空 / 删空而整块卸载时焦点没有落点：交还顶部 Tab
    BatchEmptyFocusHandOff(
        hasItems = state.historyItems.isNotEmpty(),
        gridFocus = gridFocus,
        target = topNavFocusRequester,
    )

    if (state.historyItems.isEmpty() && !state.historyLoading && !state.historyError) {
        EmptyTip(text = "没有观看记录", modifier = modifier)
        return
    }

    VideoFeedGrid(
        items = state.historyItems,
        isLoading = state.historyLoading,
        isError = state.historyError,
        hasMore = state.historyHasMore,
        keyPrefix = "history",
        toCardData = VideoCardData::fromHistoryItem,
        onLoadMore = viewModel::loadHistory,
        onRetry = viewModel::loadHistory,
        navController = navController,
        focusSaver = focusSaver,
        modifier = modifier.onFocusChanged { gridFocus.value = it.hasFocus },
        selectionMode = state.historySelectionMode,
        selectedKeys = state.historySelectedKeys,
        itemKey = { historyItemKey(it) },
        onToggleSelect = viewModel::toggleHistorySelected,
        pinnedHeader = state.historySelectionMode,
        header = {
            BatchToolbar(
                selectionMode = state.historySelectionMode,
                selectedCount = state.historySelectedKeys.size,
                allSelected =
                    state.historyItems.isNotEmpty() &&
                        state.historySelectedKeys.size == state.historyItems.size,
                busy = state.historyBusy,
                onEnterSelectionMode = viewModel::toggleHistorySelectionMode,
                onSelectAll = viewModel::selectAllHistory,
                onClear = { showClearConfirm = true },
                onDeleteSelected = { showDeleteConfirm = true },
                onExitSelectionMode = viewModel::toggleHistorySelectionMode,
            )
        },
    )

    // 删除所选：不可撤销，二次确认（弹窗默认焦点在「取消」）
    if (showDeleteConfirm) {
        val count = state.historySelectedKeys.size
        ConfirmDialog(
            title = "删除所选的 $count 条记录",
            message = "将从观看历史中删除这 $count 条记录，此操作不可撤销。",
            confirmText = "删除",
            busy = state.historyBusy,
            onConfirm = {
                showDeleteConfirm = false
                viewModel.deleteSelectedHistory()
            },
            onDismiss = { showDeleteConfirm = false },
        )
    }

    if (showClearConfirm) {
        ConfirmDialog(
            title = "清空历史记录",
            message = "将清空全部观看记录（视频与剧集），此操作不可撤销。",
            confirmText = "清空",
            busy = state.historyBusy,
            onConfirm = {
                showClearConfirm = false
                viewModel.clearHistory()
            },
            onDismiss = { showClearConfirm = false },
        )
    }
}
