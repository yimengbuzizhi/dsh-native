package xin.dshaa.ui.design.glass

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sign

object BackdropTurns {
    var count by mutableIntStateOf(0)
        private set

    @Volatile
    var toDark: Boolean? = null
        private set

    fun bump(toDark: Boolean? = null) {
        this.toDark = toDark
        count++
    }
}

@Stable
class GlassLuminance internal constructor(initial: Float, internal val layer: GraphicsLayer, private val once: Boolean = false) {
    private val anim = Animatable(initial)
    private var recorded = false

    @Volatile
    private var records = 0

    val value: Float get() = anim.value

    private val busyAnim = Animatable(0f)
    val busy: Float get() = if (GlassSettings.adaptive) busyAnim.value else 0f

    @Volatile
    var rows: FloatArray? = null
        private set

    var onLight by mutableStateOf(initial > 0.5f)
        private set

    var measured by mutableStateOf(false)
        private set

    internal val recorder: DrawScope.(DrawScope.() -> Unit) -> Unit = { drawBackdrop ->
        drawBackdrop()
        val w = (size.width / DOWN).toInt().coerceAtLeast(1)
        val h = (size.height / DOWN).toInt().coerceAtLeast(1)
        layer.record(IntSize(w, h)) {
            scale(1f / DOWN, 1f / DOWN, pivot = Offset.Zero) { drawBackdrop() }
        }
        recorded = true
        records++
    }

    internal suspend fun run() = coroutineScope {
        val px = IntArray(SAMPLES * SAMPLES)
        var waited = 0
        var read = -1
        var burst = 0
        while (true) {
            if (once && measured) {
                if (burst == 0) {
                    val seen = BackdropTurns.count
                    snapshotFlow { BackdropTurns.count }.first { it != seen }
                    BackdropTurns.toDark?.let { dark ->
                        val guess = if (dark) TURN_DARK else TURN_LIGHT
                        if ((anim.targetValue > 0.5f) == dark) {
                            onLight = !dark
                            launch { anim.animateTo(guess, tween(TURN_MS, easing = FastOutSlowInEasing)) }
                        }
                    }
                    burst = 8
                    delay(16)
                } else {
                    burst--
                    delay(40)
                }
            }
            if (!once && measured && records == read) {
                delay(SAMPLE_INTERVAL_MS)
                continue
            }
            if (!recorded) {
                if (!measured && ++waited > 12) measured = true
                delay(16)
                continue
            }
            read = records
            val stats = withContext(Dispatchers.Default) {
                runCatching {
                    val full = layer.toImageBitmap().asAndroidBitmap()
                    val small = Bitmap.createScaledBitmap(full, SAMPLES, SAMPLES, true).copy(Bitmap.Config.ARGB_8888, false)
                    small.getPixels(px, 0, SAMPLES, 0, 0, SAMPLES, SAMPLES)
                    backdropStats(px, SAMPLES)
                }.getOrNull()
            }
            val lum = stats?.luminance
            if (stats != null && (!once || !measured || (lum != null && abs(lum - anim.targetValue) > 0.3f))) rows = stats.rows
            val turned = once && measured && lum != null && abs(lum - anim.targetValue) > 0.3f
            if (stats != null && (!once || !measured || turned) && abs(stats.busy - busyAnim.targetValue) > 0.15f) {
                if (!measured) busyAnim.snapTo(stats.busy) else launch { busyAnim.animateTo(stats.busy, tween(if (turned) TURN_MS else 420)) }
            }
            if (lum == null && !measured && ++waited > 12) measured = true
            if (lum != null) {
                onLight = when {
                    !measured || turned -> lum > 0.5f
                    once -> onLight
                    lum > 0.56f -> true
                    lum < 0.44f -> false
                    else -> onLight
                }
                if (!measured) {
                    anim.snapTo(lum)
                    measured = true
                } else if (turned) {
                    launch { anim.animateTo(lum, tween(TURN_MS, easing = FastOutSlowInEasing)) }
                } else if (!once && abs(lum - anim.targetValue) > 0.07f) {
                    anim.animateTo(lum, tween(420))
                }
            }
            if (!once) delay(SAMPLE_INTERVAL_MS) else if (!measured) delay(16)
        }
    }

    private companion object {
        const val DOWN = 8f
        const val SAMPLES = 12
        const val SAMPLE_INTERVAL_MS = 220L
        const val TURN_MS = 200
        const val TURN_DARK = 0.12f
        const val TURN_LIGHT = 0.88f
    }
}

internal class BackdropStats(val luminance: Float, val busy: Float, val rows: FloatArray = FloatArray(0))

internal fun backdropStats(px: IntArray, side: Int): BackdropStats? {
    fun drawn(c: Int) = (c ushr 24) >= 8
    fun lum(c: Int) = (0.2126 * ((c shr 16) and 0xFF) + 0.7152 * ((c shr 8) and 0xFF) + 0.0722 * (c and 0xFF)) / 255.0
    var sum = 0.0
    var n = 0
    var step = 0.0
    var pairs = 0
    val rowSum = DoubleArray(side)
    val rowN = IntArray(side)
    for (y in 0 until side) for (x in 0 until side) {
        val c = px[y * side + x]
        if (!drawn(c)) continue
        val l = lum(c)
        sum += l
        n++
        rowSum[y] += l
        rowN[y]++
        if (x + 1 < side) px[y * side + x + 1].let { if (drawn(it)) { step += abs(lum(it) - l); pairs++ } }
        if (y + 1 < side) px[(y + 1) * side + x].let { if (drawn(it)) { step += abs(lum(it) - l); pairs++ } }
    }
    if (n == 0) return null
    val texture = if (pairs == 0) 0.0 else step / pairs
    val mean = (sum / n).toFloat()
    val rows = FloatArray(side) { if (rowN[it] == 0) mean else (rowSum[it] / rowN[it]).toFloat() }
    return BackdropStats(mean, ((texture - BusyFrom) / (BusyTo - BusyFrom)).toFloat().coerceIn(0f, 1f), rows)
}

