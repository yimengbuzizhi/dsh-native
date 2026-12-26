package xin.dshaa.nativeapp.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import xin.dshaa.ui.design.component.SettingsGroup
import xin.dshaa.ui.design.component.WaterOrb
import xin.dshaa.ui.design.glass.Candy
import xin.dshaa.ui.design.glass.ClearType
import xin.dshaa.ui.design.glass.EaseCurve
import xin.dshaa.ui.design.glass.Feel
import xin.dshaa.ui.design.glass.GlassBackButton
import xin.dshaa.ui.design.glass.GlassCard
import xin.dshaa.ui.design.glass.GlassChip
import xin.dshaa.ui.design.glass.GlassCircle
import xin.dshaa.ui.design.glass.GlassPill
import xin.dshaa.ui.design.glass.GlassSettings
import xin.dshaa.ui.design.glass.GlassSlider
import xin.dshaa.ui.design.glass.GlassStyle
import xin.dshaa.ui.design.glass.GlassTab
import xin.dshaa.ui.design.glass.GlassTabs
import xin.dshaa.ui.design.glass.GlassToggle
import xin.dshaa.ui.design.glass.MotionSettings
import xin.dshaa.ui.design.glass.MotionStyle
import xin.dshaa.ui.design.glass.RoundedRectangle
import xin.dshaa.ui.design.glass.Wallpaper
import xin.dshaa.ui.design.glass.clear
import xin.dshaa.ui.design.glass.glassBar
import xin.dshaa.ui.design.glass.pressable
import xin.dshaa.ui.design.theme.DshAccents
import xin.dshaa.ui.design.theme.DshTheme2
import xin.dshaa.ui.shellapi.data.SettingsStore
import kotlin.math.roundToInt

/**
 * Artefact 液态玻璃与动效工坊（主题、壁纸、光学折射、色散、弹性物理实时调校）。
 */
