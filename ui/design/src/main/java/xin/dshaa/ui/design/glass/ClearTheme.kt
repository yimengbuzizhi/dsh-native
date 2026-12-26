package xin.dshaa.ui.design.glass

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * Artefact Liquid Glass 强调色板（Apple 系统级糖果色：图标、开关、主按钮、交互高光）。
 * 表面卡片使用更柔和的 [CardTone]。
 */
object Candy {
    val Tomato = Color(0xFFFF5B4F)
    val Tangerine = Color(0xFFFF9F0A)
    val Lemon = Color(0xFFFFC21A)
    val Lime = Color(0xFF34C759)
    val Mint = Color(0xFF00BFB3)
    val Sky = Color(0xFF0A84FF)
    val Grape = Color(0xFF5E5CE6)
    val Bubblegum = Color(0xFFFF4F8B)

    /** 选中标签的柔柠檬底。 */
    val Chip = Color(0xFFEEF27E)
    /** 笔记与卡片标题的沉稳蓝。 */
    val InkBlue = Color(0xFF2C6DB5)

    val All = listOf(Tomato, Tangerine, Lemon, Lime, Mint, Sky, Grape, Bubblegum)
}

/** 柔和卡片的双段渐变色板、文字色与点缀色。 */
@Immutable
data class CardTone(val top: Color, val bottom: Color, val ink: Color, val accent: Color)

/** 按语义划分的卡片色阶。 */
enum class Tone { Sage, Paper, Lavender, Butter, Orchid, Blush, Sky, Peach }

@Immutable
data class ClearColors(
    val dark: Boolean,
    /** 最底层壁纸的竖向渐变色阶。 */
    val wall: List<Color>,
    /** 壁纸上的流体光斑：颜色与不透明度。 */
    val blooms: List<Pair<Color, Float>>,
    /** 直接压在壁纸上的大标题色。 */
    val hero: Color,
    /** 大标题背后的柔和发光阴影。 */
    val heroGlow: Color,
    val ink: Color,
    val inkSoft: Color,
    /** 仅用于图标、线框、滑杆与禁用态。 */
    val inkFaint: Color,
    val line: Color,
    /** 顶栏、输入栏、胶囊与按钮的通透玻璃底洗色。 */
    val glass: Color,
    /** 描边玻璃胶囊的高光边缘。 */
    val rim: Color,
    /** 菜单、底部弹层与对话框的高磨砂底色，保障文字对比度。 */
    val frost: Color,
    /** 纯净模式 / 文档页背后的底台色。 */
    val desk: Color,
    /** 悬浮深色胶囊底色。 */
    val capsule: Color,
    val tones: Map<Tone, CardTone>,
    val clean: Boolean = false,
) {
    val canvas: Color get() = wall[wall.size / 2]

    /** 磨砂面板对应的不透明实体色（纯净模式 / 降低透明度用）。 */
    val solidPanel: Color get() = frost.copy(alpha = 1f)

    fun tone(t: Tone): CardTone = tones.getValue(t)
}

private val InkLight = Color(0xFF172033)
private val InkDark = Color(0xFFEEF1FF)

private val LightTones = mapOf(
    Tone.Sage to CardTone(Color(0xFF8ED0C1), Color(0xFFB2DFD6), Color(0xFF12302B), Color(0xFF1B6E60)),
    Tone.Paper to CardTone(Color(0xFFFFFFFF).copy(alpha = 0.88f), Color(0xFFF1F5FC).copy(alpha = 0.82f), InkLight, Candy.InkBlue),
    Tone.Lavender to CardTone(Color(0xFF9FA5EA), Color(0xFFBABDF5), Color.White, Color.White),
    Tone.Butter to CardTone(Color(0xFFEAE5BC), Color(0xFFF4F1DA), Color(0xFF3A3420), Color(0xFFB0862C)),
    Tone.Orchid to CardTone(Color(0xFFE9C1EC), Color(0xFFD8AEE7), Color(0xFF3B1E3F), Color(0xFFC0258A)),
    Tone.Blush to CardTone(Color(0xFFF5AFBF), Color(0xFFF7C3CF), Color(0xFF4A1824), Color(0xFFD23B5F)),
    Tone.Sky to CardTone(Color(0xFFA8D0F5), Color(0xFFC9E3FA), Color(0xFF13304F), Color(0xFF1C6FD1)),
    Tone.Peach to CardTone(Color(0xFFF8C6A3), Color(0xFFFBDCC5), Color(0xFF4A2512), Color(0xFFD9541C)),
)

private val DarkTones = mapOf(
    Tone.Sage to CardTone(Color(0xFF22877A), Color(0xFF15605A), Color(0xFFEAFBF6), Color(0xFF7CE3CF)),
    Tone.Paper to CardTone(Color(0xFFCBD5FF).copy(alpha = 0.16f), Color(0xFFCBD5FF).copy(alpha = 0.09f), InkDark, Color(0xFF9DB8FF)),
    Tone.Lavender to CardTone(Color(0xFF5B4FD6), Color(0xFF3F34A6), Color.White, Color(0xFFD9D4FF)),
    Tone.Butter to CardTone(Color(0xFFB38A1F), Color(0xFF7C5C12), Color(0xFFFFF6DA), Color(0xFFFFD66B)),
    Tone.Orchid to CardTone(Color(0xFF9A3FB5), Color(0xFF66257F), Color(0xFFFBE9FF), Color(0xFFF0A6FF)),
    Tone.Blush to CardTone(Color(0xFFC7415F), Color(0xFF8F2644), Color(0xFFFFE9EE), Color(0xFFFF9DB5)),
    Tone.Sky to CardTone(Color(0xFF2D79D6), Color(0xFF1A4FA0), Color(0xFFE8F3FF), Color(0xFF9CCBFF)),
    Tone.Peach to CardTone(Color(0xFFD2723B), Color(0xFF9C4A22), Color(0xFFFFF0E4), Color(0xFFFFBE91)),
)

