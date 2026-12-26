package xin.dshaa.ui.design.glass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 液态玻璃光学参数（各倍率乘在组件默认光学半径上，1.0 = 设计稿标准）。
 */
@Immutable
data class GlassStyle(
    val blur: Float = 1f,
    val refractionHeight: Float = 1f,
    val refractionAmount: Float = 1f,
    val depthEffect: Boolean = false,
    val chromaticAberration: Boolean = false,
    val saturation: Float = 1.5f,
    val brightness: Float = 0f,
    val tint: Float = 1f,
    val highlight: Float = 1f,
) {
    companion object {
        val Default = GlassStyle()
        /** 厚磨砂玻璃：高雾度与更强文字可读性。 */
        val Frosted = GlassStyle(blur = 2.4f, tint = 1.8f, refractionAmount = 0.7f, saturation = 1.3f)
        /** 菜单专属磨砂预设，避免 Lite/Crystal 下菜单文字对比度不足。 */
        val MenuFrost = GlassStyle(blur = 1.5f, refractionHeight = 0f, refractionAmount = 0f, tint = 1f, saturation = 1.2f, brightness = 0.08f)
        val MenuFrostDark = MenuFrost.copy(brightness = -0.3f)
        /** 晶透强折射玻璃：边缘色散 + 深度折射（Artefact 默认精选）。 */
        val Crystal = GlassStyle(blur = 0.3f, refractionHeight = 1.5f, refractionAmount = 1.6f, depthEffect = true, chromaticAberration = true, tint = 0.6f, saturation = 1.7f)
        /** 轻量无模糊模式：兼顾低端设备流畅度。 */
        val Lite = GlassStyle(blur = 0f, refractionHeight = 0f, refractionAmount = 0f, tint = 1.4f)
        val Presets = listOf(Crystal, Default, Frosted, Lite)
    }
}

/** 背景壁纸类型：极简素雅（柔和中性渐变）/ 纯净素底 / 相册自定义图片。 */
enum class Wallpaper { Aurora, Liquid, Custom }

object GlassSettings {
    private const val PREFS = "glass"
    private const val CUSTOM_FILE = "wallpaper_custom.jpg"

    var wallpaper: Wallpaper by mutableStateOf(Wallpaper.Aurora)
    var customWallpaper: ImageBitmap? by mutableStateOf(null)
        private set

    var customBrightness: Float by mutableStateOf(0f)
        private set

    var style: GlassStyle by mutableStateOf(GlassStyle.Default)
    var haptics: Boolean by mutableStateOf(true)
    var adaptive: Boolean by mutableStateOf(false)
        private set
    var reduceTransparency: Boolean by mutableStateOf(false)
        private set
    var cleanAppearance: Boolean by mutableStateOf(false)
        private set

    fun updateWallpaper(context: Context, w: Wallpaper) {
        wallpaper = w
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("wallpaper", w.name).apply()
    }

