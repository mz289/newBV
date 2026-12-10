package dev.frost819.newbv.app.ui.component.videocard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.R
import dev.frost819.newbv.core.focus.ControlFocusDefaults
import dev.frost819.newbv.core.focus.focusShakeTarget
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.interaction.InputMethod
import dev.frost819.newbv.core.interaction.currentInputMethod
import dev.frost819.newbv.core.theme.LocalFocusOutlineColor

/** 封面圆角（P1-2）：小圆角让封面成为主角，避免大圆角的"贴纸感"；封面叠层（多选蒙层等）须按同一形状裁切。 */
internal val SmallVideoCardCoverShape: Shape = RoundedCornerShape(8.dp)

/** 封面圆角（[SmallVideoCardCoverShape]）的文件内简称。 */
private val coverShape: Shape get() = SmallVideoCardCoverShape

/**
 * 小型视频卡片。
 *
 * 展示视频封面、播放数/弹幕数/时长、标题、UP 主名、发布时间。
 * 支持长按显示快捷操作（稍后再看/详情/UP 页）。
 *
 * 长按行为（与原版 BV 一致）：
 * - 长按后 [showActions] 切为 true，封面替换为操作按钮行
 * - 自动将焦点移至第一个操作按钮
 * - D-Pad center 释放不会误触发按钮点击（[releaseLongPress] 守卫）
 * - 失焦或返回键自动关闭操作面板
 *
 * 焦点样式与全应用一致：不缩放，聚焦时描边包住整卡（封面 + 标题信息），
 * 避免封面外扩压住标题。
 *
 * @param data 卡片数据。
 * @param onClick 点击卡片回调。
 * @param onAddWatchLater 稍后再看回调（null 时不显示按钮）。
 * @param onGoToDetailPage 详情页回调（null 时不显示按钮）。
 * @param onGoToUpPage UP 主页回调（null 时不显示按钮）。
 * @param onRemoveWatchLater 移除稍后再看回调（null 时不显示按钮）。
 * @param coverOverlay 封面叠层插槽（如多选蒙层）：绘制在封面内容之上、与封面同尺寸同圆角，
 *   不遮挡标题区；null 不绘制。
 */
