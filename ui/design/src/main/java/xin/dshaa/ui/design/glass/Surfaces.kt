package xin.dshaa.ui.design.glass

import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur

/** 纯净实底模式或系统「降低透明度」下绘制不透明实体表面。 */
val solidGlass: Boolean
    @Composable get() = clear.clean || GlassSettings.reduceTransparency

@Composable
internal fun Modifier.cleanFloatingSurface(shape: Shape, strongestAtTop: Boolean = false): Modifier {
    val panel = clear.solidPanel
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return clip(shape).background(panel)
    }
    val mask = remember(strongestAtTop) {
        val light = Color.Black.copy(alpha = 0.12f)
        val stops = if (strongestAtTop) listOf(Color.Black, light) else listOf(light, Color.Black)
        Brush.verticalGradient(stops)
    }
    return drawBackdrop(
        backdrop = LocalBackdrop.current,
        shape = { shape },
        effects = { blur(14.dp.toPx()) },
        onDrawBackdrop = { draw ->
            draw()
            drawRect(mask, blendMode = BlendMode.DstIn)
        },
        highlight = null,
        shadow = null,
    ).background(panel.copy(alpha = 0.82f), shape)
}

@Composable
fun Modifier.glass(
    shape: Shape,
    wash: Color = clear.glass,
    blur: Dp = 8.dp,
    lensHeight: Dp = 16.dp,
    lensAmount: Dp = 24.dp,
    styleOverride: GlassStyle? = null,
    luminance: GlassLuminance? = null,
    dim: Color = Color.Unspecified,
    assist: GlassLuminance? = null,
): Modifier {
    if (solidGlass) return clip(shape).background(clear.solidPanel)
    val clearDark = clear.dark
    val backdrop = LocalBackdrop.current
    val style = styleOverride ?: GlassSettings.style
    if (luminance != null) {
        return drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            shadow = null,
            effects = { adaptiveGlassEffects(style, luminance.value, blur.toPx(), lensHeight.toPx(), lensAmount.toPx(), busy = luminance.busy) },
            highlight = { glassHighlight(style) },
            onDrawBackdrop = luminance.recorder,
            onDrawSurface = {
                drawRect(adaptiveWash(luminance.value, luminance.busy).glassTint(style))
                drawGlassEdge(shape, adaptiveEdge(luminance.value))
            },
        )
    }
    val around = rememberSurroundLuminance()
    if (around != null && styleOverride == null) {
        val base = style.adaptiveBase
        return then(around.modifier).drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            shadow = null,
            effects = { adaptiveGlassEffects(base, around.value, blur.toPx(), lensHeight.toPx(), lensAmount.toPx()) },
            highlight = { glassHighlight(base) },
            onDrawSurface = {
                if (wash.isSpecified) drawRect(wash)
                if (dim.isSpecified) drawRect(dim)
            },
        )
    }
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        shadow = null,
        effects = {
            glassEffects(style, blur.toPx(), lensHeight.toPx(), lensAmount.toPx())
            if (assist != null && assist.busy > 0.01f) {
                blur(18.dp.toPx() * assist.busy)
                pageLift(pageLiftAmount(assist.value, assist.busy))
            }
        },
        highlight = { glassHighlight(style) },
        onDrawBackdrop = assist?.recorder ?: { it() },
        onDrawSurface = {
            if (wash.isSpecified) drawRect(wash.glassTint(style))
            if (dim.isSpecified) drawRect(dim)
            if (assist != null && assist.busy > 0.01f) {
                drawRect(if (clearDark) Color.Black else Color.White, alpha = 0.35f * assist.busy)
            }
        },
    )
}

@Composable
fun glassDim(heavy: Boolean = false): Color {
    val k = if (GlassSettings.wallpaper == Wallpaper.Custom) 1f else 0.42f * GlassSettings.style.tint.coerceIn(0.5f, 1.8f)
    return if (clear.dark) Color(0xFF0B0F1A).copy(alpha = (if (heavy) 0.50f else 0.36f) * k)
    else Color.White.copy(alpha = (if (heavy) 0.58f else 0.42f) * k)
}

@Composable
fun GlassListPanel(modifier: Modifier = Modifier, shape: Shape = RoundedRectangle(26.dp), content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.wash(shape), content = content)
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedRectangle(26.dp),
    wash: Color = clear.glass,
    blur: Dp = 8.dp,
    styleOverride: GlassStyle? = null,
    luminance: GlassLuminance? = null,
    assist: GlassLuminance? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 不在 GlassCard 内部重复套 layerBackdrop(layer) + glass()：
    // 避免与外层 GlassStage 的 screensLayer 形成嵌套 GraphicsLayer.record() 重入崩溃，并显著降低渲染开销。
    Box(modifier) {
        Box(
            Modifier
                .matchParentSize()
                .glass(shape, wash, blur, styleOverride = styleOverride, luminance = luminance, assist = assist)
                .clip(shape),
        )
        Column(content = content)
    }
}

