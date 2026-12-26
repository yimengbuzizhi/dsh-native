package xin.dshaa.ui.design.glass

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val MorphMenuRadius = 24.dp

/** 圆形液态玻璃按钮：点击后从按钮本体液态融胀为浮层菜单，关闭时融回圆形按钮。 */
@Composable
fun MorphButton(
    items: List<GlassMenuItem>,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = HeaderButtonSize,
    menuWidth: Dp = 236.dp,
    enabled: Boolean = true,
    surface: Color = Color.Unspecified,
    tint: Color = Color.Unspecified,
    icon: @Composable () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var up by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf(Rect.Zero) }
    GlassCircle(
        onClick = { if (enabled && !up) { open = true; up = true } },
        modifier = modifier.onGloballyPositioned { anchor = it.boundsInWindow() }.graphicsLayer { alpha = if (up) 0f else 1f },
        size = size,
        label = label,
        surface = surface,
        tint = tint,
    ) { icon() }
    if (up) MorphButtonSurface(anchor, open, onDismiss = { open = false }, onGone = { up = false }, items = items, menuWidth = menuWidth, icon = icon)
}

@Composable
fun MorphButtonSurface(
    anchor: Rect,
    open: Boolean,
    onDismiss: () -> Unit,
    onGone: () -> Unit,
    items: List<GlassMenuItem>,
    menuWidth: Dp = 236.dp,
    maxHeight: Dp = 480.dp,
    icon: (@Composable () -> Unit)? = null,
) = MorphButtonSurface(anchor, open, onDismiss, onGone, menuWidth, maxHeight, icon) { shut, choose ->
    var picked by remember { mutableStateOf(false) }
    MenuRows(items) { item -> if (!picked && !shut) { picked = true; choose(item.onClick) } }
}

@Composable
fun MorphButtonSurface(
    anchor: Rect,
    open: Boolean,
    onDismiss: () -> Unit,
    onGone: () -> Unit,
    menuWidth: Dp = 236.dp,
    maxHeight: Dp = 480.dp,
    icon: (@Composable () -> Unit)? = null,
    ghost: Boolean = false,
    body: @Composable ColumnScope.(shut: Boolean, choose: (() -> Unit) -> Unit) -> Unit,
) {
    val gone: () -> Unit = {
        if (MorphAnchors.active == anchor) MorphAnchors.active = null
        onGone()
    }
    val glyph: @Composable () -> Unit = icon ?: MorphAnchors.glyphAt(anchor) ?: {}
    val boundedMaxHeight = menuMaxHeight(maxHeight)
    if (!solidGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        LiquidMorphSurface(anchor, open, onDismiss, gone, menuWidth, boundedMaxHeight, glyph, ghost, body)
    } else {
        RectMorphSurface(anchor, open, onDismiss, gone, menuWidth, boundedMaxHeight, glyph, ghost, body)
    }
}

internal fun isMorphAnchor(anchor: Rect, density: Density): Boolean {
    val lo = with(density) { 24.dp.toPx() }
    val hi = with(density) { 72.dp.toPx() }
    return anchor.width in lo..hi && anchor.height in lo..hi && abs(anchor.width - anchor.height) <= anchor.width * 0.2f
}

object MorphAnchors {
    var active: Rect? by mutableStateOf(null)
    private val glyphs = HashMap<Long, @Composable () -> Unit>()
    private val tints = HashMap<Long, Color>()
    private val solids = HashSet<Long>()
    private val surrounds = HashMap<Long, SurroundLuminance>()

    private fun key(r: Rect): Long = (r.left.toInt().toLong() / 4 shl 32) or (r.top.toInt().toLong() / 4 and 0xffffffffL)

    internal fun register(r: Rect, glyph: @Composable () -> Unit) { glyphs[key(r)] = glyph }
    internal fun unregister(r: Rect) { glyphs.remove(key(r)) }
    internal fun shownAt(r: Rect) { if (active != r) active = r }
    internal fun glyphAt(r: Rect): (@Composable () -> Unit)? = glyphs[key(r)]

    internal fun setTint(r: Rect, tint: Color, solid: Boolean = false) {
        if (tint.isSpecified) tints[key(r)] = tint else tints.remove(key(r))
        if (solid && tint.isSpecified) solids.add(key(r)) else solids.remove(key(r))
    }

    internal fun solidAt(r: Rect): Boolean = key(r) in solids
    internal fun tintAt(r: Rect): Color? = tints[key(r)]
    internal fun setSurround(r: Rect, s: SurroundLuminance?) { if (s != null) surrounds[key(r)] = s else surrounds.remove(key(r)) }
    internal fun surroundAt(r: Rect): SurroundLuminance? = surrounds[key(r)]

    internal fun hides(r: Rect): Boolean {
        val a = active ?: return false
        return abs(a.left - r.left) < 3f && abs(a.top - r.top) < 3f && abs(a.width - r.width) < 3f
    }
}