@Composable
fun SmallVideoCard(
    modifier: Modifier = Modifier,
    data: VideoCardData,
    onClick: () -> Unit,
    onAddWatchLater: (() -> Unit)? = null,
    onGoToDetailPage: (() -> Unit)? = null,
    onGoToUpPage: (() -> Unit)? = null,
    onRemoveWatchLater: (() -> Unit)? = null,
    coverOverlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    var showActions by remember { mutableStateOf(false) }
    var releaseLongPress by remember { mutableStateOf(false) }
    val firstButtonRequester = remember { FocusRequester() }
    val isTouchMode = currentInputMethod() == InputMethod.Touch

    val hasAnyAction =
        onAddWatchLater != null ||
            onGoToDetailPage != null ||
            onGoToUpPage != null ||
            onRemoveWatchLater != null

    BackHandler(enabled = showActions) {
        showActions = false
    }

    LaunchedEffect(showActions) {
        if (showActions && hasAnyAction) {
            firstButtonRequester.requestFocus()
        } else if (!showActions) {
            releaseLongPress = false
        }
    }

    Card(
        onClick = { if (!showActions) onClick() },
        onLongClick = {
            if (hasAnyAction) showActions = true
        },
        modifier =
            modifier
                .focusShakeTarget()
                // 卡片内容（封面+文字）整体内缩：视觉间距由网格间距 + 该边距共同构成；
                // 描边随 Card 边界内缩仍贴合内容，文字区另有水平微内缩避免顶到描边
                .padding(horizontal = 6.dp, vertical = 6.dp)
                .fillMaxWidth()
                .touchClickable(
                    onClick = { if (!showActions) onClick() },
                    onLongClick = { if (hasAnyAction) showActions = true },
                ).onFocusChanged { focusState ->
                    if (!focusState.hasFocus) showActions = false
                },
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f),
        colors =
            CardDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                pressedContainerColor = Color.Transparent,
            ),
        shape = CardDefaults.shape(coverShape),
        border =
            CardDefaults.border(
                focusedBorder =
                    Border(
                        border = androidx.compose.foundation.BorderStroke(3.dp, LocalFocusOutlineColor.current),
                        shape = coverShape,
                    ),
            ),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.6f),
        ) {
            if (showActions) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    onRemoveWatchLater?.let { action ->
                        IconButton(
                            onClick = {
                                if (!isTouchMode && !releaseLongPress) {
                                    releaseLongPress = true
                                    return@IconButton
                                }
                                action()
                            },
                            modifier =
                                Modifier
                                    .focusRequester(firstButtonRequester)
                                    .touchClickable(onClick = {
                                        if (!isTouchMode && !releaseLongPress) {
                                            releaseLongPress = true
                                        } else {
                                            action()
                                        }
                                    }),
                            shape = IconButtonDefaults.shape(shape = ControlFocusDefaults.shape),
                            scale = IconButtonDefaults.scale(focusedScale = 1f),
                            colors =
                                ControlFocusDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            border = ControlFocusDefaults.buttonBorder(),
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.remove_from_list),
                                contentDescription = "移除稍后再看",
                            )
                        }
                    }

                    onAddWatchLater?.let { action ->
                        val addIsFirst = onRemoveWatchLater == null
                        IconButton(
                            onClick = {
                                if (!isTouchMode && addIsFirst && !releaseLongPress) {
                                    releaseLongPress = true
                                    return@IconButton
                                }
                                action()
                            },
                            modifier =
                                if (addIsFirst) {
                                    Modifier
                                        .focusRequester(firstButtonRequester)
                                        .touchClickable(onClick = {
                                            if (!isTouchMode && addIsFirst && !releaseLongPress) {
                                                releaseLongPress = true
                                            } else {
                                                action()
                                            }
                                        })
                                } else {
                                    Modifier.touchClickable(onClick = {
                                        if (!isTouchMode && addIsFirst && !releaseLongPress) {
                                            releaseLongPress = true
                                        } else {
                                            action()
                                        }
                                    })
                                },
                            shape = IconButtonDefaults.shape(shape = ControlFocusDefaults.shape),
                            scale = IconButtonDefaults.scale(focusedScale = 1f),
                            colors =
                                ControlFocusDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            border = ControlFocusDefaults.buttonBorder(),
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.add_to_list),
                                contentDescription = "稍后再看",
                            )
                        }
                    }

                    onGoToDetailPage?.let { action ->
                        val detailIsFirst = onRemoveWatchLater == null && onAddWatchLater == null
                        IconButton(
                            onClick = {
                                if (!isTouchMode && detailIsFirst && !releaseLongPress) {
                                    releaseLongPress = true
                                    return@IconButton
                                }
                                action()
                            },
                            modifier =
                                if (detailIsFirst) {
                                    Modifier
                                        .focusRequester(firstButtonRequester)
                                        .touchClickable(onClick = {
                                            if (!isTouchMode && detailIsFirst && !releaseLongPress) {
                                                releaseLongPress = true
                                            } else {
                                                action()
                                            }
                                        })
                                } else {
                                    Modifier.touchClickable(onClick = {
                                        if (!isTouchMode && detailIsFirst && !releaseLongPress) {
                                            releaseLongPress = true
                                        } else {
                                            action()
                                        }
                                    })
                                },
                            shape = IconButtonDefaults.shape(shape = ControlFocusDefaults.shape),
                            scale = IconButtonDefaults.scale(focusedScale = 1f),
                            colors =
                                ControlFocusDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            border = ControlFocusDefaults.buttonBorder(),
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.info_24px),
                                contentDescription = "详情",
                            )
                        }
                    }

                    onGoToUpPage?.let { action ->
                        val upIsFirst =
                            onRemoveWatchLater == null &&
                                onAddWatchLater == null &&
                                onGoToDetailPage == null
                        IconButton(
                            onClick = {
                                if (!isTouchMode && upIsFirst && !releaseLongPress) {
                                    releaseLongPress = true
                                    return@IconButton
                                }
                                action()
                            },
                            modifier =
                                if (upIsFirst) {
                                    Modifier
                                        .focusRequester(firstButtonRequester)
                                        .touchClickable(onClick = {
                                            if (!isTouchMode && upIsFirst && !releaseLongPress) {
                                                releaseLongPress = true
                                            } else {
                                                action()
                                            }
                                        })
                                } else {
                                    Modifier.touchClickable(onClick = {
                                        if (!isTouchMode && upIsFirst && !releaseLongPress) {
                                            releaseLongPress = true
                                        } else {
                                            action()
                                        }
                                    })
                                },
                            shape = IconButtonDefaults.shape(shape = ControlFocusDefaults.shape),
                            scale = IconButtonDefaults.scale(focusedScale = 1f),
                            colors =
                                ControlFocusDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            border = ControlFocusDefaults.buttonBorder(),
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.contact_page_24px),
                                contentDescription = "UP主主页",
                            )
                        }
                    }
                }
            } else {
                CardCover(
                    cover = data.cover,
                    play = data.playString,
                    danmaku = data.danmakuString,
                    time = data.timeString,
                    progress = data.progress,
                    badge = data.badge,
                )
            }

            coverOverlay?.invoke(this)
        }

        CardInfo(
            modifier = Modifier.fillMaxWidth(),
            title = data.title,
            upName = data.upName,
            cooperation = data.cooperation,
            pubTime = data.pubTime,
        )
    }
}

