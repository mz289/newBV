package dev.frost819.newbv.app.ui.screen.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.EmptyTip
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.LocalContentSettled
import dev.frost819.newbv.app.ui.component.LocalPageActive
import dev.frost819.newbv.app.ui.component.SKELETON_FIRST_SCREEN_COUNT
import dev.frost819.newbv.app.ui.component.SkeletonVideoCard
import dev.frost819.newbv.app.ui.component.SortChipRow
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.videoCardGridCells
import dev.frost819.newbv.app.ui.component.videoGridHSpacing
import dev.frost819.newbv.app.ui.component.videoGridVSpacing
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCard
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.viewmodel.common.CollectWatchLaterEffects
import dev.frost819.newbv.app.viewmodel.common.WatchLaterViewModel
import dev.frost819.newbv.app.viewmodel.home.HomeViewModel
import dev.frost819.newbv.biliapi.entity.rank.RankRegion
import androidx.hilt.navigation.compose.hiltViewModel

/** 前三名名次配色（金/银/铜），其余使用主题强调色。 */
private val RankMedalColors =
    listOf(
        Color(0xFFFFB300),
        Color(0xFFB0BEC5),
        Color(0xFFBF8970),
    )

/**
 * 排行榜页面（首页「排行」Tab）。
 *
 * 顶部为分区筛选行（全站 + 各分区，行首带「分区」维度标签），下方 4 列视频网格，
 * 每张卡片左上角叠加名次角标（前三名金/银/铜）。榜单单次全量返回（最多 100 条），
 * 不分页，滚到底仅展示底部说明。
 *
 * @param viewModel 首页 ViewModel。
 * @param navController 导航控制器。
 * @param focusSaver 焦点恢复器（由 MainScreen 共享传入）。
 */
@Composable
fun RankingScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    val watchLaterViewModel: WatchLaterViewModel = hiltViewModel()

    CollectWatchLaterEffects(watchLaterViewModel)

    // 内容稳态上报：加载完成/失败/空态即不再产生新的可聚焦元素；仅激活页写入。
    val pageActive = LocalPageActive.current
    val contentSettled = LocalContentSettled.current
    LaunchedEffect(pageActive, state.rankLoading, state.rankError, state.rankItems.isEmpty()) {
        if (pageActive) contentSettled.value = !state.rankLoading
    }

    Column(modifier = modifier.fillMaxSize()) {
        SortChipRow(
            options = RankRegion.entries.map { it to it.label },
            selected = state.rankRegion,
            onSelect = { viewModel.selectRankRegion(it) },
            focusSaver = focusSaver,
            label = "分区",
            keyPrefix = "rank_region",
        )

        if (state.rankItems.isEmpty() && !state.rankLoading && !state.rankError) {
            EmptyTip(text = "暂无排行榜数据", modifier = modifier)
            return
        }

        TvLazyVerticalGrid(
            state = gridState,
            columns = videoCardGridCells(),
            contentPadding = PaddingValues(24.dp),
            horizontalArrangement = Arrangement.spacedBy(videoGridHSpacing()),
            verticalArrangement = Arrangement.spacedBy(videoGridVSpacing()),
        ) {
            if (state.rankItems.isEmpty() && state.rankLoading) {
                items(SKELETON_FIRST_SCREEN_COUNT) { SkeletonVideoCard() }
            }

            itemsIndexed(
                items = state.rankItems,
                key = { _, item -> item.item.aid },
            ) { index, item ->
                val cardData = remember(item) { VideoCardData.fromUgcItem(item.item) }
                Box {
                    SmallVideoCard(
                        modifier =
                            Modifier.focusSaverItem(
                                focusSaver,
                                "rank_${state.rankRegion.rid}_$index",
                            ),
                        data = cardData,
                        onClick = { navController.navigateFromVideoCard(cardData) },
                        onGoToDetailPage = {
                            navController.navigateFromVideoCard(cardData, forceDetail = true)
                        },
                        onGoToUpPage =
                            cardData.upMid?.let { mid ->
                                {
                                    navController.navigate(
                                        UserSpaceRoute(mid = mid, name = cardData.upName),
                                    )
                                }
                            },
                        onAddWatchLater = { watchLaterViewModel.addToView(aid = cardData.avid) },
                    )
                    RankBadge(rank = item.rank, modifier = Modifier.align(Alignment.TopStart))
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                ListFooterTip(
                    isLoading = state.rankLoading,
                    isError = state.rankError,
                    hasMore = false,
                    itemsIsEmpty = state.rankItems.isEmpty(),
                    onRetry = viewModel::refreshRanking,
                )
            }
        }
    }
}

/**
 * 名次角标。
 *
 * 叠在卡片左上角内侧：前三名用奖牌色且字号更大，其余用主题强调色的小号角标。
 *
 * @param rank 名次（从 1 开始）
 */
@Composable
private fun RankBadge(
    rank: Int,
    modifier: Modifier = Modifier,
) {
    val medal = RankMedalColors.getOrNull(rank - 1)
    val isTopTen = rank <= 10
    Text(
        modifier =
            modifier
                .padding(start = 10.dp, top = 10.dp)
                .background(
                    color = (medal ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.92f),
                    shape = RoundedCornerShape(topStart = 10.dp, bottomEnd = 10.dp),
                )
                .padding(horizontal = if (isTopTen) 10.dp else 7.dp, vertical = if (isTopTen) 2.dp else 1.dp),
        text = "$rank",
        color = Color.White,
        fontSize = if (isTopTen) 26.sp else 16.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
}
