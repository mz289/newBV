package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.BatchEmptyFocusHandOff
import dev.frost819.newbv.app.ui.component.BatchToolbar
import dev.frost819.newbv.app.ui.component.EmptyTip
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.SelectionCoverOverlay
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.dialog.ConfirmDialog
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.videoCardGridCells
import dev.frost819.newbv.app.ui.component.videoGridHSpacing
import dev.frost819.newbv.app.ui.component.videoGridVSpacing
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCard
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCardCoverShape
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.viewmodel.personal.PersonalViewModel
import dev.frost819.newbv.biliapi.entity.user.ToViewItem

/** 工具栏行的网格项 key（普通行 / 吸顶行共用，切换吸顶时保持同一身份）。 */
private const val TOVIEW_TOOLBAR_KEY = "toview_batch_bar"

/**
 * 稍后再看页面。
 *
 * 按观看状态分为"未看完"和"已看完"两组，网格展示；首个分组标题与批量管理入口同处首行。
 * 删除项后列表原地更新，Compose 自动保持焦点到同位置下一项。
 *
 * 批量管理见 [BatchToolbar]：多选态下工具栏吸顶常驻，返回键退出多选，删除所选 / 清空均需二次确认。
 *
 * @param viewModel 个人页 ViewModel。
 * @param navController 导航控制器。
 * @param focusSaver 焦点恢复器（由 MainScreen 共享传入）。
 * @param topNavFocusRequester 顶部 Tab 的焦点请求器：列表被删空、网格卸载时用它接住焦点。
 */
