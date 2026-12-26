package xin.dshaa.ui.design.glass

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 液态玻璃呼吸花瓣加载指示器（纯 Canvas 无额外依赖，旋转与花瓣呼吸变形同步驱动）。
 */
@Composable
fun GlassLoader(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    color: Color = Candy.Sky,
) {
    val transition = rememberInfiniteTransition(label = "glass-loader")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
        label = "angle",
    )
    val morph by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = Fluid.Soft), RepeatMode.Reverse),
        label = "morph",
    )
    val c = clear
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val r = this.size.minDimension * 0.36f
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val lobes = 4
            val amp = 0.14f + 0.10f * morph
            val steps = 64
            val path = Path()
            for (i in 0..steps) {
                val theta = (i.toFloat() / steps) * (2.0 * PI).toFloat()
                val rad = r * (1f + amp * sin(lobes * theta + morph * PI.toFloat()))
                val x = cx + rad * cos(theta)
                val y = cy + rad * sin(theta)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            rotate(angle, pivot = Offset(cx, cy)) {
                drawPath(
                    path = path,
                    brush = Brush.linearGradient(
                        listOf(color, color.copy(alpha = if (c.dark) 0.55f else 0.72f)),
                        start = Offset(cx - r, cy - r),
                        end = Offset(cx + r, cy + r),
                    ),
                )
            }
        }
    }
}
