package xin.dshaa.ui.design.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import xin.dshaa.ui.design.glass.Fluid
import xin.dshaa.ui.design.glass.flatWash
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xin.dshaa.ui.design.glass.Candy
import xin.dshaa.ui.design.glass.ClearType
import xin.dshaa.ui.design.glass.GlassToggle
import xin.dshaa.ui.design.glass.RoundedRectangle
import xin.dshaa.ui.design.glass.WashPanel
import xin.dshaa.ui.design.glass.clear
import xin.dshaa.ui.design.glass.pressable
import xin.dshaa.ui.design.glass.typingLayer
import xin.dshaa.ui.design.theme.DshTheme2
import xin.dshaa.ui.design.theme.LiquidLevel
import xin.dshaa.ui.design.theme.LiquidRadius
import xin.dshaa.ui.design.theme.wash

/**
 * Operit 设置页组件词汇表（源码：ui/features/settings/sections/ModelApiSettingsSection.kt L1519-1788）。
 *
 * 几何/字号按 Operit 原样：卡片圆角 12、内层输入框圆角 6、选择行圆角 10、padding 12/16；
 * 只把颜色换成本项目 token。
 */

/**
 * 分组标题：24dp 主色图标 + 标题（Operit `SettingsSectionHeader`）。
 *
 * 2026-11-23（用户第 7 条）：设置页不再有纯说明性的副标题，这个槽位整个删掉——
 * 全仓调用点从来没有传过 subtitle，留着只会再长回说明文字。
 */
@Composable
fun SettingsSectionHeader(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
) {
    val c = DshTheme2.colors
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = c.brand, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(7.dp))
        Text(title, style = ClearType.Eyebrow, color = c.sub)
    }
}

/** 一个「设置卡」：Artefact 统一 WashPanel 液态玻璃容器（24dp 圆角 + 真实折射 + 自动对比度雾面）。 */
@Composable
fun SettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (DshTheme2.liquidEnabled) {
        WashPanel(
            modifier = modifier.fillMaxWidth().padding(top = 4.dp),
            shape = RoundedRectangle(24.dp),
        ) {
            Column(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                content = content,
            )
        }
    } else {
        GlassSurface(
            modifier = modifier.fillMaxWidth().padding(top = 4.dp),
            shape = RoundedRectangle(20.dp),
            level = LiquidLevel.Card,
        ) {
            Column(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                content = content,
            )
        }
    }
}

/** 带标题的整块设置区：分组标题 + 卡片。 */
@Composable
fun SettingsGroup(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        SettingsSectionHeader(icon, title)
        SettingsCard(content = content)
        Spacer(Modifier.height(14.dp))
    }
}

