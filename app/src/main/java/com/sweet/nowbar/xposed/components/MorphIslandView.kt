package com.sweet.nowbar.xposed.components

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import com.sweet.nowbar.xposed.SpringTokens
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * Lightweight liquid morph silhouette for Now Bar (no GPU shaders, zero idle loops).
 * Renders a pure AMOLED #000000 camera anchor droplet, morphing pill, and a quadratic
 * Bezier liquid bridge when closing into / opening from the center punch-hole camera.
 */
class MorphIslandView(context: Context) : View(context) {

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.FILL
    }
    private val pillRect = RectF()
    private val bridgePath = Path()

    private var activeAnim: ValueAnimator? = null
    private var showIdleDot = false
    private var isAnimating = false
    private var anchorX = -1f
    private var anchorY = -1f

    // Animated geometry in px relative to anchor (defaults to view center-top).
    private var curW = dp(26f)
    private var curH = dp(26f)
    private var curR = dp(13f)
    private var curCamR = dp(13f)
    private var curBeadOffsetY = 0f
    private var curBeadR = 0f

    init {
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setAnchor(cx: Float, cy: Float) {
        anchorX = cx
        anchorY = cy
        if (isAnimating || showIdleDot) invalidate()
    }

    fun setIdleDotVisible(visible: Boolean) {
        if (showIdleDot == visible && !isAnimating) return
        showIdleDot = visible
        if (!isAnimating) {
            curCamR = if (visible) dp(13f) else 0f
            visibility = if (visible) VISIBLE else GONE
        }
        invalidate()
    }

    fun cancelAnimation() {
        activeAnim?.cancel()
        activeAnim = null
        isAnimating = false
    }

    fun playWaterDropClose(
        fromW: Float,
        fromH: Float,
        fromR: Float,
        durationMs: Long = SpringTokens.DROP_CLOSE_MS,
        onEnd: (() -> Unit)? = null
    ) {
        try {
            cancelAnimation()
            val startW = max(fromW, dp(26f))
            val startH = max(fromH, dp(26f))
            val startR = max(fromR, startH / 2f)
            val baseCamR = dp(13f)
            val dropPeakY = dp(18f)
            val dropPeakR = dp(7.5f)
            isAnimating = true
            visibility = VISIBLE

            activeAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = durationMs.coerceAtLeast(80L)
                interpolator = SpringTokens.EASE_DROP
                addUpdateListener { va ->
                    val t = va.animatedValue as Float
                    if (t < 0.58f) {
                        val p = t / 0.58f
                        curW = lerp(startW, baseCamR * 1.9f, p)
                        curH = lerp(startH, baseCamR * 2.55f, p)
                        curR = minOf(curW, curH) / 2f
                        val dropWave = sin(p * Math.PI).toFloat()
                        curBeadOffsetY = dropPeakY * dropWave
                        curBeadR = dropPeakR * dropWave
                        curCamR = baseCamR * (1f + 0.14f * p)
                    } else {
                        val p = (t - 0.58f) / 0.42f
                        curW = lerp(baseCamR * 1.9f, baseCamR * 2f, p)
                        curH = lerp(baseCamR * 2.55f, baseCamR * 2f, p)
                        curR = curH / 2f
                        curBeadOffsetY = 0f
                        curBeadR = 0f
                        // Soft damped rebound into the idle camera circle
                        val rebound = sin(p * Math.PI).toFloat() * 0.22f
                        curCamR = baseCamR * (1f + rebound)
                    }
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    private var cancelled = false
                    override fun onAnimationCancel(animation: Animator) {
                        cancelled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        isAnimating = false
                        activeAnim = null
                        curBeadOffsetY = 0f
                        curBeadR = 0f
                        curCamR = if (showIdleDot) baseCamR else 0f
                        if (!showIdleDot) visibility = GONE
                        invalidate()
                        if (!cancelled) onEnd?.invoke()
                    }
                })
                start()
            }
        } catch (_: Throwable) {
            isAnimating = false
            onEnd?.invoke()
        }
    }

    fun playWaterDropOpen(
        toW: Float,
        toH: Float,
        toR: Float,
        durationMs: Long = SpringTokens.DROP_OPEN_MS,
        onEnd: (() -> Unit)? = null
    ) {
        try {
            cancelAnimation()
            val endW = max(toW, dp(26f))
            val endH = max(toH, dp(26f))
            val baseCamR = dp(13f)
            isAnimating = true
            visibility = VISIBLE

            activeAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = durationMs.coerceAtLeast(80L)
                interpolator = SpringTokens.overshoot(55, base = 0.45f, range = 0.85f)
                addUpdateListener { va ->
                    val t = va.animatedValue as Float
                    curW = lerp(baseCamR * 2f, endW, t).coerceAtLeast(baseCamR * 2f)
                    curH = lerp(baseCamR * 2f, endH, t).coerceAtLeast(baseCamR * 2f)
                    curR = lerp(baseCamR, toR, t.coerceIn(0f, 1f))
                    curBeadOffsetY = 0f
                    curBeadR = 0f
                    curCamR = baseCamR * (1f + 0.16f * sin(t.coerceIn(0f, 1f) * Math.PI).toFloat())
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    private var cancelled = false
                    override fun onAnimationCancel(animation: Animator) {
                        cancelled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        isAnimating = false
                        activeAnim = null
                        if (!showIdleDot) visibility = GONE
                        invalidate()
                        if (!cancelled) onEnd?.invoke()
                    }
                })
                start()
            }
        } catch (_: Throwable) {
            isAnimating = false
            if (!showIdleDot) visibility = GONE
            onEnd?.invoke()
        }
    }

    override fun onDraw(canvas: Canvas) {
        try {
            val cx = if (anchorX >= 0f) anchorX else width / 2f
            val cy = if (anchorY >= 0f) anchorY else (height / 2f).coerceAtLeast(dp(16f))
            if (isAnimating) {
                val halfW = curW / 2f
                val halfH = curH / 2f
                pillRect.set(cx - halfW, (cy - halfH).coerceAtLeast(0f), cx + halfW, (cy + halfH).coerceAtMost(height.toFloat()))
                canvas.drawRoundRect(pillRect, curR, curR, paint)
            }
            if (curCamR > 0.5f) {
                canvas.drawCircle(cx, cy, curCamR, paint)
            }
            if (curBeadR > 0.5f && abs(curBeadOffsetY) > 0.5f) {
                val beadY = cy + curBeadOffsetY
                val neckHalf = (curBeadR * 0.62f).coerceAtLeast(dp(2f))
                bridgePath.reset()
                bridgePath.moveTo(cx - curCamR * 0.72f, cy + curCamR * 0.25f)
                bridgePath.quadTo(cx - neckHalf, (cy + beadY) * 0.5f, cx - curBeadR * 0.85f, beadY)
                bridgePath.lineTo(cx + curBeadR * 0.85f, beadY)
                bridgePath.quadTo(cx + neckHalf, (cy + beadY) * 0.5f, cx + curCamR * 0.72f, cy + curCamR * 0.25f)
                bridgePath.close()
                canvas.drawPath(bridgePath, paint)
                canvas.drawCircle(cx, beadY, curBeadR, paint)
            }
        } catch (_: Throwable) {
            // Never crash SystemUI on draw errors (docs/S-1.md).
        }
    }

    override fun onDetachedFromWindow() {
        cancelAnimation()
        super.onDetachedFromWindow()
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
