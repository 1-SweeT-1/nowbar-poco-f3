package com.sweet.nowbar.xposed

import android.animation.TimeInterpolator
import android.view.animation.AccelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator

object SpringTokens {
    val EASE_OUT: TimeInterpolator = PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f)
    val EASE_ACCEL_OUT: TimeInterpolator = AccelerateInterpolator(1.6f)
    val EASE_DROP: TimeInterpolator = PathInterpolator(0.32f, 0.0f, 0.18f, 1.0f)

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