/** Operit `SettingsTextField`：标题 + 副标题 + 内嵌输入框。 */
@Composable
fun SettingsTextField(
    title: String,
    subtitle: String? = null,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingContent: (@Composable () -> Unit)? = null,
    trailingText: String? = null,
    onClick: (() -> Unit)? = null,
    /** 焦点变化（用于「编辑中不校验、失焦再规范化」的输入框）。 */
    onFocusChanged: ((Boolean) -> Unit)? = null,
    /**
     * 长文本折叠（M79，用户 2026-11-12）：内联只显示前几行，超出的靠「全屏」看/改。
     * 非 null 且 [singleLine] = false 时给输入框加高度上限（内部可滚动）。
     */
    collapsedMaxHeight: androidx.compose.ui.unit.Dp? = null,
    /** 输入框下方的一排小动作（「全屏」「导入文件」…），由调用方给。 */
    footerActions: (@Composable () -> Unit)? = null,
) {
    val c = DshTheme2.colors
    val rowMod = modifier
        .fillMaxWidth()
        .then(
            if (DshTheme2.liquidEnabled) {
                Modifier.flatWash(RoundedRectangle(16.dp), tint = clear.glass)
            } else {
                Modifier.clip(RoundedCornerShape(10.dp)).background(c.surfaceAlt.wash(if (c.isDark) 0.55f else 0.75f))
            },
        )
        .then(if (onClick != null) Modifier.pressable(onClick, pressedScale = 0.98f) else Modifier)
    Box(modifier = rowMod) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = c.text)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.sub)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .liquidGlass(
                            shape = RoundedCornerShape(9.dp),
                            level = LiquidLevel.Pill,
                            tint = c.surfaceAlt,
                            tintGradient = 0f,
                            elevated = false,
                        ),
                ) {
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        singleLine = singleLine,
                        enabled = enabled,
                        keyboardOptions = keyboardOptions,
                        keyboardActions = keyboardActions,
                        visualTransformation = visualTransformation,
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(c.brand),
                        modifier = Modifier
                            .fillMaxWidth()
                            .typingLayer()
                            .then(
                                if (collapsedMaxHeight != null && !singleLine) {
                                    Modifier.heightIn(max = collapsedMaxHeight)
                                } else {
                                    Modifier
                                },
                            )
                            .then(
                                if (onFocusChanged != null) {
                                    Modifier.onFocusChanged { onFocusChanged(it.isFocused) }
                                } else {
                                    Modifier
                                },
                            ),
                        textStyle = TextStyle(
                            color = if (enabled) c.brandBright else c.sub,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        decorationBox = { inner ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                                        Text(placeholder, style = MaterialTheme.typography.bodySmall, color = c.faint)
                                    }
                                    inner()
                                }
                                if (trailingText != null) {
                                    Spacer(Modifier.width(4.dp))
                                    Text(trailingText, style = MaterialTheme.typography.bodySmall, color = c.faint)
                                }
                            }
                        },
                    )
                }
                trailingContent?.invoke()
            }
            if (footerActions != null) {
                Spacer(Modifier.height(8.dp))
                footerActions()
            }
        }
    }
}

/** Operit `SettingsSelectorRow`：标题 + 右侧当前值 + 下拉箭头；副标题只在有状态要补时给。 */
@Composable
fun SettingsSelectorRow(
    title: String,
    subtitle: String? = null,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = DshTheme2.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (DshTheme2.liquidEnabled) {
                    Modifier.flatWash(RoundedRectangle(14.dp), tint = clear.glass)
                } else {
                    Modifier.clip(RoundedCornerShape(LiquidRadius.xs)).background(c.surfaceAlt)
                },
            )
            .liquidClickable(enabled = enabled) { onClick() },
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = c.text)
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.sub)
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = c.brandBright,
                modifier = Modifier.weight(0.6f, fill = false),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = c.brand)
        }
    }
}

/**
 * 展开式选择行里的一个选项（0.3.4）。
 *
 * [value] 是写回设置的值；[description] 为空时只显示标题。
 */
data class SettingsOption(
    val value: String,
    val label: String,
    val description: String = "",
)

/**
 * 0.3.4（用户 2026-11-15 第 1 条）：点了真的会展开的选择行。
 *
 * [SettingsSelectorRow] 只画了向下的箭头，所有调用点却是「点一下循环切换」，看起来像下拉、
 * 点开却展不开。这里点击展开内联选项列表（单选勾 + 说明），选中即收起；箭头随展开状态旋转，
 * 展开/收起用 [AnimatedVisibility] 做高度 + 淡入淡出动画。
 *
 * 模型配置页那三个「点开弹窗」的选择器语义是对的，继续用 [SettingsSelectorRow]，不要改。
 */
