package xin.dshaa.nativeapp.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.floatingLayer
import xin.dshaa.ui.design.glass.Fluid
import xin.dshaa.ui.design.glass.GlassMotion
import xin.dshaa.ui.design.glass.GlassOverlay
import xin.dshaa.ui.design.glass.LocalOverlayPresence
import xin.dshaa.ui.design.glass.MenuCard
import xin.dshaa.ui.design.glass.RoundedRectangle
import xin.dshaa.ui.design.glass.clear
import xin.dshaa.ui.design.glass.flatWash
import xin.dshaa.ui.design.glass.pressable
import xin.dshaa.ui.design.glass.rememberOverlayAppear
import xin.dshaa.ui.design.theme.DshTheme2

/**
 * 输入栏的液态玻璃浮层菜单：
 * 依托 Artefact [GlassOverlay] + [MenuCard] 绘制真实折射透镜卡，从右下角弹簧展开，
 * 分组头支持液态果冻按压与平滑旋转指示箭头。
 */
@Composable
fun ComposerMenuPopup(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!visible) return
    val c = clear
    val dismissInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }
    GlassOverlay(animatesOut = true) {
        val leaving = LocalOverlayPresence.current?.leaving == true
        BackHandler(enabled = !leaving, onBack = onDismiss)
        val appear = rememberOverlayAppear(enter = GlassMotion.unfold(), exit = Fluid.dismiss())
        Box(
            Modifier
                .fillMaxSize()
                .imePadding()
                .navigationBarsPadding()
                .graphicsLayer { alpha = appear.value.coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = if (c.dark) 0.24f else 0.12f))
                .clickable(
                    interactionSource = dismissInteraction,
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomEnd,
        ) {
            MenuCard(
                modifier = Modifier
                    .padding(bottom = 78.dp, end = 12.dp)
                    .width(314.dp)
                    .heightIn(max = 460.dp)
                    .floatingLayer {
                        val p = appear.value
                        val s = lerp(0.86f, 1f, p)
                        scaleX = s
                        scaleY = s
                        translationY = (1f - p) * 20.dp.toPx()
                        alpha = p.coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0.88f, 1f)
                    }
                    .clickable(
                        interactionSource = cardInteraction,
                        indication = null,
                        onClick = {},
                    ),
                shape = RoundedRectangle(26.dp),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp, horizontal = 4.dp)
                        .verticalScroll(rememberScrollState()),
                    content = content,
                )
            }
        }
    }
}

/** 分组头：`图标 标题  值  ⌄`（弹簧按压 + 箭头顺滑旋转）。 */
@Composable
fun ComposerMenuGroupHeader(
    title: String,
    value: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    icon: ImageVector? = null,
) {
    val c = DshTheme2.colors
    val background by animateColorAsState(
        targetValue = if (expanded) c.brand.copy(alpha = 0.12f) else Color.Transparent,
        animationSpec = Fluid.quick(),
        label = "group-bg",
    )
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = Fluid.quick(),
        label = "group-arrow",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clip(RoundedRectangle(14.dp))
            .background(background)
            .heightIn(min = 42.dp)
            .pressable(onToggle, pressedScale = 0.97f)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                icon,
                null,
                tint = if (expanded) c.brand else c.sub.copy(alpha = 0.8f),
                modifier = Modifier.size(17.dp),
            )
            Spacer(Modifier.width(9.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = if (expanded) c.brandBright else c.text,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            value,
            style = MaterialTheme.typography.labelSmall,
            color = if (expanded) c.brandBright else c.sub,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.Rounded.KeyboardArrowDown,
            null,
            modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = rotation },
            tint = if (expanded) c.brand else c.sub.copy(alpha = 0.75f),
        )
    }
}

/** 展开动画容器（UIKit 弹簧曲线，收放丝滑）。 */
@Composable
fun ComposerMenuExpansion(expanded: Boolean, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(
        visible = expanded,
        enter = expandVertically(animationSpec = Fluid.quick()) + fadeIn(animationSpec = Fluid.fade()),
        exit = shrinkVertically(animationSpec = Fluid.quick()) + fadeOut(animationSpec = Fluid.fade()),
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

/** 展开区：毛玻璃柔底卡 + 顶部折射高光边。 */
@Composable
fun ComposerMenuGroupBody(content: @Composable ColumnScope.() -> Unit) {
    val g = clear
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .flatWash(RoundedRectangle(16.dp), tint = g.glass)
                .padding(vertical = 4.dp),
            content = content,
        )
    }
}

/** 菜单里的普通行（标题 + 值/说明 + 可选箭头），带果冻按压触感。 */
@Composable
fun ComposerMenuRow(
    title: String,
    subtitle: String = "",
    value: String = "",
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    color: Color? = null,
) {
    val c = DshTheme2.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedRectangle(12.dp))
            .then(if (onClick != null) Modifier.pressable(onClick, pressedScale = 0.97f) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = color ?: c.text)
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = c.faint,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (value.isNotBlank()) {
            Text(
                value,
                style = MaterialTheme.typography.labelSmall,
                color = c.brandBright,
                maxLines = 1,
            )
        }
        trailing?.invoke()
    }
}