@Composable
fun GlassHost(
    modifier: Modifier = Modifier,
    paint: @Composable BoxScope.() -> Unit,
    opaque: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val below = LocalBackdrop.current
    val layer = rememberLayerBackdrop()
    val combined = if (opaque) layer else rememberCombinedBackdrop(below, layer)
    Box(modifier) {
        Box(Modifier.matchParentSize().layerBackdrop(layer), content = paint)
        CompositionLocalProvider(LocalBackdrop provides combined) { content() }
    }
}

@Composable
fun Modifier.wash(shape: Shape = RoundedRectangle(26.dp), tint: Color = clear.glass): Modifier =
    glass(shape, wash = tint, blur = 20.dp, lensHeight = 14.dp, lensAmount = 20.dp, dim = glassDim(heavy = true)).clip(shape)

@Composable
fun Modifier.flatWash(shape: Shape = RoundedRectangle(20.dp), tint: Color = clear.glass): Modifier {
    if (solidGlass) return clip(shape).background(clear.solidPanel)
    val dark = clear.dark
    val rimTop = Color.White.copy(alpha = if (dark) 0.16f else 0.70f)
    val rimBottom = Color.White.copy(alpha = if (dark) 0.03f else 0.18f)
    return clip(shape)
        .background(tint.glassTint(GlassSettings.style))
        .border(1.dp, Brush.verticalGradient(listOf(rimTop, rimBottom)), shape)
}

@Composable
fun washPanel(): Modifier = Modifier.wash(RoundedRectangle(20.dp))

@Composable
fun WashPanel(modifier: Modifier = Modifier, shape: Shape = RoundedRectangle(24.dp), content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.wash(shape), content = content)
}

@Composable
fun GlassPanel(modifier: Modifier = Modifier, shape: Shape = RoundedRectangle(26.dp), wash: Color = clear.glass, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.glass(shape, wash), content = content)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressable(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    pressedScale: Float = Fluid.PressedScale,
    role: Role = Role.Button,
    enabled: Boolean = true,
    feel: Feel? = Feel.Tap,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val jelly = rememberJellyPress(source, pressedScale)
    val haptics = LocalHaptics.current
    return graphicsLayer {
        scaleX = jelly.scale
        scaleY = jelly.scale
    }.focusRing(source).combinedClickable(
        interactionSource = source,
        indication = null,
        enabled = enabled,
        role = role,
        onClick = { if (feel != null) haptics?.play(feel); onClick() },
        onLongClick = onLongClick?.let { l -> { haptics?.play(Feel.Bloom); jelly.rest(); l() } },
    )
}

@Composable
fun Modifier.focusRing(source: MutableInteractionSource, corner: Dp = 12.dp): Modifier {
    val focused by source.collectIsFocusedAsState()
    if (!focused) return this
    val ring = Candy.Sky
    return drawWithContent {
        drawContent()
        val w = 2.dp.toPx()
        drawRoundRect(
            ring,
            topLeft = Offset(w / 2, w / 2),
            size = Size(size.width - w, size.height - w),
            cornerRadius = CornerRadius(minOf(corner.toPx(), size.minDimension / 2)),
            style = Stroke(w),
        )
    }
}

@Composable
fun GlassIcon(icon: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = Color.Unspecified) {
    val ink = when {
        tint.isSpecified -> tint
        LocalGlassInk.current.isSpecified -> LocalGlassInk.current
        else -> clear.ink
    }
    Icon(icon, contentDescription, modifier, tint = ink)
}

fun Modifier.scrollEdgeFade(state: ScrollState, length: Dp = 24.dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val f = (length.toPx() / size.height).coerceIn(0f, 0.5f)
        val top = state.canScrollBackward
        val bottom = state.canScrollForward
        if (f <= 0f || (!top && !bottom)) return@drawWithContent
        drawRect(
            Brush.verticalGradient(
                0f to (if (top) Color.Transparent else Color.Black),
                f to Color.Black,
                1f - f to Color.Black,
                1f to (if (bottom) Color.Transparent else Color.Black),
            ),
            blendMode = BlendMode.DstIn,
        )
    }

@Composable
fun Modifier.fadingVerticalScroll(): Modifier {
    val state = rememberScrollState()
    return scrollEdgeFade(state).then(Modifier.verticalScroll(state))
}
