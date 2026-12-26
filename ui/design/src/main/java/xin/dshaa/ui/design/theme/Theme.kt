package xin.dshaa.ui.design.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import xin.dshaa.ui.design.glass.ClearTheme
import xin.dshaa.ui.design.glass.GlassSettings
import xin.dshaa.ui.design.glass.ProvideGlassHaptics
import xin.dshaa.ui.design.glass.ProvideScreenInk

/**
 * 当前是否走「液态玻璃」视觉系统（默认开启）。
 *
 * - `true`（默认）= Artefact 液态玻璃：实时背景模糊折射 + AGSL SDF 透镜色散 + 极光/流体壁纸；
 * - `false` = 纯净实底模式（Clean）：高对比不透明实体表面，适合偏好极简或高对比度场景。
 */
val LocalLiquidUi = staticCompositionLocalOf { true }

@Composable
fun DshTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accentId: String = "blue",
    liquid: Boolean = LocalLiquidUi.current,
    content: @Composable () -> Unit,
) {
    val effectiveLiquid = liquid && !GlassSettings.cleanAppearance
    val base = if (effectiveLiquid) {
        if (darkTheme) DarkDshColors else LightDshColors
    } else {
        if (darkTheme) LegacyDarkDshColors else LegacyLightDshColors
    }
    val palette = if (accentId == "blue") base else base.withAccent(accentById(accentId).color)
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.brand,
            onPrimary = palette.onHero,
            primaryContainer = palette.brandSoft,
            onPrimaryContainer = palette.text,
            secondary = palette.purple,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceAlt,
            onSurfaceVariant = palette.sub,
            outline = palette.line,
            outlineVariant = palette.line2,
            error = palette.danger,
        )
    } else {
        lightColorScheme(
            primary = palette.brand,
            onPrimary = palette.onHero,
            primaryContainer = palette.brandSoft,
            onPrimaryContainer = palette.text,
            secondary = palette.purple,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceAlt,
            onSurfaceVariant = palette.sub,
            outline = palette.line,
            outlineVariant = palette.line2,
            error = palette.danger,
        )
    }
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(22.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )
    val liquidTokens = if (effectiveLiquid) {
        animatedLiquidTokens(if (darkTheme) DarkLiquidTokens else LightLiquidTokens)
    } else {
        if (darkTheme) DarkLiquidTokens else LightLiquidTokens
    }
    val livePalette = animatedDshColors(palette)
    ClearTheme(darkTheme = darkTheme, cleanAppearance = !effectiveLiquid) {
        ProvideGlassHaptics {
            ProvideScreenInk(enabled = effectiveLiquid && GlassSettings.adaptive) {
                CompositionLocalProvider(
                    LocalDshColors provides livePalette,
                    LocalLiquidTokens provides liquidTokens,
                    LocalDarkTheme provides darkTheme,
                    LocalLiquidUi provides effectiveLiquid,
                ) {
                    MaterialTheme(colorScheme = scheme, typography = DshTypography, shapes = shapes, content = content)
                }
            }
        }
    }
}

object DshTheme2 {
    val colors: DshColors
        @Composable @ReadOnlyComposable get() = LocalDshColors.current
    val typography
        @Composable @ReadOnlyComposable get() = LocalDshTypography.current

    /** 液态玻璃 token（墙面 / 玻璃档位 / 色散 / 噪点强度），只在需要手绘玻璃时用。 */
    val liquid: LiquidTokens
        @Composable @ReadOnlyComposable get() = LocalLiquidTokens.current

    /** 当前是不是液态玻璃壳（原生壳下所有玻璃构图都退化成实底）。 */
    val liquidEnabled: Boolean
        @Composable @ReadOnlyComposable get() = LocalLiquidUi.current

    val spacing = DshSpacing
}

val LocalDarkTheme = staticCompositionLocalOf { false }