val LightClear = ClearColors(
    dark = false,
    wall = listOf(Color(0xFFF6F8FB), Color(0xFFF0F3F8), Color(0xFFEBEEF5)),
    blooms = emptyList(),
    hero = InkLight,
    heroGlow = Color.Transparent,
    ink = InkLight,
    inkSoft = InkLight.copy(alpha = 0.64f),
    inkFaint = InkLight.copy(alpha = 0.42f),
    line = InkLight.copy(alpha = 0.08f),
    glass = Color.White.copy(alpha = 0.64f),
    rim = Color.White.copy(alpha = 0.85f),
    frost = Color(0xFFF9FAFC).copy(alpha = 0.92f),
    desk = Color(0xFFF2F4F8),
    capsule = Color(0xFF1F2937).copy(alpha = 0.28f),
    tones = LightTones,
)

val DarkClear = ClearColors(
    dark = true,
    wall = listOf(Color(0xFF0D1016), Color(0xFF12161E), Color(0xFF0F131A)),
    blooms = emptyList(),
    hero = InkDark,
    heroGlow = Color.Transparent,
    ink = InkDark,
    inkSoft = InkDark.copy(alpha = 0.68f),
    inkFaint = InkDark.copy(alpha = 0.44f),
    line = InkDark.copy(alpha = 0.10f),
    glass = Color(0xFF1E2430).copy(alpha = 0.56f),
    rim = Color.White.copy(alpha = 0.18f),
    frost = Color(0xFF161B24).copy(alpha = 0.92f),
    desk = Color(0xFF0E1117),
    capsule = Color(0xFF0B0E14).copy(alpha = 0.56f),
    tones = DarkTones,
)

val LocalClearColors = staticCompositionLocalOf { LightClear }

/** 当前生效的液态玻璃色板。 */
val clear: ClearColors @Composable get() = LocalClearColors.current

private val Trim = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)

private fun display(weight: FontWeight, size: TextUnit, line: TextUnit, tracking: TextUnit, family: FontFamily = FontFamily.SansSerif) =
    TextStyle(fontFamily = family, fontWeight = weight, fontSize = size, lineHeight = line, letterSpacing = tracking, lineHeightStyle = Trim)

/**
 * 液态玻璃字阶（针对中英混排优化，清晰、紧凑、支持系统字体缩放）。
 */
object ClearType {
    val Hero = display(FontWeight.Bold, 42.sp, 46.sp, (-1.0).sp)
    val Display = display(FontWeight.SemiBold, 34.sp, 38.sp, (-0.8).sp)
    val Headline = display(FontWeight.Bold, 22.sp, 28.sp, (-0.3).sp)
    val Title = display(FontWeight.Bold, 17.sp, 22.sp, (-0.15).sp)
    val Tile = display(FontWeight.SemiBold, 16.sp, 20.sp, (-0.1).sp)
    val Number = display(FontWeight.Bold, 21.sp, 24.sp, 0.sp).copy(fontFeatureSettings = "tnum")
    val CardTitle = display(FontWeight.ExtraBold, 22.sp, 26.sp, (-0.4).sp)
    val SerifWord = display(FontWeight.Normal, 32.sp, 36.sp, (-0.5).sp, FontFamily.Serif)
    val Eyebrow = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, lineHeight = 15.sp, letterSpacing = 1.0.sp)
    val Body = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp)
    val BodyStrong = Body.copy(fontWeight = FontWeight.SemiBold)
    val Label = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp)
    val Caption = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp)
    val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, fontSize = 12.5.sp, lineHeight = 18.sp)
}

/** 标题发光投影，让白色大字在浅色极光壁纸上同样通透可读。 */
fun TextStyle.glowing(c: ClearColors): TextStyle = copy(shadow = Shadow(c.heroGlow, Offset(0f, 2f), 22f))

fun savedCleanAppearance(context: Context): Boolean {
    val prefs = context.getSharedPreferences("glass", Context.MODE_PRIVATE)
    return prefs.getBoolean("cleanAppearance", SystemAccessibility.highContrast(context))
}

@Composable
fun ClearTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    cleanAppearance: Boolean = GlassSettings.cleanAppearance,
    content: @Composable () -> Unit,
) {
    val base = if (darkTheme) DarkClear else LightClear
    val colors = remember(base, cleanAppearance) {
        if (cleanAppearance) {
            val paper = if (darkTheme) Color(0xFF1C2029) else Color.White
            val canvas = if (darkTheme) Color(0xFF0E1117) else Color(0xFFF2F4F7)
            val neutral = CardTone(paper, paper, base.ink, base.tone(Tone.Paper).accent)
            base.copy(
                clean = true,
                hero = base.ink,
                heroGlow = Color.Transparent,
                desk = canvas,
                wall = listOf(canvas, canvas),
                glass = paper,
                frost = paper,
                tones = Tone.entries.associateWith { neutral },
            )
        } else {
            base
        }
    }
    CompositionLocalProvider(LocalClearColors provides colors, content = content)
}
