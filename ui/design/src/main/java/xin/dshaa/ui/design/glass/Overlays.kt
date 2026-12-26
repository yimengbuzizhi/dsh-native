package xin.dshaa.ui.design.glass

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.floatingLayer
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
private fun BoxScope.Scrim(appear: Animatable<Float, AnimationVector1D>, onDismiss: () -> Unit) {
    val c = clear
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = appear.value.coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = if (c.dark) 0.42f else 0.22f))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss),
    )
}

@Composable
fun GlassDialog(
    onDismiss: () -> Unit,
    title: String?,
    confirm: String? = null,
    onConfirm: () -> Unit = {},
    dismiss: String? = null,
    onDismissButton: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    icon: ImageVector? = null,
    accent: Color = Candy.Sky,
    dismissible: Boolean = true,
    centered: Boolean = false,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val c = clear
    val tint = if (destructive) Candy.Tomato else accent
    GlassOverlay(animatesOut = true) {
        val leaving = LocalOverlayPresence.current?.leaving == true
        BackHandler(enabled = dismissible && !leaving, onBack = onDismiss)
        val appear = rememberOverlayAppear(enter = GlassMotion.morph(), exit = Fluid.dismiss())
        Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.Center) {
            Scrim(appear) { if (dismissible) onDismiss() }
            GlassCard(
                Modifier
                    .padding(24.dp)
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .floatingLayer {
                        val s = lerp(0.9f, 1f, appear.value)
                        scaleX = s
                        scaleY = s
                        alpha = appear.value.coerceIn(0f, 1f)
                    }
                    .clickable(remember { MutableInteractionSource() }, null) {},
                shape = RoundedRectangle(32.dp),
                wash = c.frost,
                blur = 16.dp,
            ) {
                Column(
                    Modifier.padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 18.dp),
                    horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
                ) {
                    if (icon != null) {
                        Box(Modifier.size(46.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
                            Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.height(14.dp))
                    }
                    if (title != null) {
                        Text(
                            title,
                            style = if (centered) ClearType.Title.copy(fontSize = 19.sp, lineHeight = 24.sp) else ClearType.Headline,
                            color = c.ink,
                            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    Column(Modifier.heightIn(max = 420.dp).fadingVerticalScroll()) { content() }
                    if (confirm != null || dismiss != null) {
                        Spacer(Modifier.height(20.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, if (centered) Alignment.CenterHorizontally else Alignment.End),
                        ) {
                            val each = if (centered) Modifier.weight(1f) else Modifier
                            if (dismiss != null) {
                                GlassPill(onClick = { (onDismissButton ?: onDismiss)() }, height = 46.dp, modifier = each) {
                                    Text(dismiss, style = ClearType.BodyStrong, color = c.ink, maxLines = 1)
                                }
                            }
                            if (confirm != null) {
                                GlassPill(
                                    onClick = { if (confirmEnabled) onConfirm() },
                                    tint = if (confirmEnabled) tint else c.inkFaint,
                                    height = 46.dp,
                                    modifier = each,
                                ) { Text(confirm, style = ClearType.BodyStrong, color = Color.White, maxLines = 1) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GlassSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    maxHeightFraction: Float = 0.86f,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = clear
    GlassOverlay(animatesOut = true) {
        val leaving = LocalOverlayPresence.current?.leaving == true
        BackHandler(enabled = !leaving, onBack = onDismiss)
        val appear = rememberOverlayAppear(enter = SheetEnter, exit = SheetExit)
        val density = LocalDensity.current
        val scope = rememberCoroutineScope()
        val drag = remember { Animatable(0f) }
        var height by remember { mutableStateOf(0f) }
        val overlayHeight = LocalGlassOverlayHost.current?.size?.height ?: 0
        Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.BottomCenter) {
            Scrim(appear, onDismiss)
            val maxH = with(density) { if (overlayHeight > 0) (overlayHeight * maxHeightFraction).toDp() else 640.dp }
            GlassCard(
                Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 10.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxH)
                    .onSizeChanged { height = it.height.toFloat() }
                    .floatingLayer {
                        val travel = size.height + 48.dp.toPx()
                        translationY = (1f - appear.value) * travel + drag.value
                        val up = (-drag.value).coerceAtLeast(0f)
                        if (up > 0f && size.height > 0f) {
                            scaleY = 1f + up / size.height * 0.5f
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        }
                    }
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .draggable(
                        rememberDraggableState { delta ->
                            val cur = drag.value
                            val next = if (cur + delta < 0f) cur + delta * 0.25f else cur + delta
                            scope.launch { drag.snapTo(next.coerceAtLeast(-with(density) { 40.dp.toPx() })) }
                        },
                        Orientation.Vertical,
                        enabled = !leaving,
                        onDragStopped = { velocity ->
                            if (drag.value > height * 0.3f || velocity > 1200f) {
                                val travel = height + with(density) { 48.dp.toPx() }
                                val from = 1f - (drag.value / travel).coerceIn(0f, 1f)
                                drag.snapTo(0f)
                                appear.snapTo(from)
                                onDismiss()
                            } else {
                                drag.animateTo(0f, spring(MotionSettings.damping(0.7f), MotionSettings.stiffness(500f)), velocity)
                            }
                        },
                    ),
                shape = RoundedRectangle(30.dp),
                wash = c.frost,
                blur = 16.dp,
            ) {
                Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(36.dp, 5.dp).clip(Capsule).background(c.inkFaint.copy(alpha = 0.35f)))
                }
                if (title != null) {
                    Text(title, style = ClearType.Headline, color = c.ink, modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp))
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            style = ClearType.Label,
                            color = c.inkSoft,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                } else {
                    Spacer(Modifier.height(8.dp))
                }
                content()
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

private val SheetEnter = spring<Float>(dampingRatio = 0.74f, stiffness = 380f, visibilityThreshold = 0.001f)
private val SheetExit = spring<Float>(dampingRatio = 1f, stiffness = 600f, visibilityThreshold = 0.001f)

@Composable
fun GlassRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Color = Candy.Sky,
    value: String? = null,
    destructive: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = clear
    Row(
        modifier.fillMaxWidth().pressable(onClick).padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            val blob = if (destructive) Candy.Tomato else accent
            Box(Modifier.size(34.dp).clip(RoundedRectangle(11.dp)).background(blob.copy(alpha = if (c.dark) 0.26f else 0.16f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = blob, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(14.dp))
        }
        Text(label, style = ClearType.BodyStrong, color = if (destructive) Candy.Tomato else c.ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (value != null) Text(value, style = ClearType.Label, color = c.inkSoft, modifier = Modifier.padding(start = 8.dp))
        trailing?.invoke()
    }
}

data class GlassMenuItem(
    val label: String,
    val icon: ImageVector? = null,
    val destructive: Boolean = false,
    val section: String? = null,
    val trail: MenuTrail = MenuTrail.None,
    val onClick: () -> Unit,
)

sealed interface MenuTrail {
    object None : MenuTrail
    object Chevron : MenuTrail
    data class Switch(val on: Boolean) : MenuTrail
}

private const val MenuGoneMillis = 220L
private val MenuLightWash = Color.White.copy(alpha = 0.50f)
private val MenuDarkWash = Color(0xFF101014).copy(alpha = 0.54f)

@Composable
fun MenuCard(modifier: Modifier = Modifier, shape: Shape = RoundedRectangle(24.dp), content: @Composable ColumnScope.() -> Unit) {
    val c = clear
    val luminance = rememberGlassLuminance()
    GlassCard(
        modifier
            .graphicsLayer {
                alpha = if (luminance == null || luminance.measured) 1f else 0f
                shadowElevation = 10.dp.toPx()
                this.shape = shape
                clip = false
            }
            .border(1.dp, if (c.dark) Color.White.copy(alpha = 0.16f) else c.ink.copy(alpha = 0.10f), shape),
        shape = shape,
        wash = if (c.dark) MenuDarkWash else MenuLightWash,
        blur = 16.dp,
        styleOverride = GlassSettings.style.copy(brightness = GlassSettings.style.brightness + if (c.dark) -0.3f else 0.08f),
        luminance = luminance,
    ) {
        val ink = adaptiveInk(luminance, c.ink)
        CompositionLocalProvider(LocalGlassInk provides ink, LocalMenuInk provides ink) { content() }
    }
}

@Composable
internal fun MenuSectionLabel(text: String) {
    Text(
        text,
        style = ClearType.Eyebrow,
        color = LocalGlassInk.current.copy(alpha = 0.55f),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
    )
}

@Composable
internal fun RowScope.MenuRowFace(item: GlassMenuItem, onPress: (() -> Unit)? = null) {
    val ink = LocalGlassInk.current
    val face: @Composable RowScope.() -> Unit = {
        if (item.icon != null) {
            Icon(
                item.icon,
                null,
                tint = if (item.destructive) Candy.Tomato else ink.copy(alpha = 0.85f),
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
        }
        Text(
            item.label,
            style = ClearType.Body,
            color = if (item.destructive) Candy.Tomato else ink,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (onPress != null) {
        Row(Modifier.weight(1f).pressable(onPress), verticalAlignment = Alignment.CenterVertically, content = face)
    } else {
        face()
    }
    when (val trail = item.trail) {
        MenuTrail.None -> Unit
        MenuTrail.Chevron -> {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.ChevronRight, null, tint = ink.copy(alpha = 0.4f), modifier = Modifier.size(16.dp))
        }
        is MenuTrail.Switch -> {
            Spacer(Modifier.width(10.dp))
            GlassToggle(trail.on, { item.onClick() }, accent = Candy.Sky)
        }
    }
}

@Composable
internal fun MenuRows(items: List<GlassMenuItem>, onChoose: (GlassMenuItem) -> Unit) {
    var section: String? = null
    items.forEach { item ->
        item.section?.let { if (it != section) MenuSectionLabel(it) }
        section = item.section
        val switching = item.trail is MenuTrail.Switch
        Row(
            Modifier.fillMaxWidth()
                .then(if (switching) Modifier else Modifier.pressable({ onChoose(item) }))
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MenuRowFace(item, onPress = if (switching) ({ item.onClick() }) else null)
        }
    }
}

@Composable
internal fun windowResized(): Boolean {
    val config = LocalConfiguration.current
    val now = config.screenWidthDp to config.screenHeightDp
    val first = remember { now }
    return now != first
}

@Composable
fun GlassMenu(
    anchor: Rect,
    onDismiss: () -> Unit,
    items: List<GlassMenuItem>,
) {
    if (isMorphAnchor(anchor, LocalDensity.current)) {
        MorphButtonSurface(anchor, open = true, onDismiss = onDismiss, onGone = {}, items = items)
        return
    }
    var closing by remember { mutableStateOf(false) }
    GlassMenuLayout(anchor, onDismiss) {
        Spacer(Modifier.height(6.dp))
        MenuRows(items) { item ->
            if (!closing) {
                closing = true
                onDismiss()
                Handler(Looper.getMainLooper()).postDelayed({ item.onClick() }, MenuGoneMillis)
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
fun GlassMenuLayout(
    anchor: Rect,
    onDismiss: () -> Unit,
    width: Dp = 236.dp,
    maxHeight: Dp = 480.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassMenuLayoutContent(anchor, onDismiss, width, menuMaxHeight(maxHeight)) { content() }
}

@Composable
private fun GlassMenuLayoutContent(
    anchor: Rect,
    onDismiss: () -> Unit,
    width: Dp,
    maxHeight: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassOverlay(animatesOut = true) {
        val leaving = LocalOverlayPresence.current?.leaving == true
        BackHandler(enabled = !leaving, onBack = onDismiss)
        val resized = windowResized()
        LaunchedEffect(resized) { if (resized) onDismiss() }
        val host = LocalGlassOverlayHost.current ?: return@GlassOverlay
        val bars = WindowInsets.systemBars
        val view = LocalView.current
        val appear = rememberOverlayAppear(enter = GlassMotion.unfold(), exit = GlassMotion.fold())
        val lag = remember { Animatable(0f) }
        LaunchedEffect(leaving) {
            if (!leaving) lag.animateTo(1f, GlassMotion.unfoldLag()) else lag.animateTo(0f, GlassMotion.fold())
        }
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss))
        val local = Rect(host.windowToLocal(anchor.topLeft), host.windowToLocal(anchor.bottomRight))
        val margin = with(LocalDensity.current) { 12.dp.toPx() }
        var fromRight by remember { mutableStateOf(true) }
        var fromBelow by remember { mutableStateOf(true) }
        Layout(
            content = {
                MenuCard(
                    Modifier
                        .width(width)
                        .floatingLayer {
                            val p = appear.value
                            scaleX = lerp(0.5f, 1f, p).coerceAtLeast(0.2f)
                            scaleY = lerp(0.35f, 1f, lag.value).coerceAtLeast(0.2f)
                            transformOrigin = TransformOrigin(if (fromRight) 1f else 0f, if (fromBelow) 0f else 1f)
                            alpha = if (resized) 0f else (p * 1.6f).coerceIn(0f, 1f)
                        },
                ) {
                    Column(Modifier.heightIn(max = maxHeight).fadingVerticalScroll(), content = content)
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { measurables, constraints ->
            val p = measurables.first().measure(Constraints(maxWidth = constraints.maxWidth, maxHeight = constraints.maxHeight))
            val origin = host.originInWindow
            val root = view.rootView
            val barTop = (bars.getTop(this) - origin.y).coerceAtLeast(0f)
            val barBottom = (bars.getBottom(this) - (root.height - origin.y - constraints.maxHeight)).coerceAtLeast(0f)
            val barLeft = (bars.getLeft(this, layoutDirection) - origin.x).coerceAtLeast(0f)
            val barRight = (bars.getRight(this, layoutDirection) - (root.width - origin.x - constraints.maxWidth)).coerceAtLeast(0f)
            layout(constraints.maxWidth, constraints.maxHeight) {
                val right = local.center.x > constraints.maxWidth / 2f
                fromRight = right
                val x = if (right) (local.right - p.width) else local.left
                val below = local.bottom + 6f + p.height < constraints.maxHeight - barBottom - margin
                fromBelow = below
                val y = if (below) local.bottom + 6f else local.top - 6f - p.height
                val minX = barLeft + margin
                val maxX = (constraints.maxWidth - barRight - p.width - margin).coerceAtLeast(minX)
                val minY = barTop + margin
                val maxY = (constraints.maxHeight - barBottom - p.height - margin).coerceAtLeast(minY)
                p.place(IntOffset(x.coerceIn(minX, maxX).roundToInt(), y.coerceIn(minY, maxY).roundToInt()))
            }
        }
    }
}

@Composable
fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    error: Boolean = false,
    focus: FocusRequester? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = true,
) {
    val c = clear
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        textStyle = ClearType.Body.copy(color = c.ink),
        cursorBrush = SolidColor(Candy.Sky),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = modifier
            .fillMaxWidth()
            .typingLayer()
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier),
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().clip(RoundedRectangle(16.dp))
                    .background(if (c.dark) Color.White.copy(alpha = 0.07f) else c.ink.copy(alpha = 0.05f))
                    .then(if (error) Modifier.background(Candy.Tomato.copy(alpha = 0.12f)) else Modifier)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                if (value.isEmpty()) Text(placeholder, style = ClearType.Body, color = if (error) Candy.Tomato else c.inkSoft)
                inner()
            }
        },
    )
}

@Composable
fun GlassToast(text: String, action: String?, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val c = clear
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, GlassMotion.morph()) }
    val luminance = rememberGlassLuminance(enabled = true)
    val ink = adaptiveInk(luminance, c.ink)
    Row(
        modifier
            .floatingLayer {
                val p = appear.value
                translationY = (1f - p) * 24.dp.toPx()
                alpha = p.coerceIn(0f, 1f)
            }
            .widthIn(max = 520.dp)
            .glass(Capsule, c.frost, blur = 12.dp, lensHeight = 12.dp, lensAmount = 24.dp, luminance = luminance)
            .padding(start = 20.dp, end = if (action != null) 6.dp else 20.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = ClearType.Label, color = ink, modifier = Modifier.weight(1f, fill = false).padding(vertical = 8.dp), maxLines = 3)
        if (action != null) {
            Spacer(Modifier.width(10.dp))
            GlassPill(onClick = onAction, tint = Candy.Sky, height = 38.dp, horizontalPadding = 14.dp) {
                Text(action, style = ClearType.Label, color = Color.White)
            }
        }
    }
}
