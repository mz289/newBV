package dev.frost819.newbv.app.ui.screen.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import dev.frost819.newbv.app.ui.component.EmptyTip
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.InfiniteScrollEffect
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.LocalContentSettled
import dev.frost819.newbv.app.ui.component.LocalPageActive
import dev.frost819.newbv.app.ui.component.SKELETON_FIRST_SCREEN_COUNT
import dev.frost819.newbv.app.ui.component.SelectionCoverOverlay
import dev.frost819.newbv.app.ui.component.SkeletonVideoCard
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.videoCardGridCells
import dev.frost819.newbv.app.ui.component.videoGridHSpacing
import dev.frost819.newbv.app.ui.component.videoGridVSpacing
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCard
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCardCoverShape
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.viewmodel.common.CollectWatchLaterEffects
import dev.frost819.newbv.app.viewmodel.common.WatchLaterViewModel

/** 首行插槽的网格项 key（普通行 / 吸顶行共用，切换吸顶时保持同一身份）。 */
private const val GRID_HEADER_KEY = "grid_header"

/**
 * 首页视频流网格（推荐 / 热门 / 动态共用）。
 *
 * 自适应列宽网格 + 骨架屏首屏 + 无限滚动（距底部 20 条预加载）+ 底部加载提示，
 * 卡片支持稍后再看与 UP 主页跳转。
 *
 * @param keyPrefix 焦点保存 key 前缀（各 Tab 不同，避免恢复串位）。
 * @param toCardData 条目到卡片数据的纯映射。
 * @param emptyText 列表为空且不在加载/出错时的全屏空态文案；null 走底部提示的默认空态。
 * @param selectionMode 多选模式：卡片点击切换选中、动作菜单禁用，封面叠勾选蒙层。
 * @param selectedKeys 已选条目 key 集合（仅在 [selectionMode] 下生效）。
 * @param itemKey 条目 → 选中 key（aid/oid 或业务复合 key）。
 * @param onToggleSelect 多选模式下点击卡片回调。
 * @param header 网格首个全宽行插槽（批量操作栏等），仅在列表非空时渲染。
 * @param pinnedHeader 首行插槽是否吸顶（多选态下操作栏常驻可见、随内容滚动不丢失）。
 */
@Composable
fun <T> VideoFeedGrid(
    items: List<T>,
    isLoading: Boolean,
    isError: Boolean,
    hasMore: Boolean,
    keyPrefix: String,
    toCardData: (T) -> VideoCardData,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    navController: NavController,
    focusSaver: FocusSaver,
    emptyText: String? = null,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selectedKeys: Set<String> = emptySet(),
    itemKey: (T) -> String = { "" },
    onToggleSelect: (T) -> Unit = {},
    header: (@Composable () -> Unit)? = null,
    pinnedHeader: Boolean = false,
) {
    if (emptyText != null && items.isEmpty() && !isLoading && !isError) {
        EmptyTip(text = emptyText, modifier = modifier)
        return
    }

    val gridState = rememberLazyGridState()
    val watchLaterViewModel: WatchLaterViewModel = hiltViewModel()

    CollectWatchLaterEffects(watchLaterViewModel)

    // 内容稳态上报：加载完成/失败/空态即不再产生新可聚焦元素；骨架屏与重载中为非稳态。
    // 仅激活页写入（备用槽页不覆盖激活页的声明），供屏幕顶层焦点恢复的稳态等待读取。
    val pageActive = LocalPageActive.current
    val contentSettled = LocalContentSettled.current
    LaunchedEffect(pageActive, isLoading, isError, items.isEmpty()) {
        if (pageActive) contentSettled.value = !isLoading
    }

    val currentItems by rememberUpdatedState(items)
    InfiniteScrollEffect(
        state = gridState,
        itemCount = { currentItems.size },
        onLoadMore = onLoadMore,
    )

    TvLazyVerticalGrid(
        modifier = modifier,
        state = gridState,
        columns = videoCardGridCells(),
        contentPadding = PaddingValues(24.dp),
        horizontalArrangement = Arrangement.spacedBy(videoGridHSpacing()),
        verticalArrangement = Arrangement.spacedBy(videoGridVSpacing()),
    ) {
        if (items.isEmpty() && isLoading) {
            // 首屏加载中：同构骨架屏占位（P0-4）
            items(SKELETON_FIRST_SCREEN_COUNT) { SkeletonVideoCard() }
        }

        if (header != null && items.isNotEmpty()) {
            if (pinnedHeader) {
                // key 按吸顶状态区分：item 与 stickyHeader 之间切换时强制重建该项，
                // 不依赖同 key 变换项类型时内部吸顶索引的刷新时机
                stickyHeader(key = "${GRID_HEADER_KEY}_sticky") { header() }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }, key = GRID_HEADER_KEY) { header() }
            }
        }

        itemsIndexed(
            items = items,
            key = { index, _ -> index },
        ) { index, item ->
            val cardData =
                remember(item) { toCardData(item) }
            val selected = selectionMode && itemKey(item) in selectedKeys
            val selectionOverlay: (@Composable BoxScope.() -> Unit)? =
                if (selectionMode) {
                    { SelectionCoverOverlay(selected = selected, shape = SmallVideoCardCoverShape) }
                } else {
                    null
                }
            SmallVideoCard(
                modifier = Modifier.focusSaverItem(focusSaver, "${keyPrefix}_$index"),
                data = cardData,
                onClick = {
                    if (selectionMode) {
                        onToggleSelect(item)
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
                onGoToUpPage =
                    if (selectionMode) {
                        null
                    } else {
                        cardData.upMid?.let { mid ->
                            { navController.navigate(UserSpaceRoute(mid = mid, name = cardData.upName)) }
                        }
                    },
                onAddWatchLater =
                    if (selectionMode) {
                        null
                    } else {
                        { watchLaterViewModel.addToView(aid = cardData.avid) }
                    },
                // 多选蒙层只叠在封面上：标题保持可读，便于边看边挑
                coverOverlay = selectionOverlay,
            )
        }

        if (items.isNotEmpty() || !isLoading) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                ListFooterTip(
                    isLoading = isLoading,
                    isError = isError,
                    hasMore = hasMore,
                    itemsIsEmpty = items.isEmpty(),
                    onRetry = onRetry,
                )
            }
        }
    }
}