@Composable
fun AppearanceScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
    onSelectShell: ((String) -> Unit)? = null,
) {
    val c = DshTheme2.colors
    val cl = clear
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val style = GlassSettings.style
    val motion = MotionSettings.style
    var previewToggle by remember { mutableStateOf(true) }

    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = GlassSettings.setCustomWallpaper(context, uri)
            Toast.makeText(context, if (ok) "已应用自定义壁纸" else "读取图片失败", Toast.LENGTH_SHORT).show()
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Transparent)) {
        // ---- 悬浮液态玻璃顶栏 ----
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassBackButton(onBack = onBack)
            Row(
                Modifier
                    .weight(1f)
                    .glassBar(shape = RoundedRectangle(22.dp), surface = cl.glass, blur = 12.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("液态玻璃与外观", style = ClearType.Title, color = cl.ink, modifier = Modifier.weight(1f))
            }
            GlassCircle(
                onClick = {
                    GlassSettings.update(context, GlassStyle.Default)
                    MotionSettings.update(context, MotionStyle.Bouncy)
                    MotionSettings.updateCurve(context, EaseCurve.Drawer)
                    MotionSettings.updateDuration(context, 1f)
                    GlassSettings.updateWallpaper(context, Wallpaper.Aurora)
                    GlassSettings.updateReduceTransparency(context, false)
                    GlassSettings.updateCleanAppearance(context, false)
                    onSelectShell?.invoke("liquid")
                    Toast.makeText(context, "已恢复默认液态玻璃预设", Toast.LENGTH_SHORT).show()
                },
                label = "重置预设",
            ) {
                Icon(Icons.Rounded.Refresh, null, tint = cl.ink, modifier = Modifier.size(18.dp))
            }
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .navigationBarsPadding(),
        ) {
            // ---- 实时液态玻璃交互预览台 ----
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedRectangle(28.dp),
                wash = cl.glass,
                blur = 10.dp,
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        WaterOrb(size = 64.dp, poking = false)
                        Column(Modifier.weight(1f)) {
                            Text("实时光学预览", style = ClearType.Title, color = cl.ink)
                            Text(
                                "点击或按住下方按钮与开关，立即体验透镜折射、边缘色散与果冻弹性。",
                                style = ClearType.Caption,
                                color = cl.inkSoft,
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassPill(
                            onClick = { previewToggle = !previewToggle },
                            tint = c.brand,
                            height = 42.dp,
                            horizontalPadding = 16.dp,
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Text("按住感受弹性", style = ClearType.Label, color = Color.White)
                        }
                        Spacer(Modifier.weight(1f))
                        GlassToggle(checked = previewToggle, onChange = { previewToggle = it }, accent = c.brand)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // ---- 深浅主题模式（可拖拽液态玻璃分段栏） ----
            SettingsGroup(icon = Icons.Rounded.Palette, title = "色彩主题") {
                val modes = listOf("system", "light", "dark")
                val currentIdx = modes.indexOf(settings.themeMode).coerceAtLeast(0)
                GlassTabs(
                    tabs = listOf(
                        GlassTab("跟随系统", Icons.Rounded.SettingsBrightness, Candy.Sky),
                        GlassTab("浅色", Icons.Rounded.LightMode, Candy.Tangerine),
                        GlassTab("深色", Icons.Rounded.DarkMode, Candy.Grape),
                    ),
                    selected = currentIdx,
                    onSelect = { idx -> settings.setThemeMode(modes[idx]) },
                    height = 56.dp,
                )
            }

            // ---- 糖果强调色 ----
            SettingsGroup(icon = Icons.Rounded.Palette, title = "强调色") {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DshAccents.forEach { accent ->
                        val on = settings.accentId == accent.id
                        GlassCircle(
                            onClick = { settings.setAccentId(accent.id) },
                            size = 44.dp,
                            tint = accent.color,
                            solid = on,
                            label = accent.name,
                            tap = Feel.Tick,
                        ) {
                            if (on) {
                                Icon(Icons.Rounded.Check, accent.name, tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
                Text(
                    "当前强调色：${DshAccents.firstOrNull { it.id == settings.accentId }?.name ?: "经典蓝"}",
                    style = ClearType.Caption,
                    color = cl.inkSoft,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                )
            }

            // ---- 背景底面 ----
            SettingsGroup(icon = Icons.Rounded.Wallpaper, title = "背景底面") {
                val wallpapers = listOf(
                    Wallpaper.Aurora to "极简素雅",
                    Wallpaper.Liquid to "纯净素底",
                    Wallpaper.Custom to "相册自定义",
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    wallpapers.forEach { (w, title) ->
                        val active = GlassSettings.wallpaper == w
                        GlassChip(
                            onClick = {
                                if (w == Wallpaper.Custom) {
                                    wallpaperPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                } else {
                                    GlassSettings.updateWallpaper(context, w)
                                }
                            },
                            modifier = Modifier.weight(1f),
                            height = 40.dp,
                            surface = if (active) c.brand.copy(alpha = 0.86f) else cl.glass,
                            ink = if (active) Color.White else cl.ink,
                        ) {
                            if (w == Wallpaper.Custom) {
                                Icon(Icons.Rounded.Image, null, tint = if (active) Color.White else cl.ink, modifier = Modifier.size(15.dp))
                            }
                            Text(title, style = ClearType.Caption.copy(fontWeight = FontWeight.SemiBold), color = if (active) Color.White else cl.ink, maxLines = 1)
                        }
                    }
                }
            }

            // ---- 液态玻璃光学预设与精调 ----
            SettingsGroup(icon = Icons.Rounded.BlurOn, title = "液态玻璃光学质感") {
                val presetDefs = listOf(
                    Triple("晶透", GlassStyle.Crystal, Candy.Sky),
                    Triple("标准", GlassStyle.Default, Candy.Mint),
                    Triple("磨砂", GlassStyle.Frosted, Candy.Grape),
                    Triple("轻量", GlassStyle.Lite, Candy.Tangerine),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presetDefs.forEach { (name, preset, accent) ->
                        val selected = style == preset && !GlassSettings.cleanAppearance
                        GlassChip(
                            onClick = {
                                GlassSettings.updateCleanAppearance(context, false)
                                GlassSettings.update(context, preset)
                                onSelectShell?.invoke("liquid")
                            },
                            modifier = Modifier.weight(1f),
                            height = 40.dp,
                            surface = if (selected) accent.copy(alpha = 0.86f) else cl.glass,
                            ink = if (selected) Color.White else cl.ink,
                        ) {
                            Text(name, style = ClearType.Label.copy(fontWeight = FontWeight.SemiBold), color = if (selected) Color.White else cl.ink)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OpticalSliderRow("背景模糊", style.blur, 0f..2.6f, "${(style.blur * 100).roundToInt()}%", c.brand) {
                    GlassSettings.update(context, style.copy(blur = it))
                }
                OpticalSliderRow("透镜折射高度", style.refractionHeight, 0f..2f, "${(style.refractionHeight * 100).roundToInt()}%", Candy.Mint) {
                    GlassSettings.update(context, style.copy(refractionHeight = it))
                }
                OpticalSliderRow("透镜弯折强度", style.refractionAmount, 0f..2f, "${(style.refractionAmount * 100).roundToInt()}%", Candy.Grape) {
                    GlassSettings.update(context, style.copy(refractionAmount = it))
                }
                OpticalSliderRow("色彩饱和度", style.saturation, 0.8f..2.2f, "${(style.saturation * 100).roundToInt()}%", Candy.Bubblegum) {
                    GlassSettings.update(context, style.copy(saturation = it))
                }
                OpticalSliderRow("镜面边缘高光", style.highlight, 0f..1.5f, "${(style.highlight * 100).roundToInt()}%", Candy.Tangerine) {
                    GlassSettings.update(context, style.copy(highlight = it))
                }
                Spacer(Modifier.height(4.dp))
                StudioSwitchRow("棱镜色散（Chromatic）", "边缘红/绿/蓝三通道折射色散（Android 13+）", style.chromaticAberration, Candy.Bubblegum) {
                    GlassSettings.update(context, style.copy(chromaticAberration = it))
                }
                StudioSwitchRow("深度透镜折射", "增强曲面立体弯折纵深感", style.depthEffect, Candy.Sky) {
                    GlassSettings.update(context, style.copy(depthEffect = it))
                }
                StudioSwitchRow("自适应明暗采样", "实时采样背景亮度自动切换文字对比度与提亮", GlassSettings.adaptive, Candy.Mint) {
                    GlassSettings.updateAdaptive(context, it)
                }
                StudioSwitchRow("降低透明度", "保留极光配色与弹性动效，将玻璃表面转为实底", GlassSettings.reduceTransparency, Candy.Tangerine) {
                    GlassSettings.updateReduceTransparency(context, it)
                }
                StudioSwitchRow("纯净实底模式（Clean）", "关闭壁纸与全部折射效果，呈现极简原生界面", GlassSettings.cleanAppearance || !DshTheme2.liquidEnabled, Candy.Lime) { on ->
                    GlassSettings.updateCleanAppearance(context, on)
                    onSelectShell?.invoke(if (on) "native" else "liquid")
                }
            }

            // ---- 液态弹性物理与触觉 ----
            SettingsGroup(icon = Icons.Rounded.Speed, title = "弹性物理与触觉反馈") {
                val motionDefs = listOf(
                    Triple("安静", MotionStyle.Calm, Candy.Mint),
                    Triple("标准", MotionStyle.Normal, Candy.Sky),
                    Triple("灵动", MotionStyle.Bouncy, Candy.Grape),
                    Triple("果冻", MotionStyle.Jelly, Candy.Bubblegum),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    motionDefs.forEach { (name, preset, accent) ->
                        val selected = motion == preset
                        GlassChip(
                            onClick = { MotionSettings.update(context, preset) },
                            modifier = Modifier.weight(1f),
                            height = 40.dp,
                            surface = if (selected) accent.copy(alpha = 0.86f) else cl.glass,
                            ink = if (selected) Color.White else cl.ink,
                        ) {
                            Text(name, style = ClearType.Label.copy(fontWeight = FontWeight.SemiBold), color = if (selected) Color.White else cl.ink)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OpticalSliderRow("回弹幅度", motion.bounce, 0f..1f, "${(motion.bounce * 100).roundToInt()}%", Candy.Grape) {
                    MotionSettings.update(context, motion.copy(bounce = it))
                }
                OpticalSliderRow("按压回弹晃动", motion.wobble, 0f..2.5f, "${(motion.wobble * 100).roundToInt()}%", Candy.Bubblegum) {
                    MotionSettings.update(context, motion.copy(wobble = it))
                }
                OpticalSliderRow("转场节奏倍率", MotionSettings.duration, 0.5f..1.8f, "${(MotionSettings.duration * 100).roundToInt()}%", Candy.Sky) {
                    MotionSettings.updateDuration(context, it)
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "UIKit Drawer" to EaseCurve.Drawer,
                        "Standard" to EaseCurve.Standard,
                        "Emphasized" to EaseCurve.Emphasized,
                    ).forEach { (name, curve) ->
                        val active = MotionSettings.curve == curve
                        GlassChip(
                            onClick = { MotionSettings.updateCurve(context, curve) },
                            modifier = Modifier.weight(1f),
                            height = 36.dp,
                            surface = if (active) c.brand.copy(alpha = 0.84f) else cl.glass,
                            ink = if (active) Color.White else cl.ink,
                        ) {
                            Text(name, style = ClearType.Caption.copy(fontWeight = FontWeight.SemiBold), color = if (active) Color.White else cl.ink, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                StudioSwitchRow("微触觉反馈（Haptics）", "按钮按压、开关拨动与菜单展开的线性马达振动", GlassSettings.haptics, Candy.Lime) {
                    GlassSettings.updateHaptics(context, it)
                }
            }

            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun OpticalSliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    accent: Color,
    onChange: (Float) -> Unit,
) {
    val cl = clear
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = ClearType.Label, color = cl.ink, modifier = Modifier.weight(1f))
            Text(valueLabel, style = ClearType.Caption.copy(fontWeight = FontWeight.SemiBold), color = accent)
        }
        Spacer(Modifier.height(4.dp))
        GlassSlider(value = value, onChange = onChange, range = range, accent = accent)
    }
}

@Composable
private fun StudioSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    onChange: (Boolean) -> Unit,
) {
    val cl = clear
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedRectangle(14.dp))
            .pressable(onClick = { onChange(!checked) })
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = ClearType.BodyStrong, color = cl.ink)
            Text(subtitle, style = ClearType.Caption, color = cl.inkSoft)
        }
        Spacer(Modifier.width(10.dp))
        GlassToggle(checked = checked, onChange = onChange, accent = accent)
    }
}
