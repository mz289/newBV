package dev.frost819.newbv.app.ui.component.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.BuildConfig
import dev.frost819.newbv.bilisubtitle.entity.SubtitleItem
import dev.frost819.newbv.core.theme.BVTheme

/**
 * 底部字幕显示组件。
 *
 * 根据当前播放位置查找匹配的字幕条目并显示在屏幕底部居中位置。
 * 字幕背景为半透明黑色圆角矩形，可配置字体大小、透明度和底部间距。
 *
 * 当无匹配字幕时：
 * - Debug 构建显示 "【DEBUG】无内容"
 * - Release 构建不显示任何内容
 *
 * @param modifier 修饰符
 * @param subtitleData 字幕数据列表
 * @param currentTime 当前播放位置（毫秒）
 * @param fontSize 字体大小
 * @param opacity 背景透明度（0-1）
 * @param padding 底部间距
 */
@Composable
fun BottomSubtitle(
    modifier: Modifier = Modifier,
    subtitleData: List<SubtitleItem>,
    currentTime: Long,
    fontSize: TextUnit,
    opacity: Float,
    padding: Dp,
    secondarySubtitleData: List<SubtitleItem> = emptyList(),
) {
    var currentText by remember { mutableStateOf("") }
    var secondaryText by remember { mutableStateOf("") }

    LaunchedEffect(subtitleData, currentTime) {
        runCatching {
            currentText = subtitleData.find { it.isShowing(currentTime) }?.content
                ?: if (BuildConfig.DEBUG) "【DEBUG】无内容" else ""
        }
    }

    // 副字幕与主字幕独立查找：主字幕关闭（空列表）时副字幕仍可单独显示
    LaunchedEffect(secondarySubtitleData, currentTime) {
        runCatching {
            secondaryText = secondarySubtitleData.find { it.isShowing(currentTime) }?.content.orEmpty()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (currentText.isNotEmpty() || secondaryText.isNotEmpty()) {
            Column(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = padding),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (currentText.isNotEmpty()) {
                    SubtitleLine(
                        text = currentText,
                        fontSize = fontSize,
                        opacity = opacity,
                    )
                }
                if (secondaryText.isNotEmpty()) {
                    // 副字幕字号略小（0.8x），与主字幕区分主次
                    SubtitleLine(
                        text = secondaryText,
                        fontSize = fontSize * 0.8f,
                        opacity = opacity,
                    )
                }
            }
        }
    }
}

/**
 * 单行字幕胶囊（半透明黑底、圆角）。
 *
 * @param text 字幕文本
 * @param fontSize 字号
 * @param opacity 背景不透明度
 */
@Composable
private fun SubtitleLine(
    text: String,
    fontSize: TextUnit,
    opacity: Float,
) {
    Text(
        modifier =
            Modifier
                .padding(vertical = 2.dp)
                .clip(MaterialTheme.shapes.small)
                .background(Color.Black.copy(alpha = opacity))
                .padding(vertical = 4.dp, horizontal = 12.dp),
        text = text,
        fontSize = fontSize,
        textAlign = TextAlign.Center,
    )
}

// region Previews

@Preview(showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun BottomSubtitlePreview() {
    val sampleSubtitle =
        listOf(
            SubtitleItem(
                from =
                    dev.frost819.newbv.bilisubtitle.entity.Timestamp(
                        hours = 0,
                        minutes = 0,
                        seconds = 0,
                        milliSeconds = 0,
                    ),
                to =
                    dev.frost819.newbv.bilisubtitle.entity.Timestamp(
                        hours = 0,
                        minutes = 0,
                        seconds = 10,
                        milliSeconds = 0,
                    ),
                content = "这是一条示例字幕",
            ),
        )

    BVTheme {
        BottomSubtitle(
            subtitleData = sampleSubtitle,
            currentTime = 5000L,
            fontSize = 24.sp,
            opacity = 0.4f,
            padding = 12.dp,
        )
    }
}

// endregion
