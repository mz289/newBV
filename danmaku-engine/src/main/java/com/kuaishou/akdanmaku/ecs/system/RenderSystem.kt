/*
 * The MIT License (MIT)
 *
 * Copyright 2021 Kwai, Inc. All rights reserved.
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of
 * this software and associated documentation files (the "Software"), to deal in
 * the Software without restriction, including without limitation the rights to
 * use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of
 * the Software, and to permit persons to whom the Software is furnished to do so,
 * subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS
 * FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
 * COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER
 * IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN
 * CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.kuaishou.akdanmaku.ecs.system

import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.util.Log
import androidx.annotation.MainThread
import com.badlogic.gdx.utils.Pool
import com.kuaishou.akdanmaku.DanmakuConfig
import com.kuaishou.akdanmaku.cache.DrawingCache
import com.kuaishou.akdanmaku.data.DanmakuItem
import com.kuaishou.akdanmaku.data.DanmakuItemData
import com.kuaishou.akdanmaku.data.ItemState
import com.kuaishou.akdanmaku.ecs.DanmakuContext
import com.kuaishou.akdanmaku.ecs.DanmakuEngine
import com.kuaishou.akdanmaku.ecs.base.DanmakuEntitySystem
import com.kuaishou.akdanmaku.ext.*
import com.kuaishou.akdanmaku.render.RenderObject
import com.kuaishou.akdanmaku.ui.DanmakuDisplayer
import com.kuaishou.akdanmaku.ui.DanmakuListener
import com.kuaishou.akdanmaku.utils.Families
import com.kuaishou.akdanmaku.utils.Fraction
import com.kuaishou.akdanmaku.utils.ObjectPool

/**
 * 渲染系统
 * - 生成 RenderObject 列表
 *
 * 此系统不需要排序
 *
 * @author Xana
 * @since 2021-06-23
 */
