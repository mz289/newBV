package dev.frost819.newbv.app.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.core.focus.ControlFocusDefaults
import dev.frost819.newbv.core.focus.outerFocusBorder
import dev.frost819.newbv.core.focus.touchClickable

/** 胶囊形状：圆角半径不小于高度的一半，整体成全圆胶囊。 */
private val PillShape = RoundedCornerShape(50)

/** 多选态工具栏面板圆角。 */
private val PanelShape = RoundedCornerShape(14.dp)

/** 批量管理工具栏行高：普通态与多选态等高，切换模式时网格不位移。 */
private val BatchToolbarHeight = 60.dp

/** 工具栏内按钮高度。 */
private val BatchButtonHeight = 36.dp

/**
 * 批量管理工具栏（列表页首行，普通态 / 多选态同格切换）。
 *
 * 普通态：左侧可选页面/分组标题，右侧「批量管理」入口；多选态：整行变为上下文操作栏——
 * 左侧「已选 N 项」实时计数，中部「全选」「清空全部」，右侧「完成」「删除所选」，
 * 破坏性主操作以强调色实心胶囊收在最右（与本应用弹窗「取消在左、确认在右」的次序一致）。
 *
 * 焦点约定（遥控器）：
 * - 在入口按钮上按确定进入多选时，焦点先交给正下方卡片再切换模式，进入即可开始勾选；
 * - 「完成」或返回键退出时，焦点若仍在工具栏内，同样先下移到正下方卡片再退出，
 *   列表滚动位置不变；焦点在卡片上按返回则原地退出；
 * - 返回键仅在多选态且当前页激活时被本组件接管（否则会落到「再按一次退出」）。
 *
 * @param selectionMode 是否处于多选模式。
 * @param selectedCount 已选数量。
 * @param allSelected 是否已全选（决定首项文案为「取消全选」）。
 * @param busy 是否有操作执行中（按钮置灰，退出暂不可用）。
 * @param onEnterSelectionMode 点击「批量管理」入口。
 * @param onSelectAll 全选 / 取消全选。
 * @param onClear 清空全部（由调用方弹二次确认）。
 * @param onDeleteSelected 删除所选（由调用方弹二次确认）。
 * @param onExitSelectionMode 退出多选模式。
 * @param title 普通态左侧标题（如首个分组标题），多选态下不显示。
 * @param backdropPadding 不透明衬底向左、上、右外扩的距离：取网格的 contentPadding，
 *   保证吸顶时滚到工具栏下方的卡片不会从四周露出。
 */
@Composable
fun BatchToolbar(
    selectionMode: Boolean,
    selectedCount: Int,
    allSelected: Boolean,
    busy: Boolean,
    onEnterSelectionMode: () -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onDeleteSelected: () -> Unit,
    onExitSelectionMode: () -> Unit,
    modifier: Modifier = Modifier,
    title: (@Composable () -> Unit)? = null,
    backdropPadding: PaddingValues = PaddingValues(start = 24.dp, top = 24.dp, end = 24.dp),
) {
    val focusManager = LocalFocusManager.current
    val pageActive = LocalPageActive.current
    var toolbarFocused by remember { mutableStateOf(false) }

    val enterSelection = {
        // 入口按钮随模式切换退场：先把焦点交给正下方卡片，避免焦点失去落点
        focusManager.moveFocus(FocusDirection.Down)
        onEnterSelectionMode()
    }

    val exitSelection = {
        if (!busy) {
            // 焦点仍在工具栏内时先下移到正下方卡片，退出后滚动位置与焦点落点都不变
            if (toolbarFocused) {
                focusManager.moveFocus(FocusDirection.Down)
            }
            onExitSelectionMode()
        }
    }

    // 多选态下返回键 = 退出多选（处理中仅吞掉返回，避免叠到「再按一次退出」）
    BackHandler(enabled = selectionMode && pageActive) { exitSelection() }

    val surfaceColor = MaterialTheme.colorScheme.surface
    AnimatedContent(
        targetState = selectionMode,
        modifier =
            modifier
                .fillMaxWidth()
                .height(BatchToolbarHeight)
                .onFocusChanged { toolbarFocused = it.hasFocus }
                .drawBehind {
                    val horizontal = backdropPadding.calculateLeftPadding(layoutDirection).toPx()
                    val top = backdropPadding.calculateTopPadding().toPx()
                    drawRect(
                        color = surfaceColor,
                        topLeft = Offset(-horizontal, -top),
                        size = Size(size.width + horizontal * 2, size.height + top),
                    )
                },
        transitionSpec = {
            (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 5 }) togetherWith
                (fadeOut(tween(120)) + slideOutVertically(tween(120)) { -it / 5 })
        },
        label = "batch-toolbar",
    ) { mode ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    // 退场中的旧内容不再可聚焦：方向键不会落到正在淡出的按钮上
                    .focusProperties { if (mode != selectionMode) canFocus = false },
        ) {
            if (mode) {
                SelectionBar(
                    selectedCount = selectedCount,
                    allSelected = allSelected,
                    busy = busy,
                    onSelectAll = onSelectAll,
                    onClear = onClear,
                    onDeleteSelected = onDeleteSelected,
                    onExit = exitSelection,
                )
            } else {
                IdleBar(title = title, onEnter = enterSelection)
            }
        }
    }
}

