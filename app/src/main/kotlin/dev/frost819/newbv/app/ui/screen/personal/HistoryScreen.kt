package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import dev.frost819.newbv.app.ui.component.BatchActionBar
import dev.frost819.newbv.app.ui.component.BatchModeEntryButton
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
 * 顶部提供「批量管理」入口：进入多选后卡片点击切换选中，可批量删除或一键清空，
 * 删除按条调用历史删除接口（Web 通道 `POST /x/v2/history/delete`，App 通道 gRPC `History.Delete`）。
 *
 * @param viewModel 个人页 ViewModel。
 * @param navController 导航控制器。
 * @param focusSaver 焦点恢复器（由 MainScreen 共享传入）。
 */
@Composable
fun HistoryScreen(
    modifier: Modifier = Modifier,
    viewModel: PersonalViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showClearConfirm by remember { mutableStateOf(false) }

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
        modifier = modifier,
        selectionMode = state.historySelectionMode,
        selectedKeys = state.historySelectedKeys,
        itemKey = { historyItemKey(it) },
        onToggleSelect = viewModel::toggleHistorySelected,
        header = {
            if (state.historySelectionMode) {
                BatchActionBar(
                    selectedCount = state.historySelectedKeys.size,
                    allSelected =
                        state.historyItems.isNotEmpty() &&
                            state.historySelectedKeys.size == state.historyItems.size,
                    busy = state.historyBusy,
                    onSelectAll = viewModel::selectAllHistory,
                    onDeleteSelected = viewModel::deleteSelectedHistory,
                    onClear = { showClearConfirm = true },
                    onCancel = viewModel::toggleHistorySelectionMode,
                )
            } else {
                BatchModeEntryButton(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    onClick = viewModel::toggleHistorySelectionMode,
                )
            }
        },
    )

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
