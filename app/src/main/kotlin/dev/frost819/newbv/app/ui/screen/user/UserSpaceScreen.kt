package dev.frost819.newbv.app.ui.screen.user

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.FilterChip
import androidx.tv.material3.FilterChipDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.SortChipRow
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.UpActionButton
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.component.videoCardGridCells
import dev.frost819.newbv.app.ui.component.videoGridHSpacing
import dev.frost819.newbv.app.ui.component.videoGridVSpacing
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCard
import dev.frost819.newbv.app.ui.component.videocard.UpCollectionCardData
import dev.frost819.newbv.app.ui.component.videocard.UpCollectionCard
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.UserCollectionKind
import dev.frost819.newbv.app.ui.navigation.UserCollectionRoute
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.util.ToastUtils
import dev.frost819.newbv.app.util.formatHourMinSec
import dev.frost819.newbv.app.util.toWanString
import dev.frost819.newbv.app.viewmodel.common.CollectWatchLaterEffects
import dev.frost819.newbv.app.viewmodel.common.WatchLaterViewModel
import dev.frost819.newbv.app.viewmodel.user.UserSpaceSection
import dev.frost819.newbv.app.viewmodel.user.UserSpaceUiEffect
import dev.frost819.newbv.app.viewmodel.user.UserSpaceUiState
import dev.frost819.newbv.app.viewmodel.user.UserSpaceViewModel
import dev.frost819.newbv.biliapi.entity.user.SpaceVideoOrder
import dev.frost819.newbv.biliapi.entity.user.UserFavFolder
import dev.frost819.newbv.core.focus.ControlFocusDefaults
import dev.frost819.newbv.core.focus.touchClickable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * 用户空间页。
 *
 * 展示用户信息（头像、昵称、关注按钮）、内容栏目行（投稿/合集/系列，投稿下含排序行）
 * 和对应内容网格。用户名和头像由路由参数传入，不单独调用 API 获取（与原版 BV 行为一致）。
 */
fun NavGraphBuilder.userSpaceScreen(navController: NavController) {
    composable<UserSpaceRoute> { backStackEntry ->
        val route = backStackEntry.toRoute<UserSpaceRoute>()
        val viewModel: UserSpaceViewModel = hiltViewModel()
        UserSpaceScreen(
            mid = route.mid,
            name = route.name ?: "",
            face = route.face,
            viewModel = viewModel,
            navController = navController,
        )
    }
}

