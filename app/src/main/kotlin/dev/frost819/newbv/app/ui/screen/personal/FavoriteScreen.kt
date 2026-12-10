package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import dev.frost819.newbv.app.entity.personal.FavoriteSortOrder
import dev.frost819.newbv.app.ui.component.ActionChip
import dev.frost819.newbv.app.ui.component.EmptyTip
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.InfiniteScrollEffect
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.SortChipRow
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.videoCardGridCells
import dev.frost819.newbv.app.ui.component.videoGridHSpacing
import dev.frost819.newbv.app.ui.component.videoGridVSpacing
import dev.frost819.newbv.app.ui.component.dialog.ActionListDialog
import dev.frost819.newbv.app.ui.component.dialog.ConfirmDialog
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCard
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.util.formatHourMinSec
import dev.frost819.newbv.app.util.toWanString
import dev.frost819.newbv.app.viewmodel.common.CollectWatchLaterEffects
import dev.frost819.newbv.app.viewmodel.common.WatchLaterViewModel
import dev.frost819.newbv.app.viewmodel.personal.FavoriteFolderDialogState
import dev.frost819.newbv.app.viewmodel.personal.PersonalViewModel
import dev.frost819.newbv.core.focus.ControlFocusDefaults
import dev.frost819.newbv.core.focus.outerFocusBorder
import dev.frost819.newbv.core.focus.touchClickable

/**
 * 收藏页面。
 *
 * 顶部收藏夹 Tab 栏 + 下方 4 列视频网格。
 * 切换收藏夹时自动加载该夹视频列表，无限滚动加载更多。
 *
 * @param viewModel 个人页 ViewModel。
 * @param navController 导航控制器。
 * @param focusSaver 焦点恢复器（由 MainScreen 共享传入）。
 */