private const val BusyFrom = 0.06
private const val BusyTo = 0.15

@Composable
fun rememberGlassLuminance(enabled: Boolean = GlassSettings.adaptive, once: Boolean = false): GlassLuminance? {
    if (!enabled || solidGlass) return null
    val layer = rememberGraphicsLayer()
    val dark = clear.dark
    val screen = LocalScreenInk.current
    val state = remember(layer) { GlassLuminance(screen?.frame?.average() ?: if (dark) 0.14f else 0.86f, layer, once) }
    LaunchedEffect(state) { state.run() }
    return state
}

val LocalMenuInk = compositionLocalOf { Color.Unspecified }

@Composable
fun adaptiveInk(luminance: GlassLuminance?, fallback: Color): Color {
    if (luminance == null) return fallback
    val target = if (luminance.onLight) InkOnLight else Color.White
    val ink by animateColorAsState(target, tween(220), label = "adaptiveGlassInk")
    return ink
}

private fun signed(luminance: Float): Float = (luminance * 2f - 1f).let { sign(it) * it * it }

fun BackdropEffectScope.adaptiveGlassEffects(
    style: GlassStyle,
    luminance: Float,
    blurPx: Float,
    refractionHeightPx: Float,
    refractionAmountPx: Float,
    busy: Float = 0f,
) {
    val l = signed(luminance.coerceIn(0f, 1f))
    colorControls(
        brightness = (if (l > 0f) lerp(0.08f, 0.42f, l) else lerp(0.08f, -0.2f, -l)) + style.brightness,
        contrast = if (l > 0f) lerp(1f, 0.25f, l) else 1f,
        saturation = style.saturation,
    )
    blur(blurPx * style.blur * (if (l > 0f) lerp(1f, 1.5f, l) else lerp(1f, 0.6f, -l)) * (1f + 0.6f * busy.coerceIn(0f, 1f)))
    pageLift(pageLiftAmount(luminance, busy))
    lens(
        refractionHeightPx * style.refractionHeight,
        refractionAmountPx * style.refractionAmount,
        depthEffect = style.depthEffect,
        chromaticAberration = style.chromaticAberration,
    )
}

val GlassStyle.adaptiveBase: GlassStyle get() = copy(blur = 1f, saturation = 1.5f, brightness = 0f, tint = 1f)

fun adaptiveWash(luminance: Float, busy: Float = 0f): Color {
    val l = signed(luminance.coerceIn(0f, 1f))
    val b = busy.coerceIn(0f, 1f)
    return if (l >= 0f) Color.White.copy(alpha = lerp(lerp(0.10f, 0.30f, l), 0.68f, b))
    else Color.Black.copy(alpha = lerp(lerp(0.10f, 0.34f, -l), 0.60f, b))
}

fun BackdropEffectScope.pageLift(amount: Float) {
    val a = amount.coerceIn(0f, 1f)
    if (a <= 0.01f) return
    val contrast = lerp(1f, 0.5f, a)
    colorControls(brightness = 0.5f * (1f - contrast) + 0.03f * a, contrast = contrast)
}

fun pageLiftAmount(luminance: Float, busy: Float): Float =
    ((luminance - 0.55f) / 0.3f).coerceIn(0f, 1f) * busy.coerceIn(0f, 1f)

fun lightEdge(luminance: Float): Color {
    val a = ((luminance - 0.6f) / 0.25f).coerceIn(0f, 1f) * 0.14f
    return if (a <= 0.005f) Color.Unspecified else Color.Black.copy(alpha = a)
}

@Composable
fun menuMaxHeight(designed: Dp): Dp =
    minOf(designed, (LocalConfiguration.current.screenHeightDp * 0.72f).dp)

fun adaptiveEdge(luminance: Float): Color = if (GlassSettings.adaptive) lightEdge(luminance) else Color.Unspecified

fun DrawScope.drawGlassEdge(shape: Shape, edge: Color) {
    if (edge == Color.Unspecified || edge.alpha <= 0f) return
    drawOutline(shape.createOutline(size, layoutDirection, this), edge, style = Stroke(2.dp.toPx()))
}

internal fun DrawScope.evenOutBands(lm: GlassLuminance, strength: Float = 1f) {
    val rows = lm.rows ?: return
    if (rows.isEmpty() || strength <= 0f) return
    val light = lm.onLight
    val mean = lm.value
    val h = size.height / rows.size
    for (i in rows.indices) {
        val d = if (light) mean - rows[i] else rows[i] - mean
        if (d <= 0.12f) continue
        val a = ((d - 0.12f) * 1.5f * strength).coerceIn(0f, 0.8f)
        drawRect(
            if (light) Color.White.copy(alpha = a) else Color.Black.copy(alpha = a),
            topLeft = Offset(0f, i * h),
            size = Size(size.width, h + 1f),
        )
    }
}