@Composable
private fun UserSpaceScreen(
    mid: Long,
    name: String,
    face: String?,
    viewModel: UserSpaceViewModel,
    navController: NavController,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    val focusSaver = rememberFocusSaver()
    val watchLaterViewModel: WatchLaterViewModel = hiltViewModel()
    val context = LocalContext.current

    CollectWatchLaterEffects(watchLaterViewModel)

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is UserSpaceUiEffect.ShowToast -> ToastUtils.show(context, effect.message)
            }
        }
    }

    LaunchedEffect(mid) {
        viewModel.init(mid, name, face)
    }

    focusSaver.RestoreFocus()

    // 切换栏目/排序时回到网格顶部，避免停留在旧内容的滚动位置。
    // 仅当栏目/排序在本页生命周期内真正变化时才回顶：从详情页返回时本页重组、
    // effect 会重跑，此时栏目/排序未变，必须保留 gridState（rememberSaveable）
    // 恢复出的滚动位置——否则焦点恢复会对视口外的原卡片触发 bring-into-view
    // 动画滚动，表现为返回后列表从顶部自动滚回原焦点。
    var anchoredSection by remember { mutableStateOf(state.section) }
    var anchoredOrder by remember { mutableStateOf(state.order) }
    LaunchedEffect(gridState, state.section, state.order) {
        if (state.section != anchoredSection || state.order != anchoredOrder) {
            anchoredSection = state.section
            anchoredOrder = state.order
            gridState.scrollToItem(0)
        }
    }

    val displayedItemCount =
        when (state.section) {
            UserSpaceSection.Videos -> state.videos.size
            UserSpaceSection.Seasons, UserSpaceSection.Series -> state.collections.size
            UserSpaceSection.Fav -> state.favFolders.size
            UserSpaceSection.Dynamics -> state.dynamics.size
        }

    LaunchedEffect(gridState, displayedItemCount) {
        snapshotFlow {
            gridState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index
        }.distinctUntilChanged()
            .filter { index ->
                index != null && index >= displayedItemCount - 20
            }.collect {
                viewModel.loadMore(mid)
            }
    }

    TvLazyVerticalGrid(
        state = gridState,
        columns = videoCardGridCells(),
        contentPadding = PaddingValues(24.dp),
        horizontalArrangement = Arrangement.spacedBy(videoGridHSpacing()),
        verticalArrangement = Arrangement.spacedBy(videoGridVSpacing()),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            UserSpaceHeader(
                state = state,
                focusSaver = focusSaver,
                onToggleFollow = { viewModel.toggleFollow() },
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            UserSpaceSectionRow(
                selectedSection = state.section,
                focusSaver = focusSaver,
                onSelectSection = { viewModel.selectSection(mid, it) },
            )
        }

        // 排序行仅投稿栏目显示（合集/系列没有排序维度）
        if (state.section == UserSpaceSection.Videos) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                UserSpaceSortRow(
                    selectedOrder = state.order,
                    focusSaver = focusSaver,
                    onSelectOrder = { viewModel.selectOrder(mid, it) },
                )
            }
        }

        when (state.section) {
            UserSpaceSection.Seasons, UserSpaceSection.Series -> {
                itemsIndexed(
                    items = state.collections,
                    // season_id 与 series_id 是两套 ID 空间，加前缀防 key 冲突
                    key = { _, collection ->
                        if (collection.isSeason) "season_${collection.id}" else "series_${collection.id}"
                    },
                ) { index, collection ->
                    val kind =
                        if (collection.isSeason) UserCollectionKind.Season else UserCollectionKind.Series
                    UpCollectionCard(
                        data =
                            UpCollectionCardData(
                                title = collection.title,
                                subTitle = "共${collection.total}个视频",
                                cover = collection.cover,
                                badge = if (collection.isSeason) "合集" else "系列",
                            ),
                        onClick = {
                            navController.navigate(
                                UserCollectionRoute(
                                    mid = mid,
                                    collectionId = collection.id,
                                    kind = kind,
                                    title = collection.title,
                                    cover = collection.cover,
                                ),
                            )
                        },
                        modifier = Modifier.focusSaverItem(focusSaver, "user_space_collection_$index"),
                    )
                }
                if (!state.loading && !state.error && state.collections.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 96.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (state.section == UserSpaceSection.Seasons) "TA还没有合集" else "TA还没有系列",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            UserSpaceSection.Fav -> {
                itemsIndexed(
                    items = state.favFolders,
                    key = { _, folder -> "fav_${folder.id}" },
                ) { index, folder ->
                    UpCollectionCard(
                        data =
                            UpCollectionCardData(
                                title = folder.title,
                                subTitle = "共${folder.mediaCount}个内容",
                                cover = folder.cover,
                                badge = "收藏",
                            ),
                        onClick = {
                            navController.navigate(
                                UserCollectionRoute(
                                    mid = mid,
                                    collectionId = folder.id,
                                    kind = UserCollectionKind.Fav,
                                    title = folder.title,
                                    cover = folder.cover,
                                ),
                            )
                        },
                        modifier = Modifier.focusSaverItem(focusSaver, "user_space_fav_$index"),
                    )
                }
                if (!state.loading && !state.error && state.favFolders.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 96.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "TA还没有公开收藏夹",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            UserSpaceSection.Dynamics -> {
                itemsIndexed(
                    items = state.dynamics,
                    key = { _, video -> "dyn_${video.aid}" },
                ) { index, video ->
                    val cardData = remember(video) { VideoCardData.fromDynamicVideo(video) }
                    SmallVideoCard(
                        modifier = Modifier.focusSaverItem(focusSaver, "user_space_dyn_$index"),
                        data = cardData,
                        onClick = { navController.navigateFromVideoCard(cardData) },
                        onGoToDetailPage = {
                            navController.navigateFromVideoCard(cardData, forceDetail = true)
                        },
                    )
                }
                if (!state.loading && !state.error && state.dynamics.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 96.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "TA还没有发布过视频动态",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            UserSpaceSection.Videos -> {
            itemsIndexed(
                items = state.videos,
                key = { _, item -> item.aid },
            ) { index, video ->
                val cardData =
                    remember(video) {
                        val durationMs = video.duration * 1000L
                        val progressRatio =
                            if (video.playbackPosition > 0) {
                                video.playbackPosition / 100f
                            } else {
                                null
                            }
                        VideoCardData(
                            avid = video.aid,
                            bvid = video.bvid,
                            title = video.title,
                            cover = video.cover,
                            playString = video.play.takeIf { it != -1 }.toWanString(),
                            danmakuString = video.danmaku.takeIf { it != -1 }.toWanString(),
                            timeString = durationMs.formatHourMinSec(),
                            upName = video.author,
                            upMid = mid,
                            pubTime = video.pubTime,
                            progress = progressRatio,
                        )
                    }
                SmallVideoCard(
                    modifier = Modifier.focusSaverItem(focusSaver, "user_space_$index"),
                    data = cardData,
                    onClick = { navController.navigateFromVideoCard(cardData) },
                    onGoToDetailPage = {
                        navController.navigateFromVideoCard(cardData, forceDetail = true)
                    },
                    onGoToUpPage = {},
                    onAddWatchLater = { watchLaterViewModel.addToView(aid = video.aid) },
                )
            }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            ListFooterTip(
                isLoading = state.loading,
                isError = state.error,
                hasMore = state.hasMore,
                itemsIsEmpty = displayedItemCount == 0,
                onRetry = { viewModel.refresh(mid) },
            )
        }
    }
}

/**
 * 内容栏目行：投稿 / 合集 / 系列。
 *
 * 排序维度收纳在「投稿」栏目下（见 [UserSpaceSortRow]），与 B 站空间
 * 「投稿 → 排序」「合集和列表」的信息层级一致。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun UserSpaceSectionRow(
    selectedSection: UserSpaceSection,
    focusSaver: FocusSaver,
    onSelectSection: (UserSpaceSection) -> Unit,
) {
    LazyRow(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .padding(bottom = 8.dp)
                .focusRestorer(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
    ) {
        items(UserSpaceSection.entries.size, key = { index -> index }) { index ->
            val section = UserSpaceSection.entries[index]
            FilterChip(
                selected = section == selectedSection,
                onClick = { onSelectSection(section) },
                modifier =
                    Modifier
                        .touchClickable(onClick = { onSelectSection(section) })
                        .focusSaverItem(focusSaver, "user_space_section_$index"),
                shape = FilterChipDefaults.shape(shape = ControlFocusDefaults.shape),
                scale = FilterChipDefaults.scale(focusedScale = 1f),
                colors = ControlFocusDefaults.filterColors(),
                border = ControlFocusDefaults.filterBorder(),
            ) {
                Text(
                    text = section.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color =
                        if (section == selectedSection) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                )
            }
        }
    }
}

/**
 * 投稿排序行：最新发布 / 最多播放 / 最多收藏（仅投稿栏目显示）。
 *
 * 复用共用排序筛选行；行首「排序」维度标签标明这一行从属于上方选中的「投稿」。
 */
@Composable
private fun UserSpaceSortRow(
    selectedOrder: SpaceVideoOrder,
    focusSaver: FocusSaver,
    onSelectOrder: (SpaceVideoOrder) -> Unit,
) {
    val orders =
        remember {
            listOf(
                SpaceVideoOrder.PubDate to "最新发布",
                SpaceVideoOrder.Click to "最多播放",
                SpaceVideoOrder.Stow to "最多收藏",
            )
        }
    SortChipRow(
        options = orders,
        selected = selectedOrder,
        onSelect = onSelectOrder,
        focusSaver = focusSaver,
        keyPrefix = "user_space_sort",
    )
}

@Composable
private fun UserSpaceHeader(
    state: UserSpaceUiState,
    focusSaver: FocusSaver,
    onToggleFollow: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.face.isNotEmpty()) {
            AsyncImage(
                model = state.face,
                contentDescription = state.name,
                modifier =
                    Modifier
                        .size(80.dp)
                        .clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
            Spacer(modifier = Modifier.width(16.dp))
        }

        // fill = false 让名称列只占内容宽度，关注按钮紧跟名称右侧，而不是被顶到屏幕最右
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = state.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // UP 主公开数据行：粉丝 / 获赞 / 投稿（查询失败时不显示）
            state.stats?.let { stats ->
                Text(
                    text =
                        buildString {
                            append("粉丝 ")
                            append(stats.follower.toWanString())
                            append(" · 获赞 ")
                            append(stats.likeNum.toWanString())
                            append(" · 投稿 ")
                            append(stats.archiveCount)
                        },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.width(16.dp))

        UpActionButton(
            text = if (state.isFollowing) "已关注" else "关注",
            icon = if (state.isFollowing) Icons.Rounded.PersonAdd else Icons.Outlined.PersonAdd,
            highlighted = state.isFollowing,
            onClick = onToggleFollow,
            modifier = Modifier.focusSaverItem(focusSaver, "follow"),
        )
    }
}