internal class RenderSystem(
    context: DanmakuContext,
) : DanmakuEntitySystem(context),
    Handler.Callback {
    private val entities by lazy { engine.getEntitiesFor(Families.renderFamily) }

    private val renderObjectPool =
        RenderObjectPool(INITIAL_POOL_SIZE, MAX_RENDER_OBJECT_POOL_SIZE).apply {
            fill(INITIAL_POOL_SIZE)
        }
    private var pendingDiscardResults = mutableListOf<RenderResult>()
    private var lastAllGeneration = 0

    private var renderResult: RenderResult? = null
    private val drawPaint =
        Paint().apply {
            isAntiAlias = true
        }
    private val drawBounds = RectF()
    private val callbackHandler = Handler(requireNotNull(Looper.myLooper()), this)
    private var resultGeneration = 0

    internal var listener: DanmakuListener? = null

    var cacheHit = Fraction(1, 1)

    override fun update(deltaTime: Float) {
        val config = danmakuContext.config
        if (isPaused && config.allGeneration == lastAllGeneration) {
            // 暂停，且没有任何配置变化时不进行 RenderObject 的更新
            return
        }

        if (isPaused) {
            Log.d(DanmakuEngine.TAG, "[Render] update on pause")
        }
        startTrace("RenderSystem_update")
        lastAllGeneration = config.allGeneration
        releaseDiscardResults()

        val size = entities.size()
        val newRenderObjects = ArrayList<RenderObject>(size)

        for (i in 0 until size) {
            val entity = entities[i]
            val item = entity.dataComponent?.item ?: continue
            val drawState = item.drawState

            // 将 filter 的逻辑移到这里：仅渲染通过过滤、完成测量、可见且代次匹配的实体
            if (entity.filter?.filtered != false) continue
            if (item.state < ItemState.Measured) continue
            if (!drawState.visibility) continue
            if (drawState.measureGeneration != config.measureGeneration) continue
            if (drawState.layoutGeneration != config.layoutGeneration) continue

            // 将 mapNotNullTo 的逻辑移到这里
            val cache = item.drawState.drawingCache
            val action = entity.action
            if (listener != null && item.shownGeneration != config.firstShownGeneration) {
                item.shownGeneration = config.firstShownGeneration
                callbackHandler.obtainMessage(MSG_DANMAKU_SHOWN, item).sendToTarget()
            }

            val renderObject =
                renderObjectPool.obtain().apply {
                    if (cache != DrawingCache.EMPTY_DRAWING_CACHE) cache.increaseReference()
                    this.item = item
                    drawingCache = cache
                    width = drawState.width
                    height = drawState.height
                    if (action != null) {
                        // The translation-only path snapshots position directly; complex transforms
                        // use the matrix. Both cached and fallback drawing follow the same snapshot.
                        position.set(action.position)
                        rect.setEmpty()
                        alpha = action.alpha
                        translationOnly =
                            action.rotation == 0f &&
                            action.scale.x == 1f &&
                            action.scale.y == 1f &&
                            drawState.translationOnly
                        if (translationOnly) {
                            position.offset(
                                drawState.positionX + drawState.translateX,
                                drawState.positionY + drawState.translateY,
                            )
                        } else {
                            action.toTransformMatrix(transform)
                            if (drawState.hasTransform) transform.postConcat(drawState.transform)
                        }
                    } else {
                        position.set(
                            drawState.positionX + drawState.translateX,
                            drawState.positionY + drawState.translateY,
                        )
                        rect.set(drawState.rect)
                        translationOnly = drawState.translationOnly
                        if (!translationOnly) transform.set(drawState.transform)
                    }
                    if (item.isHolding) {
                        alpha = 1f
                        holding = true
                    }
                }
            newRenderObjects.add(renderObject)
        }

        // 官方层级：弹幕视图不设层级偏移，绘制顺序 = 子视图插入顺序 ≈ 弹幕时间顺序，
        // 高级弹幕不强制压在普通弹幕上层（按 position 稳定排序保持同刻先后）
        newRenderObjects.sortWith(RENDER_ORDER)

        synchronized(this) {
            renderResult?.let {
                pendingDiscardResults.add(it)
            }
            renderResult =
                RenderResult(
                    newRenderObjects,
                    resultGeneration++,
                    config.visibilityGeneration,
                )
        }
        endTrace()
    }

    override fun release() {
        renderResult?.let { pendingDiscardResults.add(it) }
        renderResult = null
        releaseDiscardResults()
    }

    private fun releaseDiscardResults() {
        val results =
            synchronized(this) {
                val results = pendingDiscardResults.toList()
                pendingDiscardResults.clear()
                results
            }

        results.forEach {
            it.renderObjects.forEach(renderObjectPool::free)
        }
    }

    private var lastRenderGeneration = -1
    private var lastDrawTime = 0L

    /**
     * 由主线程在 onDraw 时调用
     */
    @MainThread
    fun draw(
        canvas: Canvas,
        onRenderReady: () -> Unit,
    ) {
        danmakuContext.cacheManager.useHardwareBitmaps = canvas.isHardwareAccelerated
        val startTime = SystemClock.elapsedRealtime()
        val interval = startTime - lastDrawTime
        // 调用 renderSystem 的 draw 方法完成 renderObjectList 遍历 draw
        val renderResult = renderResult
        // 准备好 draw 的物料后通知 unlock action task.
        startTrace("notify_monitor")
        onRenderReady()
        endTrace()
        val config = danmakuContext.config
        // 不可见时直接不绘图
        if (!config.visibility) {
            return
        }
        if (renderResult == null ||
            renderResult.visibilityGeneration != config.visibilityGeneration
        ) {
            return
        }

        if (renderResult.renderObjects.isEmpty()) {
            lastRenderGeneration = renderResult.renderGeneration
            return
        }

        startTrace("RenderSystem_draw")
        val renderGeneration = renderResult.renderGeneration
        // 继续 draw 流程
        val skipped = renderGeneration - lastRenderGeneration - 1
        if (!isPaused) {
            when {
                skipped > 0 -> {
                    Log.w(DanmakuEngine.TAG, "[Engine] skipped $skipped frames results")
                }
                renderGeneration == lastRenderGeneration && !isPaused -> {
                    Log.w(DanmakuEngine.TAG, "[Engine] render same frame")
                }
            }
        }
        lastRenderGeneration = renderGeneration
        var cacheHitCount = 0
        try {
            var holdingObj: RenderObject? = null
            val displayer = danmakuDisplayer
            var paintAlpha = drawPaint.alpha
            renderResult.renderObjects.forEach { renderObj ->
                if (renderObj.holding) {
                    holdingObj = renderObj
                    return@forEach
                }
                // 滚动弹幕按 draw 时刻时间轴重推导 x：act 与偶发脱班（过载/掉帧）
                // 不再把位置快照的滞后显形为跳格，每个可见条只多一次乘减。
                // 布局占位（进出场窗口/碰撞）仍归 act 的 layouter。
                if (renderObj.translationOnly &&
                    renderObj.item.data.mode == DanmakuItemData.DANMAKU_MODE_ROLLING
                ) {
                    val deltaTime = (timer.currentTimeMs - renderObj.item.data.position).toFloat()
                    renderObj.position.x =
                        displayer.width -
                            (deltaTime / config.rollingDurationMs) * (displayer.width + renderObj.width)
                }
                val alpha = (config.alpha * renderObj.alpha * 255).toInt().coerceIn(0, 255)
                if (paintAlpha != alpha) {
                    drawPaint.alpha = alpha
                    paintAlpha = alpha
                }
                if (drawRenderObject(canvas, renderObj, displayer, config)) {
                    cacheHitCount++
                }
            }
            holdingObj?.let { obj ->
                drawPaint.alpha = 255
                if (drawRenderObject(canvas, obj, displayer, config)) {
                    cacheHitCount++
                }
            }
        } catch (e: Exception) {
            Log.e(DanmakuEngine.TAG, "[Exception] onDraw", e)
        }
        val cost = SystemClock.elapsedRealtime() - startTime
        if (!isPaused && (cost > OVERLOAD_INTERVAL)) {
            Log.w(DanmakuEngine.TAG, "[RenderSystem][DRAW] OVERLOAD! interval: $interval, cost: $cost")
        }
        lastDrawTime = startTime
        cacheHit.num = cacheHitCount
        cacheHit.den = renderResult.renderObjects.size
        endTrace()
    }

    private fun drawRenderObject(
        canvas: Canvas,
        obj: RenderObject,
        displayer: DanmakuDisplayer,
        config: DanmakuConfig,
    ): Boolean {
        val image = obj.drawingCache.get()?.image
        val bitmap = image?.bitmap
        val cacheReady =
            obj.drawingCache != DrawingCache.EMPTY_DRAWING_CACHE &&
                image != null &&
                bitmap != null &&
                !bitmap.isRecycled &&
                (!image.hardware || canvas.isHardwareAccelerated) &&
                obj.item.drawState.cacheGeneration == config.cacheGeneration &&
                obj.item.state >= ItemState.Rendered
        // A fully transparent item still advances its animation and keeps its cache references.
        if (drawPaint.alpha == 0) return cacheReady

        val bounded = obj.width > 0f && obj.height > 0f
        // HWUI already culls bitmap commands against the current clip. Avoid two JNI calls
        // per sprite on that path; early rejection is useful for expensive software/fallback draws.
        if (bounded && !(cacheReady && canvas.isHardwareAccelerated)) {
            val width = if (cacheReady) (image.source?.width() ?: bitmap.width).toFloat() else obj.width
            val height = if (cacheReady) (image.source?.height() ?: bitmap.height).toFloat() else obj.height
            drawBounds.set(0f, 0f, width, height)
            if (obj.translationOnly) {
                drawBounds.offset(obj.position.x, obj.position.y)
            } else {
                obj.transform.mapRect(drawBounds)
            }
            // Test the transformed box so a rotated item whose anchor is offscreen still draws.
            @Suppress("DEPRECATION")
            if (canvas.quickReject(drawBounds, Canvas.EdgeType.AA)) return cacheReady
        }

        return if (cacheReady) {
            val source = image.source
            if (obj.translationOnly) {
                drawBounds.set(
                    obj.position.x,
                    obj.position.y,
                    obj.position.x + (source?.width() ?: bitmap.width),
                    obj.position.y + (source?.height() ?: bitmap.height),
                )
                canvas.drawBitmap(bitmap, source, drawBounds, drawPaint)
            } else if (source == null) {
                canvas.drawBitmap(bitmap, obj.transform, drawPaint)
            } else {
                val saved = canvas.save()
                try {
                    canvas.concat(obj.transform)
                    drawBounds.set(0f, 0f, source.width().toFloat(), source.height().toFloat())
                    canvas.drawBitmap(bitmap, source, drawBounds, drawPaint)
                } finally {
                    canvas.restoreToCount(saved)
                }
            }
            true
        } else {
            val saveCount = canvas.save()
            try {
                if (obj.translationOnly) {
                    canvas.translate(obj.position.x, obj.position.y)
                } else {
                    canvas.concat(obj.transform)
                }
                // Apply opacity once to the composed stroke + fill, just like a cached bitmap.
                if (drawPaint.alpha < 255) {
                    if (bounded) {
                        canvas.saveLayerAlpha(0f, 0f, obj.width, obj.height, drawPaint.alpha)
                    } else {
                        canvas.saveLayerAlpha(null, drawPaint.alpha)
                    }
                }
                danmakuContext.renderer.updatePaint(obj.item, displayer, config)
                danmakuContext.renderer.draw(obj.item, canvas, displayer, config)
            } finally {
                canvas.restoreToCount(saveCount)
            }
            false
        }
    }

    private inner class RenderObjectPool(
        initialCapacity: Int,
        max: Int,
    ) : Pool<RenderObject>(initialCapacity, max) {
        override fun newObject(): RenderObject =
            RenderObject(
                DanmakuItem.DANMAKU_ITEM_EMPTY,
                DrawingCache.EMPTY_DRAWING_CACHE,
                ObjectPool.obtainPointF(),
                ObjectPool.obtainRectF(),
                Matrix(),
            )

        override fun reset(obj: RenderObject?) {
            if (obj == null) return
            if (obj.drawingCache != DrawingCache.EMPTY_DRAWING_CACHE) {
                obj.drawingCache.decreaseReference()
            }
            with(obj) {
                item = DanmakuItem.DANMAKU_ITEM_EMPTY
                drawingCache = DrawingCache.EMPTY_DRAWING_CACHE
                rect.setEmpty()
                position.set(0f, 0f)
                alpha = 1f
                holding = false
                width = 0f
                height = 0f
                translationOnly = false
            }
        }
    }

    override fun handleMessage(msg: Message): Boolean {
        val listener = this.listener ?: return false
        if (msg.what == MSG_DANMAKU_SHOWN) {
            val item = msg.obj as? DanmakuItem ?: return false
            listener.onDanmakuShown(item)
        }
        return false
    }

    private class RenderResult(
        val renderObjects: List<RenderObject>,
        val renderGeneration: Int,
        val visibilityGeneration: Int,
    )

    companion object {
        // Reuse the comparator and compare primitive longs without boxing each timestamp.
        private val RENDER_ORDER =
            Comparator<RenderObject> { left, right ->
                left.item.data.position
                    .compareTo(right.item.data.position)
            }

        // Keep an entire retired 2,000-item frame, so dense playback reuses both frame buffers.
        private const val MAX_RENDER_OBJECT_POOL_SIZE = 2_048
        private const val INITIAL_POOL_SIZE = 200

        private const val OVERLOAD_INTERVAL = 20

        private const val MSG_DANMAKU_SHOWN = 0x01
    }
}
