package xin.dshaa.ui.design.glass

import android.content.Context
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/**
 * 液态玻璃弹性物理配置（对应 Calm / Normal / Bouncy / Jelly 四档）。
 */
@Immutable
data class MotionStyle(
    val bounce: Float = 0.5f,
    val speed: Float = 1f,
    val press: Float = 1f,
    val wobble: Float = 1f,
    val stretch: Float = 1f,
    val bloom: Float = 1f,
) {
    companion object {
        val Normal = MotionStyle()
        val Calm = MotionStyle(bounce = 0.2f, speed = 1.45f, press = 0.6f, wobble = 0f, stretch = 0.5f, bloom = 0.5f)
        val Bouncy = MotionStyle(bounce = 0.75f, speed = 0.92f, press = 1.3f, wobble = 1.6f, stretch = 1.2f, bloom = 1.2f)
        val Jelly = MotionStyle(bounce = 0.95f, speed = 0.82f, press = 1.6f, wobble = 2.2f, stretch = 1.5f, bloom = 1.5f)
        val Presets = listOf(Calm, Normal, Bouncy, Jelly)
        val Default = Bouncy
    }
}

/** 三次贝塞尔转场曲线。 */
@Immutable
data class EaseCurve(val x1: Float, val y1: Float, val x2: Float, val y2: Float) {
    val easing: Easing get() = CubicBezierEasing(x1, y1, x2, y2)

    companion object {
        /** UIKit 抽屉曲线：极速起步 + 柔顺落位。 */
        val Drawer = EaseCurve(0.32f, 0.72f, 0f, 1f)
        val Standard = EaseCurve(0.4f, 0f, 0.2f, 1f)
        val Emphasized = EaseCurve(0.05f, 0.7f, 0.1f, 1f)
        val EaseInOut = EaseCurve(0.42f, 0f, 0.58f, 1f)
        val Linear = EaseCurve(0f, 0f, 1f, 1f)
        val Presets = listOf(Drawer, Standard, Emphasized, EaseInOut, Linear)
    }
}

object MotionSettings {
    private const val PREFS = "glass"

    var style: MotionStyle by mutableStateOf(MotionStyle.Default)
        private set

    var curve: EaseCurve by mutableStateOf(EaseCurve.Drawer)
        private set

    var duration: Float by mutableStateOf(1f)
        private set

    private var cachedCurve: EaseCurve? = null
    private var cachedEasing: Easing = EaseCurve.Drawer.easing

    val easing: Easing
        get() {
            val c = curve
            if (c != cachedCurve) {
                cachedCurve = c
                cachedEasing = c.easing
            }
            return cachedEasing
        }

    fun updateCurve(context: Context, c: EaseCurve, save: Boolean = true) {
        curve = c
        if (save) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("motion_curve", "${c.x1},${c.y1},${c.x2},${c.y2}")
                .apply()
        }
    }

    fun updateDuration(context: Context, d: Float) {
        duration = d
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putFloat("motion_duration", d).apply()
    }

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.getString("motion_curve", null)?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 }?.let {
            curve = EaseCurve(it[0], it[1], it[2], it[3])
        }
        duration = p.getFloat("motion_duration", 1f)
        val d = if (!p.contains("motion_bounce") && SystemAccessibility.animationsOff(context)) MotionStyle.Calm else MotionStyle.Default
        style = MotionStyle(
            bounce = p.getFloat("motion_bounce", d.bounce),
            speed = p.getFloat("motion_speed", d.speed),
            press = p.getFloat("motion_press", d.press),
            wobble = p.getFloat("motion_wobble", d.wobble),
            stretch = p.getFloat("motion_stretch", d.stretch),
            bloom = p.getFloat("motion_bloom", d.bloom),
        )
    }

    fun update(context: Context, s: MotionStyle) {
        style = s
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("motion_bounce", s.bounce)
            .putFloat("motion_speed", s.speed)
            .putFloat("motion_press", s.press)
            .putFloat("motion_wobble", s.wobble)
            .putFloat("motion_stretch", s.stretch)
            .putFloat("motion_bloom", s.bloom)
            .apply()
    }

    fun damping(designed: Float): Float = (designed * (1f + (0.5f - style.bounce) * 1.2f)).coerceIn(0.12f, 0.98f)

    fun stiffness(designed: Float): Float = designed * style.speed.coerceIn(0.4f, 2.5f)
}

/**
 * 屏幕转场、弹层、行按压的无过冲流体缓动。
 */
object Fluid {
    val Ease: Easing get() = MotionSettings.easing
    val Soft: Easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

    private fun ms(designed: Int): Int = (designed * MotionSettings.duration.coerceIn(0.3f, 3f)).roundToInt()

    fun <T> push(): TweenSpec<T> = tween(ms(420), easing = Ease)
    fun <T> pop(): TweenSpec<T> = tween(ms(360), easing = Ease)
    fun <T> rise(): TweenSpec<T> = tween(ms(400), easing = Ease)
    fun <T> dismiss(): TweenSpec<T> = tween(ms(260), easing = Ease)
    fun <T> sheetLeave(): TweenSpec<T> = tween(ms(240), easing = Leave)
    private val Leave: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.5f)
    fun <T> quick(): TweenSpec<T> = tween(ms(260), easing = Ease)
    fun <T> fade(): TweenSpec<T> = tween(ms(200), easing = Soft)
    fun <T> follow(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 520f)
    fun <T> pressIn(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 1800f)
    fun <T> pressOut(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 420f)
    const val PressedScale = 0.97f
}

/**
 * 液态玻璃控件弹簧系统（超高收敛精度 Rest = 0.0005f，杜绝回弹末端跳帧僵硬）。
 */
object GlassMotion {
    fun <T> settle(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)

    private const val Rest = 0.0005f

    fun unfold(): SpringSpec<Float> = spring(MotionSettings.damping(0.68f), MotionSettings.stiffness(420f), Rest)
    fun unfoldLag(): SpringSpec<Float> = spring(MotionSettings.damping(0.6f), MotionSettings.stiffness(340f), Rest)
    fun morph(): SpringSpec<Float> = spring(MotionSettings.damping(0.58f), MotionSettings.stiffness(420f), Rest)
    fun pop(): SpringSpec<Float> = spring(MotionSettings.damping(0.45f), MotionSettings.stiffness(500f), Rest)
    fun fold(): SpringSpec<Float> = spring(1f, MotionSettings.stiffness(900f), Rest)
    fun shape(): SpringSpec<Float> = spring(maxOf(MotionSettings.damping(0.6f), ShapeMinDamping), MotionSettings.stiffness(105f), Rest)
    fun shapeBack(): SpringSpec<Float> = spring(maxOf(MotionSettings.damping(0.62f), ShapeMinDamping), MotionSettings.stiffness(125f), Rest)
    private const val ShapeMinDamping = 0.46f

    fun morphOpen(): SpringSpec<Float> = spring(maxOf(MotionSettings.damping(0.6f), MorphMinDamping), MotionSettings.stiffness(150f), Rest)
    fun morphClose(): SpringSpec<Float> = spring(1f, MotionSettings.stiffness(150f), 0.01f)
    fun morphChosen(): SpringSpec<Float> = spring(1f, MotionSettings.stiffness(300f), 0.03f)
    private const val MorphMinDamping = 0.3f

    const val MinPressMillis = 90L
}