@Composable
fun FavoriteScreen(
    modifier: Modifier = Modifier,
    viewModel: PersonalViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    val watchLaterViewModel: WatchLaterViewModel = hiltViewModel()
    var showManageMenu by remember { mutableStateOf(false) }
    var pendingDeleteFolder by remember { mutableStateOf<dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata?>(null) }
    val currentFolder =
        remember(state.favoriteFolders, state.currentFolderId) {
            state.favoriteFolders.firstOrNull { it.id == state.currentFolderId }
        }

    CollectWatchLaterEffects(watchLaterViewModel)

    if (state.favoriteFolders.isEmpty() && !state.favoriteLoading && !state.favoriteError) {
        EmptyTip(text = "没有收藏夹", modifier = modifier)
        return
    }

    InfiniteScrollEffect(
        state = gridState,
        itemCount = { state.favoriteItems.size },
        onLoadMore = {
            if (state.currentFolderId != -1L) {
                viewModel.loadFavoriteItems(state.currentFolderId)
            }
        },
    )

    Column(modifier = modifier.fillMaxSize()) {
        if (state.favoriteFolders.isNotEmpty()) {
            androidx.compose.foundation.lazy.LazyRow(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding =
                    androidx.compose.foundation.layout
                        .PaddingValues(8.dp),
            ) {
                items(state.favoriteFolders.size) { index ->
                    val folder = state.favoriteFolders[index]
                    androidx.tv.material3.Surface(
                        onClick = {
                            viewModel.loadFavoriteItems(folder.id, forceRefresh = true)
                        },
                        modifier =
                            Modifier.touchClickable(onClick = {
                                viewModel.loadFavoriteItems(folder.id, forceRefresh = true)
                            }),
                        shape =
                            androidx.tv.material3.ClickableSurfaceDefaults.shape(
                                shape =
                                    androidx.compose.foundation.shape
                                        .RoundedCornerShape(50),
                            ),
                        border =
                            androidx.tv.material3.ClickableSurfaceDefaults.border(
                                focusedBorder = outerFocusBorder(50.dp),
                            ),
                        scale =
                            androidx.tv.material3.ClickableSurfaceDefaults.scale(
                                focusedScale = 1f,
                            ),
                        colors =
                            ControlFocusDefaults.surfaceColors(
                                containerColor =
                                    if (state.currentFolderId == folder.id) {
                                        androidx.tv.material3.MaterialTheme.colorScheme.primary
                                    } else {
                                        androidx.tv.material3.MaterialTheme.colorScheme.surface
                                    },
                                contentColor =
                                    if (state.currentFolderId == folder.id) {
                                        androidx.tv.material3.MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        androidx.tv.material3.MaterialTheme.colorScheme.onSurface
                                    },
                            ),
                    ) {
                        androidx.tv.material3.Text(
                            text = "${folder.title} (${folder.mediaCount})",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = androidx.tv.material3.MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                item {
                    ActionChip(
                        text = "＋ 新建",
                        onClick = { viewModel.showCreateFavoriteFolderDialog() },
                    )
                }
                item {
                    ActionChip(
                        text = "管理",
                        onClick = { showManageMenu = true },
                        enabled = currentFolder != null,
                    )
                }
            }

            // 服务端数据驱动排序：B 站按全量收藏内容排序后分页，切换即重载当前收藏夹
            SortChipRow(
                options =
                    FavoriteSortOrder.entries.map { it to it.label },
                selected = state.favoriteSortOrder,
                onSelect = { viewModel.selectFavoriteSortOrder(it) },
                focusSaver = focusSaver,
                keyPrefix = "favorite_sort",
            )
        }

        TvLazyVerticalGrid(
            state = gridState,
            columns = videoCardGridCells(),
            contentPadding = PaddingValues(24.dp),
            horizontalArrangement = Arrangement.spacedBy(videoGridHSpacing()),
            verticalArrangement = Arrangement.spacedBy(videoGridVSpacing()),
        ) {
            itemsIndexed(
                items = state.favoriteItems,
                key = { _, item -> item.id },
            ) { index, item ->
                val cardData =
                    remember(item) {
                        VideoCardData(
                            avid = item.id,
                            title = item.title,
                            cover = item.cover,
                            playString = item.play.toWanString(),
                            danmakuString = item.danmaku.toWanString(),
                            timeString = (item.duration * 1000L).formatHourMinSec(),
                            upName = item.upper.name,
                            upMid = item.upper.mid,
                        )
                    }
                SmallVideoCard(
                    modifier = Modifier.focusSaverItem(focusSaver, "favorite_$index"),
                    data = cardData,
                    onClick = {
                        navController.navigateFromVideoCard(cardData)
                    },
                    onGoToDetailPage = {
                        navController.navigateFromVideoCard(cardData, forceDetail = true)
                    },
                    onGoToUpPage = {
                        navController.navigate(UserSpaceRoute(mid = item.upper.mid, name = item.upper.name))
                    },
                    onAddWatchLater = { watchLaterViewModel.addToView(aid = item.id) },
                )
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                ListFooterTip(
                    isLoading = state.favoriteLoading,
                    isError = state.favoriteError,
                    hasMore = state.favoriteHasMore,
                    itemsIsEmpty = state.favoriteItems.isEmpty(),
                    onRetry = viewModel::refreshFavorite,
                )
            }
        }
    }

    // 管理当前收藏夹（编辑 / 置顶 / 清理失效 / 删除）
    if (showManageMenu && currentFolder != null) {
        ActionListDialog(
            title = "管理「${currentFolder.title}」",
            actions =
                buildList {
                    add("编辑标题 / 简介 / 可见范围" to { viewModel.showEditFavoriteFolderDialog(currentFolder) })
                    add("置顶" to { viewModel.topFavoriteFolder(currentFolder) })
                    add("清理失效内容" to { viewModel.cleanFavoriteFolderInvalid(currentFolder) })
                    if (!currentFolder.isDefault) {
                        add(
                            "删除收藏夹" to {
                                pendingDeleteFolder = currentFolder
                            },
                        )
                    }
                },
            onDismiss = { showManageMenu = false },
        )
    }

    // 删除收藏夹二次确认
    pendingDeleteFolder?.let { folder ->
        ConfirmDialog(
            title = "删除收藏夹",
            message = "删除「${folder.title}」后，其中收藏的视频不会被删除。此操作不可撤销。",
            confirmText = "删除",
            busy = state.favoriteFolderBusy,
            onConfirm = {
                viewModel.deleteFavoriteFolder(folder)
                pendingDeleteFolder = null
            },
            onDismiss = { pendingDeleteFolder = null },
        )
    }

    // 新建 / 编辑收藏夹弹窗
    state.favoriteFolderDialog?.let { dialog ->
        FavoriteFolderDialog(
            folder =
                when (dialog) {
                    FavoriteFolderDialogState.Create -> null
                    is FavoriteFolderDialogState.Edit -> dialog.folder
                },
            error = state.favoriteFolderError,
            busy = state.favoriteFolderBusy || (dialog as? FavoriteFolderDialogState.Edit)?.loadingInfo == true,
            onConfirm = { title, intro, isPrivate ->
                viewModel.confirmFavoriteFolderDialog(title, intro, isPrivate)
            },
            onDismiss = viewModel::dismissFavoriteFolderDialog,
        )
    }
}
