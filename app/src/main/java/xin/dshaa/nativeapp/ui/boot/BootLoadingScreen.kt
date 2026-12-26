package xin.dshaa.nativeapp.ui.boot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.*
import xin.dshaa.core.plugins.LoadingSpec
import xin.dshaa.nativeapp.data.LoadingSnapshot
import xin.dshaa.ui.design.glass.AuroraMoods
import xin.dshaa.ui.design.glass.AuroraScreen
import xin.dshaa.ui.design.glass.Candy
import xin.dshaa.ui.design.glass.ClearType
import xin.dshaa.ui.design.glass.GlassCard
import xin.dshaa.ui.design.glass.GlassLoader
import xin.dshaa.ui.design.glass.GlassPill
import xin.dshaa.ui.design.glass.RoundedRectangle
import xin.dshaa.ui.design.glass.clear

/** No AppViewModel, shell bindings, JS, file/network or plugin action callbacks. */
@Composable
fun BootLoadingScreen(
    snapshot: LoadingSnapshot?,
    state: BootState,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    onUseDefault: (() -> Unit)? = null,
    onOpenRecovery: (() -> Unit)? = null,
) {
    val declaration = remember(snapshot?.revision, snapshot?.loading) {
        snapshot?.loading?.let { value ->
            runCatching { LoadingSpec.parse(LoadingSpec.declaration(value)).loading }.getOrNull()
        }
    }
    AuroraScreen(AuroraMoods.Welcome) {
        Column(modifier.fillMaxSize()) {
            if (state.status == BootStatus.FAILED || declaration == null) {
                BootRecoveryContent(state, onRetry, onUseDefault, onOpenRecovery)
            } else {
                Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                    LoadingNode(remember(declaration.treeJson) { Json.parseToJsonElement(declaration.treeJson).jsonObject }, state)
                }
            }
        }
    }
}

/** Minimal host fallback, independent of built-in or third-party loading implementation. */
@Composable
private fun BootRecoveryContent(state: BootState, onRetry: (() -> Unit)?, onUseDefault: (() -> Unit)?, onOpenRecovery: (() -> Unit)?) {
    val cl = clear
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        GlassCard(Modifier.fillMaxWidth(), shape = RoundedRectangle(28.dp), wash = cl.frost, blur = 18.dp) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (state.status != BootStatus.FAILED) {
                    GlassLoader(size = 52.dp, color = Candy.Sky)
                    Spacer(Modifier.height(14.dp))
                }
                Text(if (state.status == BootStatus.FAILED) "启动未完成" else "正在启动鲸歌", style = ClearType.Headline, color = cl.ink)
                Spacer(Modifier.height(8.dp))
                Text((state.failure ?: state.message).take(2000), style = ClearType.Body, color = cl.inkSoft)
                if (onRetry != null || onUseDefault != null || onOpenRecovery != null) {
                    Spacer(Modifier.height(16.dp))
                    if (onRetry != null) {
                        GlassPill(onClick = onRetry, tint = Candy.Sky, height = 44.dp, modifier = Modifier.fillMaxWidth()) {
                            Text("重试", style = ClearType.BodyStrong, color = Color.White)
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (onUseDefault != null) {
                        GlassPill(onClick = onUseDefault, height = 42.dp, modifier = Modifier.fillMaxWidth()) {
                            Text("使用默认加载页", style = ClearType.BodyStrong, color = cl.ink)
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (onOpenRecovery != null) {
                        TextButton(onClick = onOpenRecovery) { Text("管理插件 / 修复角色", color = Candy.Sky) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingNode(node: JsonObject, state: BootState) {
    fun text(key: String): String? = (node[key] as? JsonPrimitive)?.contentOrNull
    fun number(key: String, fallback: Float = 0f): Float = (node[key] as? JsonPrimitive)?.floatOrNull ?: fallback
    val type = text("type").orEmpty()
    var modifier: Modifier = Modifier
    if (node.containsKey("corner")) modifier = modifier.clip(RoundedCornerShape(number("corner").dp))
    if (node.containsKey("background")) modifier = modifier.background(loadingColor(text("background")))
    modifier = modifier.padding(number("padding").dp)
    val children = (node["children"] as? JsonArray).orEmpty()
    val align = text("align") ?: "center"
    when (type) {
        "column" -> Column(modifier, verticalArrangement = Arrangement.spacedBy(number("gap").dp), horizontalAlignment = when (align) {
            "start" -> Alignment.Start
            "end" -> Alignment.End
            else -> Alignment.CenterHorizontally
        }) { children.forEach { LoadingNode(it.jsonObject, state) } }
        "row" -> Row(modifier, horizontalArrangement = Arrangement.spacedBy(number("gap").dp), verticalAlignment = when (align) {
            "start" -> Alignment.Top
            "end" -> Alignment.Bottom
            else -> Alignment.CenterVertically
        }) { children.forEach { LoadingNode(it.jsonObject, state) } }
        "stack" -> Box(modifier, contentAlignment = when (align) {
            "start" -> Alignment.TopStart
            "end" -> Alignment.BottomEnd
            else -> Alignment.Center
        }) { children.forEach { LoadingNode(it.jsonObject, state) } }
        "text" -> Text(
            text = text("bind")?.let(state::binding) ?: text("text").orEmpty(),
            modifier = modifier,
            color = loadingColor(text("color") ?: "text"),
            fontSize = number("size", 16f).sp,
            fontWeight = when (text("weight")) { "bold" -> FontWeight.Bold; "medium" -> FontWeight.Medium; else -> FontWeight.Normal },
        )
        "progress" -> {
            val progress = (node["value"] as? JsonPrimitive)?.floatOrNull
            if (progress == null) CircularProgressIndicator(modifier = modifier, color = loadingColor(text("color") ?: "brand"))
            else CircularProgressIndicator(progress = { progress }, modifier = modifier, color = loadingColor(text("color") ?: "brand"))
        }
        "icon" -> Icon(
            imageVector = when (text("name")) { "extension" -> Icons.Rounded.Extension; "hourglass" -> Icons.Rounded.HourglassEmpty; "info" -> Icons.Rounded.Info; else -> Icons.Rounded.Waves },
            contentDescription = null,
            modifier = modifier.size(number("size", 32f).dp),
            tint = loadingColor(text("color") ?: "brand"),
        )
        "spacer" -> Spacer(modifier.size(number("size", 12f).dp))
        "divider" -> HorizontalDivider(modifier)
    }
}

@Composable
private fun loadingColor(token: String?): Color {
    val colors = MaterialTheme.colorScheme
    return when (token) {
        "background" -> colors.background
        "surface" -> colors.surface
        "brand" -> colors.primary
        "sub" -> colors.onSurfaceVariant
        "faint" -> colors.onSurfaceVariant.copy(alpha = 0.65f)
        "warn" -> colors.error
        else -> colors.onSurface
    }
}