@Composable
private fun RectMorphSurface(
    anchor: Rect,
    open: Boolean,
    onDismiss: () -> Unit,
    onGone: () -> Unit,
    menuWidth: Dp,
    maxHeight: Dp,
    icon: @Composable () -> Unit,
    ghost: Boolean,
    body: @Composable ColumnScope.(shut: Boolean, choose: (() -> Unit) -> Unit) -> Unit,
) {
    val gone by rememberUpdatedState(onGone)
    GlassOverlay(animatesOut = true) {
        val presence = LocalOverlayPresence.current
        val shut = !open || presence?.leaving == true
        DisposableEffect(Unit) { onDispose { gone() } }
        BackHandler(enabled = !shut, onBack = onDismiss)
        val host = LocalGlassOverlayHost.current ?: return@GlassOverlay
        val bars = WindowInsets.systemBars
        val view = LocalView.current
        val density = LocalDensity.current

        val drop = remember { Animatable(0f) }
        val wide = remember { Animatable(0f) }
        val tall = remember { Animatable(0f) }
        var chosenAction by remember { mutableStateOf<(() -> Unit)?>(null) }
        val runChosen = {
            val a = chosenAction
            chosenAction = null
            a?.invoke()
            Unit
        }
        val fade = remember { Animatable(1f) }
        val resized = windowResized()
        LaunchedEffect(resized) {
            if (resized) {
                fade.snapTo(0f)
                onDismiss()
            }
        }
        LaunchedEffect(shut) {
            if (!shut) {
                coroutineScope {
                    launch { drop.animateTo(1f, spring(maxOf(MotionSettings.damping(0.62f), 0.3f), MotionSettings.stiffness(318f), 0.0005f)) }
                    launch {
                        snapshotFlow { drop.value >= 0.45f }.first { it }
                        wide.animateTo(1f, spring(maxOf(MotionSettings.damping(0.58f), 0.3f), MotionSettings.stiffness(272f), 0.0005f))
                    }
                    launch {
                        snapshotFlow { wide.value >= 0.45f }.first { it }
                        tall.animateTo(1f, spring(maxOf(MotionSettings.damping(0.6f), 0.3f), MotionSettings.stiffness(181f), 0.0005f))
                    }
                }
            } else if (resized || (!ghost && MorphAnchors.glyphAt(anchor) == null)) {
                fade.animateTo(0f, tween(150))
                gone()
                presence?.done()
                runChosen()
            } else {
                coroutineScope {
                    launch { tall.animateTo(0f, spring(1f, MotionSettings.stiffness(469f), 0.0005f)) }
                    launch {
                        snapshotFlow { tall.value <= 0.4f }.first { it }
                        wide.animateTo(0f, spring(1f, MotionSettings.stiffness(393f), 0.0005f))
                    }
                    launch {
                        snapshotFlow { tall.value <= 0.05f && wide.value <= 0.4f }.first { it }
                        drop.animateTo(0f, spring(1f, MotionSettings.stiffness(423f), 0.0005f))
                    }
                }
                if (ghost) fade.animateTo(0f, tween(110))
                gone()
                presence?.done()
                runChosen()
            }
        }
        val peekPx = LocalContext.current.resources.displayMetrics.ydpi / 2.54f

        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss))
        val local = Rect(host.windowToLocal(anchor.topLeft), host.windowToLocal(anchor.bottomRight))
        val margin = with(density) { 12.dp.toPx() }
        val widthPx = with(density) { menuWidth.toPx() }
        var full by remember { mutableIntStateOf(0) }
        var fromRight by remember { mutableStateOf(true) }
        var fromBelow by remember { mutableStateOf(true) }
        val menuNow = if (full > 0) full.toFloat() else local.height
        val curW = lerp(local.width, widthPx, wide.value.coerceAtMost(MaxSwingWide))
        val curH = morphHeight(local.height, menuNow, peekPx, drop.value, if (full > 0) tall.value else 0f)
        val grown = ((curH - local.height) / (menuNow - local.height).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val radiusPx = min(min(curW, curH) / 2f, lerp(min(local.width, local.height) / 2f, with(density) { MorphMenuRadius.toPx() }, grown)).coerceAtLeast(0f)
        val shape = RoundedRectangle(with(density) { radiusPx.toDp() })
        val flow = sin(Math.PI.toFloat() * tall.value.coerceIn(0f, 1f)) +
            0.6f * sin(Math.PI.toFloat() * wide.value.coerceIn(0f, 1f)) +
            0.4f * sin(Math.PI.toFloat() * drop.value.coerceIn(0f, 1f))
        val corner = when {
            fromBelow && fromRight -> Alignment.TopEnd
            fromBelow -> Alignment.TopStart
            fromRight -> Alignment.BottomEnd
            else -> Alignment.BottomStart
        }
        val frost = lerp(2f, 14f, tall.value.coerceIn(0f, 1f)).dp
        val luminance = rememberGlassLuminance(enabled = true, once = true)
        val inkColor = adaptiveInk(luminance, clear.ink)
        Layout(
            content = {
                CompositionLocalProvider(LocalGlassInk provides inkColor, LocalMenuInk provides inkColor) {
                    Box(
                        Modifier
                            .graphicsLayer { alpha = fade.value }
                            .glass(shape, wash = Color.Transparent, blur = frost, lensHeight = (12f + 7f * flow).dp, lensAmount = (24f + 18f * flow).dp, luminance = luminance)
                            .clip(shape),
                    ) {
                        Box(
                            Modifier.align(corner)
                                .wrapContentSize(corner, unbounded = true)
                                .size(with(density) { local.width.toDp() }, with(density) { local.height.toDp() })
                                .graphicsLayer { alpha = (1f - drop.value / 0.5f).coerceIn(0f, 1f) },
                            contentAlignment = Alignment.Center,
                        ) { icon() }
                        Box(
                            Modifier.align(corner)
                                .wrapContentWidth(if (fromRight) Alignment.End else Alignment.Start, unbounded = true)
                                .wrapContentHeight(if (fromBelow) Alignment.Top else Alignment.Bottom, unbounded = true)
                                .width(menuWidth)
                                .onSizeChanged { full = it.height }
                                .graphicsLayer { alpha = ((tall.value - 0.25f) / 0.5f).coerceIn(0f, 1f) },
                        ) {
                            Column(Modifier.heightIn(max = maxHeight).fadingVerticalScroll()) {
                                Spacer(Modifier.height(6.dp))
                                body(shut) { action ->
                                    if (chosenAction == null) {
                                        chosenAction = action
                                        onDismiss()
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                            }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize().onGloballyPositioned { MorphAnchors.shownAt(anchor) },
        ) { measurables, constraints ->
            val origin = host.originInWindow
            val root = view.rootView
            val barTop = (bars.getTop(this) - origin.y).coerceAtLeast(0f)
            val barBottom = (bars.getBottom(this) - (root.height - origin.y - constraints.maxHeight)).coerceAtLeast(0f)
            val barLeft = (bars.getLeft(this, layoutDirection) - origin.x).coerceAtLeast(0f)
            val barRight = (bars.getRight(this, layoutDirection) - (root.width - origin.x - constraints.maxWidth)).coerceAtLeast(0f)
            val menuH = (if (full > 0) full else local.height.roundToInt()).toFloat()
            val right = local.center.x > constraints.maxWidth / 2f
            fromRight = right
            val below = local.top + menuH < constraints.maxHeight - barBottom - margin
            fromBelow = below
            val minX = barLeft + margin
            val maxX = (constraints.maxWidth - barRight - widthPx - margin).coerceAtLeast(minX)
            val minY = barTop + margin
            val maxY = (constraints.maxHeight - barBottom - menuH - margin).coerceAtLeast(minY)
            val endL = (if (right) local.right - widthPx else local.left).coerceIn(minX, maxX)
            val endT = (if (below) local.top else local.bottom - menuH).coerceIn(minY, maxY)
            val gw = wide.value.coerceAtMost(MaxSwingWide)
            val gh = if (full > 0) tall.value else 0f
            val l = lerp(local.left, endL, gw)
            val r = lerp(local.right, endL + widthPx, gw)
            val hNow = morphHeight(local.height, menuH, peekPx, drop.value, gh)
            val edgeT = lerp(local.top, endT, gw)
            val edgeB = lerp(local.bottom, endT + menuH, gw)
            val t = if (below) edgeT else edgeB - hNow
            val b = if (below) edgeT + hNow else edgeB
            val w = max(1, (r - l).roundToInt())
            val h = max(1, (b - t).roundToInt())
            val placeable = measurables.first().measure(Constraints.fixed(w, h))
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.place(IntOffset(l.roundToInt(), t.roundToInt()))
            }
        }
    }
}

@Composable
internal fun MorphMenuRow(item: GlassMenuItem, shut: Boolean, close: () -> Unit) {
    var chosen by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .pressable({
                if (!chosen && !shut) {
                    chosen = true
                    close()
                }
            })
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MenuRowFace(item)
    }
}

private fun morphHeight(button: Float, menu: Float, peek: Float, drop: Float, tall: Float): Float {
    val first = min(peek, (menu - button).coerceAtLeast(0f))
    val rest = (menu - button - first).coerceAtLeast(0f)
    return (button + first * drop.coerceAtMost(1.15f) + rest * tall.coerceAtMost(MaxSwingTall)).coerceAtLeast(1f)
}

private const val MaxSwingWide = 1.05f
private const val MaxSwingTall = 1.12f
