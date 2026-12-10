package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import dev.frost819.newbv.app.ui.component.BatchActionBar
import dev.frost819.newbv.app.ui.component.BatchModeEntryButton
import dev.frost819.newbv.app.ui.component.EmptyTip
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.videoCardGridCells
import dev.frost819.newbv.app.ui.component.videoGridHSpacing
import dev.frost819.newbv.app.ui.component.videoGridVSpacing
import dev.frost819.newbv.app.ui.component.SelectionOverlay
import dev.frost819.newbv.app.ui.component.dialog.ConfirmDialog
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCard
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.viewmodel.personal.PersonalViewModel

/**
 * 稍后再看页面。
 *
 * 按观看状态分为"未看完"和"已看完"两组，4 列网格展示。
 * 使用 [mutableStateListOf] 原地增删，删除项后 Compose 自动保持焦点到同位置下一项。
 *
 * @param viewModel 个人页 ViewModel。
 * @param navController 导航控制器。
 * @param focusSaver 焦点恢复器（由 MainScreen 共享传入）。
 */
@Composable
fun ToViewScreen(
    modifier: Modifier = Modifier,
    viewModel: PersonalViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    var showClearConfirm by remember { mutableStateOf(false) }

    val (unwatched, watched) =
        remember(state.toViewItems) {
            state.toViewItems.partition { it.progress != -1 }
        }

    if (state.toViewItems.isEmpty() && !state.toViewLoading && !state.toViewError) {
        EmptyTip(text = "没有稍后再看的视频", modifier = modifier)
        return
    }

    TvLazyVerticalGrid(
        modifier = modifier,
        state = gridState,
        columns = videoCardGridCells(),
        contentPadding = PaddingValues(24.dp),
        horizontalArrangement = Arrangement.spacedBy(videoGridHSpacing()),
        verticalArrangement = Arrangement.spacedBy(videoGridVSpacing()),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "toview_batch_bar") {
            if (state.toViewSelectionMode) {
                BatchActionBar(
                    selectedCount = state.toViewSelectedAids.size,
                    allSelected =
                        state.toViewItems.isNotEmpty() &&
                            state.toViewSelectedAids.size == state.toViewItems.size,
                    busy = state.toViewBusy,
                    onSelectAll = viewModel::selectAllToView,
                    onDeleteSelected = viewModel::deleteSelectedToView,
                    onClear = { showClearConfirm = true },
                    onCancel = viewModel::toggleToViewSelectionMode,
                )
            } else {
                BatchModeEntryButton(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    onClick = viewModel::toggleToViewSelectionMode,
                )
            }
        }

        if (unwatched.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "unwatched_header") {
                SectionHeader(title = "未看完 (${unwatched.size})")
            }
            itemsIndexed(items = unwatched) { index, item ->
                val cardData =
                    remember(item) { VideoCardData.fromToViewItem(item) }
                val selected = state.toViewSelectionMode && item.oid in state.toViewSelectedAids
                Box {
                    SmallVideoCard(
                        modifier = Modifier.focusSaverItem(focusSaver, "toview_unwatched_$index"),
                        data = cardData,
                        onClick = {
                            if (state.toViewSelectionMode) {
                                viewModel.toggleToViewSelected(item.oid)
                            } else {
                                navController.navigateFromVideoCard(cardData)
                            }
                        },
                        onGoToDetailPage =
                            if (state.toViewSelectionMode) {
                                null
                            } else {
                                { navController.navigateFromVideoCard(cardData, forceDetail = true) }
                            },
                        onRemoveWatchLater =
                            if (state.toViewSelectionMode) {
                                null
                            } else {
                                { viewModel.delToView(aid = item.oid) }
                            },
                        onGoToUpPage =
                            if (state.toViewSelectionMode) {
                                null
                            } else {
                                item.mid?.let { mid ->
                                    { navController.navigate(UserSpaceRoute(mid = mid, name = item.author)) }
                                }
                            },
                    )
                    if (state.toViewSelectionMode) {
                        SelectionOverlay(
                            selected = selected,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                }
            }
        }

        if (watched.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "watched_header") {
                SectionHeader(title = "已看完 (${watched.size})")
            }
            itemsIndexed(items = watched) { index, item ->
                val cardData =
                    remember(item) { VideoCardData.fromToViewItem(item) }
                val selected = state.toViewSelectionMode && item.oid in state.toViewSelectedAids
                Box {
                    SmallVideoCard(
                        modifier = Modifier.focusSaverItem(focusSaver, "toview_watched_$index"),
                        data = cardData,
                        onClick = {
                            if (state.toViewSelectionMode) {
                                viewModel.toggleToViewSelected(item.oid)
                            } else {
                                navController.navigateFromVideoCard(cardData)
                            }
                        },
                        onGoToDetailPage =
                            if (state.toViewSelectionMode) {
                                null
                            } else {
                                { navController.navigateFromVideoCard(cardData, forceDetail = true) }
                            },
                        onRemoveWatchLater =
                            if (state.toViewSelectionMode) {
                                null
                            } else {
                                { viewModel.delToView(aid = item.oid) }
                            },
                        onGoToUpPage =
                            if (state.toViewSelectionMode) {
                                null
                            } else {
                                item.mid?.let { mid ->
                                    { navController.navigate(UserSpaceRoute(mid = mid, name = item.author)) }
                                }
                            },
                    )
                    if (state.toViewSelectionMode) {
                        SelectionOverlay(
                            selected = selected,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            ListFooterTip(
                isLoading = state.toViewLoading,
                isError = state.toViewError,
                hasMore = false,
                itemsIsEmpty = state.toViewItems.isEmpty(),
                onRetry = viewModel::loadToView,
            )
        }
    }

    if (showClearConfirm) {
        ConfirmDialog(
            title = "清空稍后再看",
            message = "将清空稍后再看列表中的全部视频，此操作不可撤销。",
            confirmText = "清空",
            busy = state.toViewBusy,
            onConfirm = {
                showClearConfirm = false
                viewModel.clearToView()
            },
            onDismiss = { showClearConfirm = false },
        )
    }
}

/**
 * 分区标题。
 */
@Composable
private fun SectionHeader(title: String) {
    androidx.tv.material3.Text(
        text = title,
        style = androidx.tv.material3.MaterialTheme.typography.titleMedium,
        color = androidx.tv.material3.MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    )
}
