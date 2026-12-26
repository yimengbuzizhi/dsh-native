/*
 * Adapted from AndroidLiquidGlass by kyant0.
 * Source: https://github.com/Kyant0/AndroidLiquidGlass
 * Licensed under the Apache License, Version 2.0.
 */

package com.kyant.backdrop.effects

import android.graphics.RenderEffect
import android.os.Build
import androidx.annotation.FloatRange
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.toAndroidTileMode
import com.kyant.backdrop.BackdropEffectScope

fun BackdropEffectScope.blur(
    @FloatRange(from = 0.0) radius: Float,
    edgeTreatment: TileMode = TileMode.Clamp
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    if (!radius.isFinite() || radius <= 0.01f) return

    val safeRadius = radius.coerceAtMost(250f)
    if (edgeTreatment != TileMode.Clamp || renderEffect != null) {
        if (safeRadius > padding) {
            padding = safeRadius
        }
    }

    val currentEffect = renderEffect
    val next = runCatching {
        if (currentEffect != null) {
            RenderEffect.createBlurEffect(
                safeRadius,
                safeRadius,
                currentEffect,
                edgeTreatment.toAndroidTileMode()
            )
        } else {
            RenderEffect.createBlurEffect(
                safeRadius,
                safeRadius,
                edgeTreatment.toAndroidTileMode()
            )
        }
    }.getOrNull() ?: return
    renderEffect = next
}