    suspend fun setCustomWallpaper(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val w = info.size.width
                    val h = info.size.height
                    val scale = minOf(1f, 1600f / maxOf(w, h))
                    decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    ?: return@runCatching false
                val scale = minOf(1f, 1600f / maxOf(raw.width, raw.height))
                if (scale < 1f) {
                    Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
                } else {
                    raw
                }
            }
            File(context.filesDir, CUSTOM_FILE).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            val image = bitmap.asImageBitmap()
            val bright = brightness(bitmap)
            withContext(Dispatchers.Main) {
                customBrightness = bright
                customWallpaper = image
                updateWallpaper(context, Wallpaper.Custom)
            }
            true
        }.getOrDefault(false)
    }

    private fun loadCustom(context: Context) {
        val f = File(context.filesDir, CUSTOM_FILE)
        val bitmap = if (f.exists()) BitmapFactory.decodeFile(f.path) else null
        customBrightness = bitmap?.let(::brightness) ?: 0f
        customWallpaper = bitmap?.asImageBitmap()
    }

    private fun brightness(b: Bitmap): Float = runCatching {
        val s = Bitmap.createScaledBitmap(b, 32, 32, true)
        val px = IntArray(32 * 32)
        s.getPixels(px, 0, 32, 0, 0, 32, 32)
        val l = px.map { c ->
            (0.2126f * ((c shr 16) and 0xFF) + 0.7152f * ((c shr 8) and 0xFF) + 0.0722f * (c and 0xFF)) / 255f
        }.sorted()
        l[(l.size * 3) / 4]
    }.getOrDefault(0f)

    fun customShade(dark: Boolean): Float {
        if (wallpaper != Wallpaper.Custom || customWallpaper == null || !dark) return 0f
        val b = customBrightness
        return if (b <= 0.34f) 0f else (1f - 0.34f / b).coerceIn(0f, 0.62f)
    }

    fun updateReduceTransparency(context: Context, on: Boolean) {
        reduceTransparency = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("reduceTransparency", on).apply()
    }

    fun updateCleanAppearance(context: Context, on: Boolean) {
        cleanAppearance = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("cleanAppearance", on).apply()
    }

    fun updateAdaptive(context: Context, on: Boolean) {
        adaptive = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("adaptive", on).apply()
    }

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val d = GlassStyle.Default
        style = GlassStyle(
            blur = p.getFloat("blur", d.blur),
            refractionHeight = p.getFloat("refractionHeight", d.refractionHeight),
            refractionAmount = p.getFloat("refractionAmount", d.refractionAmount),
            depthEffect = p.getBoolean("depthEffect", d.depthEffect),
            chromaticAberration = p.getBoolean("chromaticAberration", d.chromaticAberration),
            saturation = p.getFloat("saturation", d.saturation),
            brightness = p.getFloat("brightness", d.brightness),
            tint = p.getFloat("tint", d.tint),
            highlight = p.getFloat("highlight", d.highlight),
        )
        haptics = p.getBoolean("haptics", true)
        adaptive = p.getBoolean("adaptive", false)
        reduceTransparency = p.getBoolean("reduceTransparency", SystemAccessibility.highContrast(context))
        cleanAppearance = p.getBoolean("cleanAppearance", false)
        wallpaper = runCatching { Wallpaper.valueOf(p.getString("wallpaper", null) ?: "Aurora") }.getOrDefault(Wallpaper.Aurora)
        if (wallpaper == Wallpaper.Custom) loadCustom(context)
        if (wallpaper == Wallpaper.Custom && customWallpaper == null) wallpaper = Wallpaper.Aurora
        MotionSettings.load(context)
    }

    fun update(context: Context, s: GlassStyle) {
        style = s
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("blur", s.blur)
            .putFloat("refractionHeight", s.refractionHeight)
            .putFloat("refractionAmount", s.refractionAmount)
            .putBoolean("depthEffect", s.depthEffect)
            .putBoolean("chromaticAberration", s.chromaticAberration)
            .putFloat("saturation", s.saturation)
            .putFloat("brightness", s.brightness)
            .putFloat("tint", s.tint)
            .putFloat("highlight", s.highlight)
            .apply()
    }

    fun updateHaptics(context: Context, on: Boolean) {
        haptics = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("haptics", on).apply()
    }
}

/** 统一液态玻璃渲染管线：色彩增艳 → 高斯模糊 → AGSL SDF 透镜折射与色散。 */
fun BackdropEffectScope.glassEffects(
    style: GlassStyle,
    blurPx: Float,
    refractionHeightPx: Float,
    refractionAmountPx: Float,
    depthEffect: Boolean = false,
) {
    if (style.saturation == 1.5f && style.brightness == 0f) vibrancy()
    else colorControls(brightness = style.brightness, saturation = style.saturation)
    blur(blurPx * style.blur)
    lens(
        refractionHeightPx * style.refractionHeight,
        refractionAmountPx * style.refractionAmount,
        depthEffect = depthEffect || style.depthEffect,
        chromaticAberration = style.chromaticAberration,
    )
}

/** Android 12 以下没有 RenderEffect 模糊，由底洗色不透明度补偿磨砂感。 */
fun Color.glassTint(style: GlassStyle): Color {
    val frost = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) 1f + 0.45f * style.blur.coerceIn(0f, 3f) else 1f
    val k = style.tint * frost
    return if (k == 1f) this else copy(alpha = (alpha * k).coerceIn(0f, 1f))
}

/** 镜面边缘高光。 */
fun glassHighlight(style: GlassStyle, base: Highlight = Highlight.Default): Highlight? =
    if (style.highlight <= 0f) null else base.copy(alpha = style.highlight.coerceIn(0f, 1f))
