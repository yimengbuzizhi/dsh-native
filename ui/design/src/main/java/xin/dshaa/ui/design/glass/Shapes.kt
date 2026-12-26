package xin.dshaa.ui.design.glass

import androidx.compose.ui.unit.Dp
import com.kyant.shapes.RoundedCornerStyle

/** 硬件快速裁切圆角胶囊（列表滚动/动画安全，避免连续角软件路径光栅化）。 */
val Capsule = com.kyant.shapes.Capsule(RoundedCornerStyle.Circular)

/** 硬件快速裁切圆角矩形。 */
fun RoundedRectangle(radius: Dp) = com.kyant.shapes.RoundedRectangle(radius, RoundedCornerStyle.Circular)

/** 苹果超椭圆连续圆角（仅用于静态图层/顶栏/固定胶囊）。 */
fun Squircle(radius: Dp) = com.kyant.shapes.RoundedRectangle(radius, RoundedCornerStyle.Continuous)
