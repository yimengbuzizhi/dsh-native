/*
 * Adapted from AndroidLiquidGlass by kyant0.
 * Source: https://github.com/Kyant0/AndroidLiquidGlass
 * Licensed under the Apache License, Version 2.0.
 */

package com.kyant.backdrop.effects

import android.graphics.RenderEffect
import android.os.Build
import androidx.annotation.FloatRange
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastCoerceAtLeast
import androidx.compose.ui.util.fastCoerceAtMost
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.RoundedRectRefractionShaderString
import com.kyant.backdrop.RoundedRectRefractionWithDispersionShaderString
import com.kyant.shapes.RoundedRectangularShape

@Volatile
private var lensShaderDisabled: Boolean = false

fun BackdropEffectScope.lens(
    @FloatRange(from = 0.0) refractionHeight: Float,
    @FloatRange(from = 0.0) refractionAmount: Float,
    depthEffect: Boolean = false,
    chromaticAberration: Boolean = false
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || lensShaderDisabled) return
    if (!refractionHeight.isFinite() || !refractionAmount.isFinite()) return
    if (refractionHeight <= 0.01f || refractionAmount <= 0.01f) return
    if (!size.isSpecified || !size.width.isFinite() || !size.height.isFinite() || size.width < 2f || size.height < 2f) {
        return
    }

    if (padding > 0f) {
        padding = (padding - refractionHeight).fastCoerceAtLeast(0f)
    }

    val radii = cornerRadii ?: FloatArray(4) { 0f }
    val effect = runCatching {
        val shader =
            if (!chromaticAberration) {
                obtainRuntimeShader(
                    "Refraction",
                    RoundedRectRefractionShaderString
                )
            } else {
                obtainRuntimeShader(
                    "RefractionWithDispersion",
                    RoundedRectRefractionWithDispersionShaderString
                )
            }
        shader.apply {
            setFloatUniform("size", size.width, size.height)
            setFloatUniform("offset", -padding, -padding)
            setFloatUniform("cornerRadii", radii)
            setFloatUniform("refractionHeight", refractionHeight)
            setFloatUniform("refractionAmount", -refractionAmount)
            setFloatUniform("depthEffect", if (depthEffect) 1f else 0f)
            if (chromaticAberration) {
                setFloatUniform("chromaticAberration", 1f)
            }
        }
        RenderEffect.createRuntimeShaderEffect(shader, "content")
    }.getOrElse {
        lensShaderDisabled = true
        return
    }
    effect(effect)
}

private val BackdropEffectScope.cornerRadii: FloatArray?
    get() {
        val s = size
        if (!s.isSpecified || !s.width.isFinite() || !s.height.isFinite() || s.width <= 0f || s.height <= 0f) {
            return null
        }
        val maxRadius = (s.minDimension / 2f).coerceAtLeast(0f)
        fun safe(v: Float): Float = if (v.isFinite()) v.coerceIn(0f, maxRadius) else 0f
        return when (val shape = shape) {
            is RoundedRectangularShape -> {
                val raw = shape.cornerRadii(s, layoutDirection, this)
                FloatArray(4) { i -> safe(raw.getOrElse(i) { 0f }) }
            }

            is CornerBasedShape -> {
                val isLtr = layoutDirection == LayoutDirection.Ltr
                val topLeft =
                    if (isLtr) shape.topStart.toPx(s, this)
                    else shape.topEnd.toPx(s, this)
                val topRight =
                    if (isLtr) shape.topEnd.toPx(s, this)
                    else shape.topStart.toPx(s, this)
                val bottomRight =
                    if (isLtr) shape.bottomEnd.toPx(s, this)
                    else shape.bottomStart.toPx(s, this)
                val bottomLeft =
                    if (isLtr) shape.bottomStart.toPx(s, this)
                    else shape.bottomEnd.toPx(s, this)
                floatArrayOf(
                    safe(topLeft).fastCoerceAtMost(maxRadius),
                    safe(topRight).fastCoerceAtMost(maxRadius),
                    safe(bottomRight).fastCoerceAtMost(maxRadius),
                    safe(bottomLeft).fastCoerceAtMost(maxRadius)
                )
            }

            else -> FloatArray(4) { 0f }
        }
    }