@Composable
fun ToViewScreen(
    modifier: Modifier = Modifier,
    viewModel: PersonalViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
    topNavFocusRequester: FocusRequester? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    var showClearConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val gridFocus = remember { mutableStateOf(false) }

    val (unwatched, watched) =
        remember(state.toViewItems) {
            state.toViewItems.partition { it.progress != -1 }
        }
    val selectionMode = state.toViewSelectionMode

    // 网格因清空 / 删空而整块卸载时焦点没有落点：交还顶部 Tab
    BatchEmptyFocusHandOff(
        hasItems = state.toViewItems.isNotEmpty(),
        gridFocus = gridFocus,
        target = topNavFocusRequester,
    )

    if (state.toViewItems.isEmpty() && !state.toViewLoading && !state.toViewError) {
        EmptyTip(text = "没有稍后再看的视频", modifier = modifier)
        return
    }

    TvLazyVerticalGrid(
        modifier = modifier.onFocusChanged { gridFocus.value = it.hasFocus },
        state = gridState,
        columns = videoCardGridCells(),
        contentPadding = PaddingValues(24.dp),
        horizontalArrangement = Arrangement.spacedBy(videoGridHSpacing()),
        verticalArrangement = Arrangement.spacedBy(videoGridVSpacing()),
    ) {
        // 普通态把首个分组标题并入工具栏行（标题在左、入口在右）；多选态让位给上下文操作栏
        val firstTitle: (@Composable () -> Unit)? =
            when {
                unwatched.isNotEmpty() -> ({ SectionTitle(title = "未看完", count = unwatched.size) })
                watched.isNotEmpty() -> ({ SectionTitle(title = "已看完", count = watched.size) })
                else -> null
            }
        val toolbar: @Composable () -> Unit = {
            BatchToolbar(
                selectionMode = selectionMode,
                selectedCount = state.toViewSelectedAids.size,
                allSelected =
                    state.toViewItems.isNotEmpty() &&
                        state.toViewSelectedAids.size == state.toViewItems.size,
                busy = state.toViewBusy,
                onEnterSelectionMode = viewModel::toggleToViewSelectionMode,
                onSelectAll = viewModel::selectAllToView,
                onClear = { showClearConfirm = true },
                onDeleteSelected = { showDeleteConfirm = true },
                onExitSelectionMode = viewModel::toggleToViewSelectionMode,
                title = firstTitle,
            )
        }
        if (selectionMode) {
            // key 按模式区分：item 与 stickyHeader 之间切换时强制以新 key 重建该项，
            // 不依赖同 key 变换项类型时内部吸顶索引的刷新时机
            stickyHeader(key = "${TOVIEW_TOOLBAR_KEY}_sticky") { toolbar() }
        } else {
            item(span = { GridItemSpan(maxLineSpan) }, key = TOVIEW_TOOLBAR_KEY) { toolbar() }
        }

        if (unwatched.isNotEmpty()) {
            itemsIndexed(items = unwatched) { index, item ->
                ToViewCard(
                    item = item,
                    focusKey = "toview_unwatched_$index",
                    selectionMode = selectionMode,
                    selected = selectionMode && item.oid in state.toViewSelectedAids,
                    focusSaver = focusSaver,
                    viewModel = viewModel,
                    navController = navController,
                )
            }
        }

        if (unwatched.isNotEmpty() && watched.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "watched_header") {
                SectionTitle(title = "已看完", count = watched.size)
            }
        }

        if (watched.isNotEmpty()) {
            itemsIndexed(items = watched) { index, item ->
                ToViewCard(
                    item = item,
                    focusKey = "toview_watched_$index",
                    selectionMode = selectionMode,
                    selected = selectionMode && item.oid in state.toViewSelectedAids,
                    focusSaver = focusSaver,
                    viewModel = viewModel,
                    navController = navController,
                )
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

    // 删除所选：不可撤销，二次确认（弹窗默认焦点在「取消」）
    if (showDeleteConfirm) {
        val count = state.toViewSelectedAids.size
        ConfirmDialog(
            title = "删除所选的 $count 个视频",
            message = "将从稍后再看中移除这 $count 个视频，此操作不可撤销。",
            confirmText = "删除",
            busy = state.toViewBusy,
            onConfirm = {
                showDeleteConfirm = false
                viewModel.deleteSelectedToView()
            },
            onDismiss = { showDeleteConfirm = false },
        )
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
 * 稍后再看卡片：多选态下点击切换勾选、封面叠勾选蒙层并禁用快捷动作；普通态点击起播。
 */
@Composable
private fun ToViewCard(
    item: ToViewItem,
    focusKey: String,
    selectionMode: Boolean,
    selected: Boolean,
    focusSaver: FocusSaver,
    viewModel: PersonalViewModel,
    navController: NavController,
) {
    val cardData =
        remember(item) { VideoCardData.fromToViewItem(item) }
    val selectionOverlay: (@Composable BoxScope.() -> Unit)? =
        if (selectionMode) {
            { SelectionCoverOverlay(selected = selected, shape = SmallVideoCardCoverShape) }
        } else {
            null
        }
    SmallVideoCard(
        modifier = Modifier.focusSaverItem(focusSaver, focusKey),
        data = cardData,
        onClick = {
            if (selectionMode) {
                viewModel.toggleToViewSelected(item.oid)
            } else {
                navController.navigateFromVideoCard(cardData)
            }
        },
        onGoToDetailPage =
            if (selectionMode) {
                null
            } else {
                { navController.navigateFromVideoCard(cardData, forceDetail = true) }
            },
        onRemoveWatchLater =
            if (selectionMode) {
                null
            } else {
                { viewModel.delToView(aid = item.oid) }
            },
        onGoToUpPage =
            if (selectionMode) {
                null
            } else {
                item.mid?.let { mid ->
                    { navController.navigate(UserSpaceRoute(mid = mid, name = item.author)) }
                }
            },
        // 多选蒙层只叠在封面上：标题保持可读，便于边看边挑
        coverOverlay = selectionOverlay,
    )
}

/**
 * 分组标题 + 条数（条数用次要色弱化）。
 */
@Composable
private fun SectionTitle(
    title: String,
    count: Int,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.alignByBaseline(),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "($count)",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.alignByBaseline(),
        )
    }
}
