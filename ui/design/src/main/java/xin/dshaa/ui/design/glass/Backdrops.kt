package xin.dshaa.ui.design.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntSize
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch

/** 当前玻璃表面所能折射到的底层画布（由下层舞台自动注入）。 */
val LocalBackdrop = staticCompositionLocalOf<Backdrop> { emptyBackdrop() }

/** 标记当前子树是否位于真实的 [GlassStage] 之内，供旧 `liquidGlass` 桥接判断。 */
val LocalHasGlassStage = staticCompositionLocalOf { false }

/**
 * 局部玻璃层：将 [content] 录制到独立 [LayerBackdrop]，使 [above] 中的玻璃可以折射 [content] 与更下层。
 */
@Composable
fun GlassLayer(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
    above: @Composable BoxScope.() -> Unit,
) {
    val below = LocalBackdrop.current
    val layer = rememberLayerBackdrop()
    val combined = rememberCombinedBackdrop(below, layer)
    Box(modifier) {
        Box(Modifier.matchParentSize().layerBackdrop(layer), content = content)
        CompositionLocalProvider(LocalBackdrop provides combined) { Box(Modifier.matchParentSize(), content = above) }
    }
}

/** 不同页面的极光壁纸光斑构图（切页时 900ms 丝滑漂移）。 */
data class AuroraMood(val blobs: List<Offset>, val radius: Float = 0.62f)

object AuroraMoods {
    val Chat = AuroraMood(listOf(Offset(0.04f, 0.56f), Offset(0.96f, 0.42f), Offset(0.92f, 0.08f), Offset(0.48f, 1.06f), Offset(0.18f, -0.04f)), 0.66f)
    val Desk = Chat
    val Plugins = AuroraMood(listOf(Offset(0.90f, 0.24f), Offset(0.10f, 0.66f), Offset(0.04f, 0.06f), Offset(0.80f, 1.04f), Offset(0.45f, -0.06f)), 0.64f)
    val Tools = Plugins
    val Settings = AuroraMood(listOf(Offset(0.14f, 0.16f), Offset(0.94f, 0.84f), Offset(0.98f, 0.28f), Offset(0.12f, 1.00f), Offset(0.60f, 0.02f)), 0.58f)
    val Sessions = AuroraMood(listOf(Offset(0.10f, 0.30f), Offset(0.90f, 0.70f), Offset(0.85f, 0.02f), Offset(0.22f, 1.05f), Offset(0.60f, -0.08f)), 0.60f)
    val Files = Sessions
    val Memory = AuroraMood(listOf(Offset(0.06f, 0.84f), Offset(0.62f, 0.36f), Offset(0.94f, 0.20f), Offset(0.40f, 1.08f), Offset(0.12f, 0.00f)), 0.68f)
    val Welcome = AuroraMood(listOf(Offset(0.02f, 0.36f), Offset(0.90f, 0.58f), Offset(0.94f, 0.14f), Offset(0.32f, 1.04f), Offset(0.50f, 0.02f)), 0.72f)
}

private val OffsetPairConverter = TwoWayConverter<Pair<Offset, Offset>, AnimationVector4D>(
    { (a, b) -> AnimationVector4D(a.x, a.y, b.x, b.y) },
    { v -> Offset(v.v1, v.v2) to Offset(v.v3, v.v4) },
)

/**
 * 极简克制背景画布（去掉花哨的炫彩流光与彩色光球）：
 * - Aurora（极简素雅）：柔和中性竖向微渐变，让液态玻璃呈现通透清晰的材质层级；
 * - Liquid（纯净素底）：单一干净中性纯色底面，零干扰；
 * - Custom（相册自定义）：用户自选壁纸，暗色主题下自动柔和压暗保障文字对比度。
 */
@Composable
fun Aurora(mood: AuroraMood, modifier: Modifier = Modifier) {
    val colors = clear
    if (colors.clean || GlassSettings.wallpaper == Wallpaper.Liquid) {
        Spacer(modifier.fillMaxSize().background(colors.desk))
        return
    }
    val custom = GlassSettings.customWallpaper
    if (GlassSettings.wallpaper == Wallpaper.Custom && custom != null) {
        val dark = colors.dark
        Image(
            custom,
            null,
            modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.Low,
        )
        val shade = GlassSettings.customShade(dark)
        if (shade > 0f) Spacer(modifier.fillMaxSize().background(Color.Black.copy(alpha = shade)))
        return
    }
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(colors.wall)))
}

@Stable
class GlassOverlayHost {
    internal val entries = mutableStateListOf<OverlayEntry>()
    internal var originInWindow by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(IntSize.Zero)
        internal set

