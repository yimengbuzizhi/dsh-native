package com.kyant.shapes

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastCoerceAtMost
import kotlin.math.min

enum class RoundedCornerStyle {
    Circular,
    Continuous,
}

interface RoundedRectangularShape : Shape {
    fun cornerRadii(size: Size, layoutDirection: LayoutDirection, density: Density): FloatArray
}

@Immutable
class RoundedRectangle(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
    val style: RoundedCornerStyle = RoundedCornerStyle.Continuous,
) : CornerBasedShape(topStart, topEnd, bottomEnd, bottomStart), RoundedRectangularShape {

    constructor(radius: Dp, style: RoundedCornerStyle = RoundedCornerStyle.Continuous) : this(
        CornerSize(radius),
        CornerSize(radius),
        CornerSize(radius),
        CornerSize(radius),
        style,
    )

    override fun cornerRadii(size: Size, layoutDirection: LayoutDirection, density: Density): FloatArray {
        val maxRadius = size.minDimension / 2f
        val isLtr = layoutDirection == LayoutDirection.Ltr
        val tl = (if (isLtr) topStart else topEnd).toPx(size, density).fastCoerceAtMost(maxRadius)
        val tr = (if (isLtr) topEnd else topStart).toPx(size, density).fastCoerceAtMost(maxRadius)
        val br = (if (isLtr) bottomEnd else bottomStart).toPx(size, density).fastCoerceAtMost(maxRadius)
        val bl = (if (isLtr) bottomStart else bottomEnd).toPx(size, density).fastCoerceAtMost(maxRadius)
        return floatArrayOf(tl, tr, br, bl)
    }

    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection,
    ): Outline {
        if (topStart + topEnd + bottomEnd + bottomStart == 0f) {
            return Outline.Rectangle(size.toRect())
        }
        val isLtr = layoutDirection == LayoutDirection.Ltr
        val tl = if (isLtr) topStart else topEnd
        val tr = if (isLtr) topEnd else topStart
        val br = if (isLtr) bottomEnd else bottomStart
        val bl = if (isLtr) bottomStart else bottomEnd
        if (style == RoundedCornerStyle.Circular) {
            return Outline.Rounded(
                RoundRect(
                    rect = size.toRect(),
                    topLeft = CornerRadius(tl),
                    topRight = CornerRadius(tr),
                    bottomRight = CornerRadius(br),
                    bottomLeft = CornerRadius(bl),
                ),
            )
        }
        return Outline.Generic(continuousRoundRectPath(size.width, size.height, tl, tr, br, bl))
    }

    override fun copy(
        topStart: CornerSize,
        topEnd: CornerSize,
        bottomEnd: CornerSize,
        bottomStart: CornerSize,
    ): RoundedRectangle = RoundedRectangle(topStart, topEnd, bottomEnd, bottomStart, style)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RoundedRectangle) return false
        return topStart == other.topStart &&
            topEnd == other.topEnd &&
            bottomEnd == other.bottomEnd &&
            bottomStart == other.bottomStart &&
            style == other.style
    }

    override fun hashCode(): Int {
        var r = topStart.hashCode()
        r = 31 * r + topEnd.hashCode()
        r = 31 * r + bottomEnd.hashCode()
        r = 31 * r + bottomStart.hashCode()
        r = 31 * r + style.hashCode()
        return r
    }
}

@Immutable
class CapsuleShape(
    val style: RoundedCornerStyle = RoundedCornerStyle.Continuous,
) : CornerBasedShape(CornerSize(50), CornerSize(50), CornerSize(50), CornerSize(50)), RoundedRectangularShape {

    override fun cornerRadii(size: Size, layoutDirection: LayoutDirection, density: Density): FloatArray {
        val r = size.minDimension / 2f
        return floatArrayOf(r, r, r, r)
    }

    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection,
    ): Outline {
        val r = size.minDimension / 2f
        if (r <= 0f) return Outline.Rectangle(size.toRect())
        if (style == RoundedCornerStyle.Circular || size.width == size.height) {
            return Outline.Rounded(RoundRect(size.toRect(), CornerRadius(r)))
        }
        return Outline.Generic(continuousRoundRectPath(size.width, size.height, r, r, r, r))
    }

    override fun copy(
        topStart: CornerSize,
        topEnd: CornerSize,
        bottomEnd: CornerSize,
        bottomStart: CornerSize,
    ): CornerBasedShape = RoundedRectangle(topStart, topEnd, bottomEnd, bottomStart, style)

    override fun equals(other: Any?): Boolean = other is CapsuleShape && other.style == style
    override fun hashCode(): Int = style.hashCode()
}

val Capsule: CapsuleShape = CapsuleShape(RoundedCornerStyle.Continuous)

fun Capsule(style: RoundedCornerStyle = RoundedCornerStyle.Continuous): CapsuleShape =
    if (style == RoundedCornerStyle.Continuous) Capsule else CapsuleShape(style)

/**
 * Apple G2 连续曲率（超椭圆近似）圆角矩形路径：
 * 相比普通圆弧略微拉长切线过渡段，消除圆角与直边交界处的曲率跳变。
 */
private fun continuousRoundRectPath(
    w: Float,
    h: Float,
    tlIn: Float,
    trIn: Float,
    brIn: Float,
    blIn: Float,
): Path {
    val maxR = min(w, h) / 2f
    val tl = tlIn.coerceIn(0f, maxR)
    val tr = trIn.coerceIn(0f, maxR)
    val br = brIn.coerceIn(0f, maxR)
    val bl = blIn.coerceIn(0f, maxR)
    // 超椭圆平滑延伸因子（在保证不超过边长一半的前提下平滑过渡曲率）
    fun ext(r: Float, avail: Float): Float = (r * 1.28f).coerceAtMost(avail)
    val k = 0.5522848f
    return Path().apply {
        val tlX = ext(tl, w / 2f)
        val tlY = ext(tl, h / 2f)
        val trX = ext(tr, w / 2f)
        val trY = ext(tr, h / 2f)
        val brX = ext(br, w / 2f)
        val brY = ext(br, h / 2f)
        val blX = ext(bl, w / 2f)
        val blY = ext(bl, h / 2f)

        moveTo(tlX, 0f)
        lineTo(w - trX, 0f)
        if (tr > 0f) {
            cubicTo(w - trX + tr * k, 0f, w, trY - tr * k, w, trY)
        }
        lineTo(w, h - brY)
        if (br > 0f) {
            cubicTo(w, h - brY + br * k, w - brX + br * k, h, w - brX, h)
        }
        lineTo(blX, h)
        if (bl > 0f) {
            cubicTo(blX - bl * k, h, 0f, h - blY + bl * k, 0f, h - blY)
        }
        lineTo(0f, tlY)
        if (tl > 0f) {
            cubicTo(0f, tlY - tl * k, tlX - tl * k, 0f, tlX, 0f)
        }
        close()
    }
}
