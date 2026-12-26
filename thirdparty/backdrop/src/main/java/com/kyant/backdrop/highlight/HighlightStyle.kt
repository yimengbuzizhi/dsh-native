/*
 * Adapted from AndroidLiquidGlass by kyant0.
 * Source: https://github.com/Kyant0/AndroidLiquidGlass
 * Licensed under the Apache License, Version 2.0.
 */

package com.kyant.backdrop.highlight

import android.os.Build
import androidx.annotation.FloatRange
import androidx.annotation.RequiresApi
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastCoerceAtMost
import com.kyant.backdrop.AmbientHighlightShaderString
import com.kyant.backdrop.DefaultHighlightShaderString
import com.kyant.backdrop.RuntimeShaderCache
import kotlin.math.PI

@Immutable
interface HighlightStyle {

    val color: Color

    val blendMode: BlendMode

    @RequiresApi(Build.VERSION_CODES.S)
    fun DrawScope.createShader(
        shape: Shape,
        runtimeShaderCache: RuntimeShaderCache
    ): Shader?

    @Immutable
    data class Plain(
        override val color: Color = Color.White.copy(alpha = 0.38f),
        override val blendMode: BlendMode = BlendMode.Plus
    ) : HighlightStyle {

        @RequiresApi(Build.VERSION_CODES.S)
        override fun DrawScope.createShader(
            shape: Shape,
            runtimeShaderCache: RuntimeShaderCache
        ): Shader? = null
    }

    @Immutable
    data class Default(
        override val color: Color = Color.White.copy(alpha = 0.5f),
        override val blendMode: BlendMode = BlendMode.Plus,
        val angle: Float = 45f,
        @param:FloatRange(from = 0.0) val falloff: Float = 1f
    ) : HighlightStyle {

        @Deprecated(
            "Use the constructor with color parameter instead.",
            ReplaceWith("HighlightStyle.Default(color = Color.White.copy(alpha = intensity), angle = angle, falloff = falloff)")
        )
        constructor(
            intensity: Float,
            angle: Float = 45f,
            falloff: Float = 1f
        ) : this(
            color = Color.White.copy(alpha = intensity),
            angle = angle,
            falloff = falloff
        )

        @RequiresApi(Build.VERSION_CODES.S)
        override fun DrawScope.createShader(
            shape: Shape,
            runtimeShaderCache: RuntimeShaderCache
        ): Shader? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && size.width >= 1f && size.height >= 1f) {
                runCatching {
                    runtimeShaderCache.obtainRuntimeShader(
                        "Default",
                        DefaultHighlightShaderString
                    ).apply {
                        setFloatUniform("size", size.width, size.height)
                        setFloatUniform("cornerRadii", getCornerRadii(shape))
                        setColorUniform("color", color.copy(alpha = 1f).toArgb())
                        setFloatUniform("angle", angle * (PI / 180f).toFloat())
                        setFloatUniform("falloff", falloff.coerceAtLeast(0.01f))
                    }
                }.getOrNull()
            } else {
                null
            }
        }
    }

    @Immutable
    data class Ambient(
        @param:FloatRange(from = 0.0, to = 1.0) val intensity: Float = 0.38f
    ) : HighlightStyle {

        override val color: Color = Color.White.copy(alpha = intensity)

        override val blendMode: BlendMode = DrawScope.DefaultBlendMode

        @RequiresApi(Build.VERSION_CODES.S)
        override fun DrawScope.createShader(
            shape: Shape,
            runtimeShaderCache: RuntimeShaderCache
        ): Shader? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && size.width >= 1f && size.height >= 1f) {
                runCatching {
                    runtimeShaderCache.obtainRuntimeShader(
                        "Ambient",
                        AmbientHighlightShaderString
                    ).apply {
                        setFloatUniform("size", size.width, size.height)
                        setFloatUniform("cornerRadii", getCornerRadii(shape))
                        setFloatUniform("angle", 45f * (PI / 180f).toFloat())
                        setFloatUniform("falloff", 1f)
                    }
                }.getOrNull()
            } else {
                null
            }
        }
    }

    companion object {

        @Stable
        val Default: Default = Default()

        @Stable
        val Ambient: Ambient = Ambient()

        @Stable
        val Plain: Plain = Plain()
    }
}

private fun DrawScope.getCornerRadii(shape: Shape): FloatArray {
    val size = size
    val maxRadius = (size.minDimension / 2f).let { if (it.isFinite() && it >= 0f) it else 0f }
    fun safe(v: Float): Float = if (v.isFinite()) v.coerceIn(0f, maxRadius) else 0f
    val cb = shape as? CornerBasedShape ?: return FloatArray(4) { maxRadius }
    val isLtr = layoutDirection == LayoutDirection.Ltr
    val topLeft =
        if (isLtr) cb.topStart.toPx(size, this)
        else cb.topEnd.toPx(size, this)
    val topRight =
        if (isLtr) cb.topEnd.toPx(size, this)
        else cb.topStart.toPx(size, this)
    val bottomRight =
        if (isLtr) cb.bottomEnd.toPx(size, this)
        else cb.bottomStart.toPx(size, this)
    val bottomLeft =
        if (isLtr) cb.bottomStart.toPx(size, this)
        else cb.bottomEnd.toPx(size, this)
    return floatArrayOf(
        safe(topLeft).fastCoerceAtMost(maxRadius),
        safe(topRight).fastCoerceAtMost(maxRadius),
        safe(bottomRight).fastCoerceAtMost(maxRadius),
        safe(bottomLeft).fastCoerceAtMost(maxRadius)
    )
}
