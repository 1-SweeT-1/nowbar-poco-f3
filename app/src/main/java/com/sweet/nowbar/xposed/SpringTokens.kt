package com.sweet.nowbar.xposed

import android.animation.TimeInterpolator
import android.view.animation.AccelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator

object SpringTokens {
    val EASE_OUT: TimeInterpolator = PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f)
    val EASE_WIDTH_LEAD: TimeInterpolator = PathInterpolator(0.16f, 1.0f, 0.30f, 1.0f)
    val EASE_HEIGHT_TRAIL: TimeInterpolator = PathInterpolator(0.24f, 0.92f, 0.38f, 1.0f)
    val EASE_ACCEL_OUT: TimeInterpolator = AccelerateInterpolator(1.6f)
    val EASE_DROP: TimeInterpolator = PathInterpolator(0.32f, 0.0f, 0.18f, 1.0f)

    // DesignBookmark Motion damped-spring reference constants
    const val WIDTH_STIFFNESS = 320f
    const val WIDTH_DAMPING = 26f
    const val HEIGHT_STIFFNESS = 240f
    const val HEIGHT_DAMPING = 22f
    const val LEADING_STIFFNESS = 520f
    const val LEADING_DAMPING = 34f
    const val TRAILING_STIFFNESS = 140f
    const val TRAILING_DAMPING = 18f
    const val DIGIT_STIFFNESS = 280f
    const val DIGIT_DAMPING = 22f
    const val TOGGLE_STIFFNESS = 320f
    const val TOGGLE_DAMPING = 18f

    class SpringState(
        var value: Float,
        var stiffness: Float,
        var damping: Float,
        var target: Float = value,
        var velocity: Float = 0f
    )

    fun stepSpring(state: SpringState, dtSec: Float): Boolean {
        val dt = dtSec.coerceIn(0.001f, 0.032f)
        val force = -state.stiffness * (state.value - state.target) - state.damping * state.velocity
        state.velocity += force * dt
        state.value += state.velocity * dt
        if (kotlin.math.abs(state.value - state.target) < 0.2f && kotlin.math.abs(state.velocity) < 0.5f) {
            state.value = state.target
            state.velocity = 0f
            return false
        }
        return true
    }

    const val CONTENT_EXIT_MS = 85L
    const val DROP_CLOSE_MS = 380L
    const val DROP_OPEN_MS = 320L

    const val DEFAULT_STIFFNESS = 240f
    const val DEFAULT_DAMPING = 0.68f

    const val POP_SUBTLE = 1.1f
    const val POP_CARD = 1.15f
    const val POP_SWIPE = 1.2f
    const val POP_BADGE = 1.4f

    fun speedFactor(animSpeedPct: Int): Float =
        100f / animSpeedPct.coerceIn(50, 150).toFloat()

    fun durationScale(romAnimScale: Float, animSpeedPct: Int, powerSave: Boolean = false): Float =
        (if (powerSave) 0f else romAnimScale) * speedFactor(animSpeedPct)

    fun overshoot(
        bouncePct: Int,
        base: Float = 0.50f,
        range: Float = 1.15f
    ): TimeInterpolator =
        if (bouncePct > 5) OvershootInterpolator(base + (bouncePct / 100f) * range) else EASE_OUT

    fun pop(tension: Float): TimeInterpolator = OvershootInterpolator(tension)
}