@Composable
fun SettingsExpandablePickerRow(
    title: String,
    subtitle: String? = null,
    value: String,
    options: List<SettingsOption>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = DshTheme2.colors
    var expanded by remember { mutableStateOf(false) }
    val currentLabel = options.firstOrNull { it.value == value }?.label ?: value
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(180),
        label = "settings-picker-arrow",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LiquidRadius.xs))
            .background(c.surfaceAlt),
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .liquidClickable(enabled = enabled) { expanded = !expanded }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = c.text)
                    if (!subtitle.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.sub)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    currentLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.brandBright,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = c.brand,
                    modifier = Modifier.rotate(arrowRotation),
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = tween(200)) + fadeIn(animationSpec = tween(160)),
                exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(120)),
            ) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.wash(0.5f)))
                    options.forEach { option ->
                        val selected = option.value == value
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = enabled) {
                                    onSelect(option.value)
                                    expanded = false
                                }
                                .padding(horizontal = 8.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    option.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) c.brandBright else c.text,
                                )
                                if (option.description.isNotBlank()) {
                                    Spacer(Modifier.height(1.dp))
                                    Text(
                                        option.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.sub,
                                    )
                                }
                            }
                            if (selected) {
                                Spacer(Modifier.width(8.dp))
                                Icon(Icons.Rounded.Check, contentDescription = "已选择", tint = c.brand, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Operit `SettingsSwitchRow`：标题（+ 可选状态说明）+ 右侧开关。 */
@Composable
fun SettingsSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = DshTheme2.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (DshTheme2.liquidEnabled) {
                    Modifier.flatWash(RoundedRectangle(14.dp), tint = clear.glass)
                } else {
                    Modifier.clip(RoundedCornerShape(LiquidRadius.xs)).background(c.surfaceAlt)
                },
            ),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) c.text else c.sub,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.sub)
                }
            }
            Spacer(Modifier.width(10.dp))
            if (DshTheme2.liquidEnabled) {
                GlassToggle(
                    checked = checked,
                    onChange = onCheckedChange,
                    enabled = enabled,
                    accent = c.brand,
                )
            } else {
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    enabled = enabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = c.onHero,
                        checkedTrackColor = c.brand,
                        uncheckedThumbColor = c.faint,
                        uncheckedTrackColor = c.line,
                        uncheckedBorderColor = c.line,
                    ),
                )
            }
        }
    }
}

/** Operit `SettingsInfoBanner`：提示条。 */
@Composable
fun SettingsInfoBanner(text: String, modifier: Modifier = Modifier, tint: Color? = null) {
    val c = DshTheme2.colors
    val color = tint ?: c.brand
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = if (c.isDark) 0.16f else 0.10f),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Info, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = c.text.copy(alpha = 0.9f))
        }
    }
}

/** 设置首页导航行：圆角柔色图标徽章 + 标题/副标题 + 右箭头，满足 50dp 触控高度与按钮语义。 */
@Composable
fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = DshTheme2.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(12.dp))
            .liquidClickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(c.brand.copy(alpha = if (c.isDark) 0.16f else 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = c.brand, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        trailing?.invoke() ?: Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = c.faint,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** 可折叠卡片（Artefact WashPanel + UIKit 弹簧曲线展开）。 */
@Composable
fun CollapsibleSettingsCard(
    icon: ImageVector,
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = DshTheme2.colors
    SettingsCard(modifier = modifier) {
        Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedRectangle(12.dp)).liquidClickable { onToggle() }.padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(RoundedRectangle(10.dp))
                        .background(c.brand.copy(alpha = if (c.isDark) 0.22f else 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = c.brand, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = ClearType.BodyStrong, color = c.text)
                    if (subtitle != null) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = c.sub,
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(Fluid.quick()) + fadeIn(Fluid.fade()),
                exit = shrinkVertically(Fluid.quick()) + fadeOut(Fluid.fade()),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
            }
        }
    }
}

/** 圆角小胶囊标签（Operit 到处用的小 chip）。 */
@Composable
fun MiniChip(text: String, modifier: Modifier = Modifier, color: Color? = null) {
    val c = DshTheme2.colors
    val tint = color ?: c.sub
    Surface(modifier = modifier, shape = RoundedCornerShape(999.dp), color = tint.copy(alpha = 0.14f)) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/** 高度受限的可滚动文本（工具输出/思考内容）。 */
@Composable
fun ScrollableText(
    text: String,
    maxHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodySmall,
    color: Color = DshTheme2.colors.sub,
) {
    Text(
        text,
        style = style,
        color = color,
        modifier = modifier
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState()),
    )
}