/**
 * 普通态：左标题 + 右侧「批量管理」入口。
 */
@Composable
private fun IdleBar(
    title: (@Composable () -> Unit)?,
    onEnter: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        title?.invoke()
        Spacer(modifier = Modifier.weight(1f))
        BatchEntryButton(onClick = onEnter)
    }
}

/**
 * 多选态上下文操作栏。
 */
@Composable
private fun SelectionBar(
    selectedCount: Int,
    allSelected: Boolean,
    busy: Boolean,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onDeleteSelected: () -> Unit,
    onExit: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier =
            Modifier
                .fillMaxSize()
                .clip(PanelShape)
                .background(scheme.surface)
                // 强调色薄染：整行一眼可辨「已进入多选」，与卡片的勾选强调色同源
                .background(scheme.primary.copy(alpha = 0.12f))
                .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .width(3.dp)
                    .height(22.dp)
                    .background(scheme.primary, RoundedCornerShape(2.dp)),
        )
        Spacer(modifier = Modifier.width(12.dp))
        SelectionCheckBadge(selected = true)
        Spacer(modifier = Modifier.width(10.dp))
        SelectedCount(selectedCount = selectedCount)
        Spacer(modifier = Modifier.width(16.dp))
        BatchActionButton(
            text = if (allSelected) "取消全选" else "全选",
            onClick = onSelectAll,
            // 定宽：文案在「全选 / 取消全选」间切换时右侧按钮不位移
            modifier = Modifier.widthIn(min = 112.dp),
            icon = if (allSelected) Icons.Filled.Check else null,
            containerColor = if (allSelected) scheme.primary.copy(alpha = 0.18f) else scheme.surface,
            contentColor = if (allSelected) scheme.primary else scheme.onSurface,
            outline = if (allSelected) BorderStroke(1.5.dp, scheme.primary) else null,
            enabled = !busy,
        )
        Spacer(modifier = Modifier.width(8.dp))
        BatchActionButton(
            text = "清空全部",
            onClick = onClear,
            contentColor = scheme.onSurfaceVariant,
            enabled = !busy,
        )
        // 中部弹性区：承载遥控器操作提示，宽度不足时自动隐藏（小屏/大缩放不挤压操作按钮）
        BoxWithConstraints(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            contentAlignment = Alignment.CenterEnd,
        ) {
            if (maxWidth >= 150.dp) {
                Text(
                    text = if (busy) "正在处理…" else "确定键勾选 · 返回键退出",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (busy) scheme.primary else scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        BatchActionButton(
            text = "完成",
            onClick = onExit,
            enabled = !busy,
        )
        Spacer(modifier = Modifier.width(8.dp))
        BatchActionButton(
            text = "删除所选",
            onClick = onDeleteSelected,
            icon = Icons.Filled.DeleteOutline,
            containerColor = scheme.primary,
            contentColor = scheme.onPrimary,
            enabled = !busy && selectedCount > 0,
        )
    }
}

/**
 * 「已选 N 项」实时计数：数字放大加粗并用强调色，变化时上下滚动切换。
 */
@Composable
private fun SelectedCount(selectedCount: Int) {
    Row {
        Text(
            text = "已选",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.alignByBaseline(),
        )
        AnimatedContent(
            targetState = selectedCount,
            transitionSpec = {
                (slideInVertically { it } + fadeIn()) togetherWith
                    (slideOutVertically { -it } + fadeOut())
            },
            label = "selected-count",
        ) { count ->
            Text(
                text = "$count",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier =
                    Modifier
                        .alignByBaseline()
                        .widthIn(min = 30.dp)
                        .padding(horizontal = 4.dp),
            )
        }
        Text(
            text = "项",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.alignByBaseline(),
        )
    }
}

/**
 * 「批量管理」入口按钮：强调色图标 + 文案的中性胶囊。
 *
 * @param onClick 点击回调。
 */
@Composable
private fun BatchEntryButton(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.touchClickable(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = PillShape),
        border = ClickableSurfaceDefaults.border(focusedBorder = outerFocusBorder(50.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors =
            ControlFocusDefaults.surfaceColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 8.dp, end = 18.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Checklist,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = "批量管理",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/**
 * 工具栏胶囊按钮。
 *
 * 禁用态只做视觉与行为拦截，不移除可聚焦性（遥控器扫过时仍能落焦并读出文案）。
 *
 * @param text 按钮文案。
 * @param onClick 点击回调。
 * @param modifier 修饰符。
 * @param icon 可选的前置图标。
 * @param containerColor 底色。
 * @param contentColor 文字与图标颜色。
 * @param outline 可选的静止描边（强调色描边用于「已全选」这类激活态）。
 * @param enabled 是否可点。
 */
@Composable
private fun BatchActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    outline: BorderStroke? = null,
    enabled: Boolean = true,
) {
    val guardedClick = { if (enabled) onClick() }
    val restBorder =
        if (outline != null) {
            Border(border = outline, shape = PillShape)
        } else {
            Border.None
        }
    Surface(
        onClick = guardedClick,
        modifier =
            modifier
                .height(BatchButtonHeight)
                .touchClickable(onClick = guardedClick)
                .alpha(if (enabled) 1f else 0.45f),
        shape = ClickableSurfaceDefaults.shape(shape = PillShape),
        border = ClickableSurfaceDefaults.border(border = restBorder, focusedBorder = outerFocusBorder(50.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ControlFocusDefaults.surfaceColors(containerColor = containerColor, contentColor = contentColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            icon?.let {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

/**
 * 圆形勾选标记（工具栏与卡片封面共用同一视觉：这个颜色与形状即「已选」）。
 *
 * 选中 = 强调色实心 + 对勾，并在变为选中的瞬间弹入；未选中 = 半透明深底 + 白描边的空心圆。
 *
 * @param selected 是否选中。
 * @param modifier 修饰符。
 * @param size 直径。
 */
@Composable
fun SelectionCheckBadge(
    selected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        targetValue = if (selected) scheme.primary else Color.Black.copy(alpha = 0.35f),
        animationSpec = tween(180),
        label = "check-container",
    )
    val ring by animateColorAsState(
        targetValue = if (selected) Color.Transparent else Color.White.copy(alpha = 0.92f),
        animationSpec = tween(180),
        label = "check-ring",
    )
    val pop = remember { Animatable(1f) }
    LaunchedEffect(selected) {
        if (selected) {
            pop.snapTo(0.55f)
            pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium))
        }
    }
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .scale(pop.value)
                    .background(container, CircleShape)
                    .border(2.dp, ring, CircleShape),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = scheme.onPrimary,
                modifier =
                    Modifier
                        .size(16.dp)
                        .scale(pop.value),
            )
        }
    }
}

/**
 * 卡片封面的多选叠层（叠在封面图之上，裁切为封面圆角，不遮标题）。
 *
 * 未选中：封面轻压暗 + 左上角空心圆；选中：封面压暗加深 + 强调色描边 + 实心对勾。
 * 与卡片自身的焦点描边（中性色、包住整卡）是两种语义，可同时存在。
 *
 * @param selected 是否选中。
 * @param shape 封面圆角形状。
 */
@Composable
fun BoxScope.SelectionCoverOverlay(
    selected: Boolean,
    shape: Shape,
) {
    val scrim by animateFloatAsState(
        targetValue = if (selected) 0.5f else 0.22f,
        animationSpec = tween(220),
        label = "selection-scrim",
    )
    val borderColor = MaterialTheme.colorScheme.primary
    Box(
        modifier =
            Modifier
                .matchParentSize()
                .clip(shape)
                .background(Color.Black.copy(alpha = scrim)),
    ) {
        // 选中描边整体落在封面内（3dp 与卡片焦点描边同粗细），不伸出圆角外被裁掉一半
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val stroke = 3.dp.toPx()
                        val inset = stroke / 2
                        val outline =
                            shape.createOutline(
                                Size(size.width - stroke, size.height - stroke),
                                layoutDirection,
                                this,
                            )
                        onDrawWithContent {
                            drawContent()
                            if (selected) {
                                translate(inset, inset) {
                                    drawOutline(outline = outline, color = borderColor, style = Stroke(stroke))
                                }
                            }
                        }
                    },
        )
        SelectionCheckBadge(
            selected = selected,
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
        )
    }
}

/**
 * 网格被删空 / 清空后整块卸载，焦点没有落点（框架会默认落到左侧栏头像）：
 * 此时把焦点交还顶部 Tab。仅在网格此前持有焦点、且页面处于激活态时交接。
 *
 * @param hasItems 列表当前是否非空。
 * @param gridFocus 网格的持焦状态（由网格根节点的 onFocusChanged 写入）。
 * @param target 顶部 Tab 的焦点请求器；null 表示无交接目标。
 */
@Composable
fun BatchEmptyFocusHandOff(
    hasItems: Boolean,
    gridFocus: MutableState<Boolean>,
    target: FocusRequester?,
) {
    var hadItems by remember { mutableStateOf(hasItems) }
    // 网格持焦的锁存（组合期普通容器，非状态）：清空当帧 onFocusChanged 会先写出 false
    // （被聚焦的工具栏按钮随模式退出失焦），效果体再读「当前是否持焦」已经太晚；
    // 只在列表非空期间记录「最近一次持焦」。组合期读取 gridFocus 使本组合件随焦点变化重组。
    val focusedOnClear = remember { booleanArrayOf(false) }
    if (hasItems && gridFocus.value) focusedOnClear[0] = true
    val pageActive = LocalPageActive.current
    LaunchedEffect(hasItems, pageActive) {
        if (hadItems && !hasItems && pageActive && focusedOnClear[0]) {
            focusedOnClear[0] = false
            // 卸载当帧焦点会被框架默认落到首个可聚焦控件（左侧栏头像）：
            // 交接等这一帧过去再请求，才能覆写它并稳定停留
            withFrameNanos { }
            target?.focusWhenReady()
        }
        hadItems = hasItems
    }
}

/**
 * 通用胶囊操作按钮（收藏夹 Tab 同款）：外描边聚焦、不放大；[selected] 时使用主题强调色底。
 *
 * @param text 按钮文案
 * @param onClick 点击回调
 * @param selected 是否高亮（选中态）
 * @param enabled 是否可点（禁用时半透明并保留焦点能力，便于遥控器扫过）
 */
@Composable
fun ActionChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
) {
    // 禁用态只做视觉与行为拦截，不移除可聚焦性（遥控器扫过时仍能落焦并读出禁用文案）
    val guardedClick = { if (enabled) onClick() }
    Surface(
        onClick = guardedClick,
        modifier =
            modifier
                .touchClickable(onClick = guardedClick)
                .alpha(if (enabled) 1f else 0.45f),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
        border = ClickableSurfaceDefaults.border(focusedBorder = outerFocusBorder(50.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors =
            ControlFocusDefaults.surfaceColors(
                containerColor =
                    if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                contentColor =
                    if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
            ),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}