/**
 * 卡片封面区域。
 *
 * 封面图片 + 底部渐变遮罩 + 播放数/弹幕数统计 + 右下角时长角标 + 右上角付费角标。
 */
@Composable
private fun CardCover(
    modifier: Modifier = Modifier,
    cover: String,
    play: String,
    danmaku: String,
    time: String,
    progress: Float? = null,
    badge: String? = null,
) {
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .clip(coverShape),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AsyncImage(
            modifier =
                Modifier
                    .fillMaxSize()
                    .clip(coverShape),
            model = cover,
            contentDescription = null,
            contentScale = ContentScale.Crop,
        )

        badge?.let {
            BadgeChip(
                text = it,
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
            )
        }

        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(
                        Brush.verticalGradient(
                            colors =
                                listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.5f),
                                ),
                        ),
                    ),
        )

        // 底部信息行：统计与时长徽标同一 Row、同一垂直居中与内边距，保证两者中线对齐
        Row(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (play.isNotBlank()) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_play_count),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    text = play,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                )
                Spacer(Modifier.width(8.dp))
            }
            if (danmaku.isNotBlank()) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_danmaku_count),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    text = danmaku,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.weight(1f))
            if (time.isNotBlank()) {
                // 时长用半透明黑底角标表达（P1-2）：与统计数字分层，不依赖渐变衬底
                Text(
                    text = time,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                    modifier =
                        Modifier
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        if (progress != null && progress > 0f) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.3f)),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(MaterialTheme.colorScheme.secondary),
                )
            }
        }
    }
}

/**
 * 卡片信息区域。
 *
 * 标题（2 行省略）+ UP 主名 + 发布时间。
 */
@Composable
private fun CardInfo(
    modifier: Modifier = Modifier,
    title: String,
    upName: String,
    cooperation: String,
    pubTime: String?,
) {
    val titleStyle = MaterialTheme.typography.titleSmall
    val labelStyle = MaterialTheme.typography.labelMedium
    Column(
        // 水平微内缩：文字不直接顶到焦点描边，也保持与封面左缘近似对齐
        modifier = modifier.padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        // 标题恒占两行高度（minLines）：单行标题下方留白，
        // 使 UP 名/时间行在不同卡片间保持水平对齐
        Text(
            text = title,
            style = titleStyle,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // UP 主名可为空（如追番卡片以时间槽位展示进度文案），为空时连同图标一起隐藏
            if (upName.isNotBlank()) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_up),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text =
                        buildAnnotatedString {
                            append(upName)
                            // 联合投稿标识（「等联合创作」）：弱化色缀在 UP 名后
                            if (cooperation.isNotBlank()) {
                                withStyle(
                                    SpanStyle(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    ),
                                ) {
                                    append(cooperation)
                                }
                            }
                        },
                    style = labelStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            Text(
                text = pubTime ?: "",
                style = labelStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// region Previews

@Preview(showBackground = true)
@Composable
private fun SmallVideoCardPreview() {
    dev.frost819.newbv.core.theme.BVTheme {
        SmallVideoCard(
            modifier = Modifier.width(380.dp),
            data =
                VideoCardData(
                    avid = 1L,
                    cid = 10L,
                    title = "这是一个测试视频标题，可能会很长很长很长很长很长",
                    cover = "",
                    upName = "测试UP主名称",
                    upMid = 100L,
                    playString = "12.3万",
                    danmakuString = "9999",
                    timeString = "10:42",
                    pubTime = "7月29日",
                ),
            onClick = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun CardCoverPreview() {
    dev.frost819.newbv.core.theme.BVTheme {
        Box(modifier = Modifier.width(380.dp)) {
            Box(modifier = Modifier.aspectRatio(1.6f)) {
                CardCover(
                    cover = "",
                    play = "12.3万",
                    danmaku = "9999",
                    time = "10:42",
                    progress = 0.6f,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CardInfoPreview() {
    dev.frost819.newbv.core.theme.BVTheme {
        Box(modifier = Modifier.width(380.dp)) {
            CardInfo(
                title = "这是一个测试视频标题，可能会很长很长很长很长很长",
                upName = "测试UP主名称",
                cooperation = "",
                pubTime = "7月29日",
            )
        }
    }
}

// endregion