    var stillHolds by mutableStateOf(0)

    internal fun register(entry: OverlayEntry) {
        entries.removeAll { it.key === entry.key }
        entries.add(entry)
    }

    internal fun unregister(key: Any) {
        val e = entries.firstOrNull { it.key === key } ?: return
        if (e.animatesOut) e.leaving = true else entries.remove(e)
    }

    internal fun remove(key: Any) {
        entries.removeAll { it.key === key }
    }

    fun windowToLocal(point: Offset): Offset = point - originInWindow
}

internal class OverlayEntry(val key: Any, val animatesOut: Boolean, val content: @Composable BoxScope.() -> Unit) {
    var leaving by mutableStateOf(false)
}

@Stable
class OverlayPresence internal constructor(private val host: GlassOverlayHost, private val entry: OverlayEntry) {
    val leaving: Boolean get() = entry.leaving
    fun done() = host.remove(entry.key)
}

val LocalOverlayPresence = staticCompositionLocalOf<OverlayPresence?> { null }
val LocalGlassOverlayHost = staticCompositionLocalOf<GlassOverlayHost?> { null }

@Composable
fun GlassOverlayLayer(host: GlassOverlayHost, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().onGloballyPositioned {
            host.originInWindow = it.positionInWindow()
            host.size = it.size
        },
    ) {
        host.entries.forEach { entry ->
            key(entry.key) {
                val presence = remember(entry) { OverlayPresence(host, entry) }
                CompositionLocalProvider(LocalOverlayPresence provides presence) { entry.content(this) }
                if (entry.leaving) {
                    Box(
                        Modifier.matchParentSize().pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun GlassOverlay(animatesOut: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val host = LocalGlassOverlayHost.current ?: return
    val latest by rememberUpdatedState(content)
    val key = remember { Any() }
    DisposableEffect(host, key) {
        host.register(OverlayEntry(key, animatesOut) { latest() })
        onDispose { host.unregister(key) }
    }
}

@Composable
fun rememberOverlayAppear(
    enter: androidx.compose.animation.core.AnimationSpec<Float> = Fluid.rise(),
    exit: androidx.compose.animation.core.AnimationSpec<Float> = Fluid.dismiss(),
): Animatable<Float, AnimationVector1D> {
    val presence = LocalOverlayPresence.current
    val a = remember { Animatable(0f) }
    val leaving = presence?.leaving == true
    LaunchedEffect(leaving) {
        if (!leaving) {
            a.animateTo(1f, enter)
        } else {
            a.animateTo(0f, exit)
            presence?.done()
        }
    }
    return a
}

/**
 * 四层液态玻璃合成舞台（wallpaper → screens → chrome → overlay）：
 * 每一层玻璃只折射位于它之下的实时画面；弹层出现时自动冻结底层纹理避免逐帧重复模糊。
 */
@Composable
fun GlassStage(
    wallpaper: @Composable BoxScope.() -> Unit,
    screens: @Composable BoxScope.() -> Unit,
    chrome: @Composable BoxScope.() -> Unit = {},
) {
    val provided = LocalGlassOverlayHost.current
    val host = provided ?: remember { GlassOverlayHost() }
    val wall = rememberLayerBackdrop()
    val screensLayer = rememberLayerBackdrop()
    val chromeLayer = rememberLayerBackdrop()
    val underChrome = rememberCombinedBackdrop(wall, screensLayer)
    val underOverlay = rememberCombinedBackdrop(underChrome, chromeLayer)
    CompositionLocalProvider(
        LocalGlassOverlayHost provides host,
        LocalHasGlassStage provides true,
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    compositingStrategy = if (host.entries.isEmpty() && host.stillHolds == 0) {
                        CompositingStrategy.Auto
                    } else {
                        CompositingStrategy.Offscreen
                    }
                },
            ) {
                Box(Modifier.fillMaxSize().layerBackdrop(wall), content = wallpaper)
                CompositionLocalProvider(LocalBackdrop provides wall) {
                    Box(Modifier.fillMaxSize().layerBackdrop(screensLayer), content = screens)
                }
            }
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    compositingStrategy = if (host.entries.isEmpty()) CompositingStrategy.Auto else CompositingStrategy.Offscreen
                },
            ) {
                CompositionLocalProvider(LocalBackdrop provides underChrome) {
                    Box(Modifier.fillMaxSize().layerBackdrop(chromeLayer), content = chrome)
                }
            }
            CompositionLocalProvider(LocalBackdrop provides underOverlay) { GlassOverlayLayer(host) }
        }
    }
}
