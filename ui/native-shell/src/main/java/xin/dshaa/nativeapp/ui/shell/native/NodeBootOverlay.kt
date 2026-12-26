package xin.dshaa.nativeapp.ui.shell.native

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import xin.dshaa.ui.design.glass.Candy
import xin.dshaa.ui.design.glass.ClearType
import xin.dshaa.ui.design.glass.GlassCard
import xin.dshaa.ui.design.glass.GlassLoader
import xin.dshaa.ui.design.glass.GlassPill
import xin.dshaa.ui.design.glass.RoundedRectangle
import xin.dshaa.ui.design.glass.clear
import xin.dshaa.ui.design.theme.DshTheme2
import xin.dshaa.ui.shellapi.NodeBootProgressUi

/**
 * docs/190-C：Node 启动小卡片（非模态、Artefact 液态玻璃浮卡）。
 */
@Composable
fun NodeBootOverlay(
    progress: NodeBootProgressUi,
    logs: List<String>,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onStop: () -> Unit,
) {
    if (!progress.visible) return
    val c = DshTheme2.colors
    val cl = clear
    var showLogs by remember(progress.startedAtMs) { mutableStateOf(progress.failed) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(progress.phase, progress.startedAtMs) {
        nowMs = System.currentTimeMillis()
        while (progress.busy) {
            delay(500)
            nowMs = System.currentTimeMillis()
        }
    }
    val elapsedSec = if (progress.startedAtMs > 0L) {
        ((nowMs - progress.startedAtMs) / 1000L).coerceAtLeast(0L)
    } else {
        0L
    }

    Box(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedRectangle(26.dp),
            wash = cl.frost,
            blur = 16.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (progress.busy) {
                        GlassLoader(size = 22.dp, color = Candy.Sky)
                    } else {
                        Icon(
                            imageVector = when {
                                progress.failed -> Icons.Rounded.ErrorOutline
                                progress.ready -> Icons.Rounded.CheckCircle
                                else -> Icons.Rounded.Memory
                            },
                            contentDescription = null,
                            tint = when {
                                progress.failed -> Candy.Tomato
                                progress.ready -> Candy.Lime
                                else -> Candy.Sky
                            },
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = when (progress.phase) {
                            "extracting" -> "准备 Node 运行时 · ${progress.percent}%"
                            "starting" -> "启动 Node 宿主…"
                            "restarting" -> "重启 Node 宿主（第 ${progress.attempt} 次）…"
                            "ready" -> "Node 宿主已就绪"
                            "failed" -> "Node 宿主启动失败"
                            else -> "Node 宿主"
                        },
                        style = ClearType.BodyStrong,
                        color = cl.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text("已用 ${elapsedSec}s", style = ClearType.Caption, color = cl.inkFaint)
                }

                if (progress.busy) {
                    Spacer(Modifier.height(8.dp))
                    if (progress.phase == "extracting") {
                        LinearProgressIndicator(
                            progress = { (progress.percent.coerceIn(0, 100)) / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = Candy.Sky,
                            trackColor = cl.line,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = Candy.Sky,
                            trackColor = cl.line,
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                val detail = if (progress.failed) progress.error.ifBlank { progress.detail } else progress.detail
                if (detail.isNotBlank()) {
                    Text(
                        detail,
                        style = ClearType.Caption,
                        color = if (progress.failed) Candy.Tomato else cl.inkSoft,
                        maxLines = if (progress.failed) 4 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (progress.phase == "extracting" && progress.percent < 100) {
                    Text(
                        "首次解压约 1.2GB（约 1 分钟），之后 1–3 秒。",
                        style = ClearType.Caption,
                        color = cl.inkFaint,
                    )
                }

                if (showLogs) {
                    Spacer(Modifier.height(6.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 132.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        if (logs.isEmpty()) {
                            Text("还没有宿主日志。", style = ClearType.Caption, color = cl.inkFaint)
                        } else {
                            logs.takeLast(30).forEach { line ->
                                Text(
                                    line,
                                    style = ClearType.Mono,
                                    color = cl.inkSoft,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassPill(onClick = onDismiss, height = 34.dp, horizontalPadding = 12.dp) {
                        Text("收起", style = ClearType.Caption, color = cl.ink)
                    }
                    GlassPill(onClick = { showLogs = !showLogs }, height = 34.dp, horizontalPadding = 12.dp) {
                        Text(if (showLogs) "收起日志" else "日志", style = ClearType.Caption, color = Candy.Sky)
                    }
                    if (progress.busy) {
                        GlassPill(onClick = onStop, tint = Candy.Tomato, height = 34.dp, horizontalPadding = 12.dp) {
                            Text("取消", style = ClearType.Caption, color = androidx.compose.ui.graphics.Color.White)
                        }
                    }
                    if (progress.failed) {
                        GlassPill(onClick = onRetry, tint = c.brand, height = 34.dp, horizontalPadding = 12.dp) {
                            Text("重试", style = ClearType.Caption, color = androidx.compose.ui.graphics.Color.White)
                        }
                    }
                }
            }
        }
    }
}
