package xin.dshaa.nativeapp.pluginui

import android.annotation.SuppressLint
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xin.dshaa.core.plugins.PluginClientEntry
import xin.dshaa.core.plugins.PluginRecord
import xin.dshaa.nativeapp.data.PluginStore
import xin.dshaa.ui.design.theme.DshTheme
import xin.dshaa.ui.design.theme.DshTheme2
import java.io.File

/**
 * M84-G：**插件整页**——把插件自己的 `dsh.client` / `exports["./client"]` 跑成全屏页面。
 *
 * 完整复用 [InAppPluginClientWebView]：自带 `DSHNative` 桥、`PluginWebServerRouter`（`ctx.webServer`）、
 * 实时会话快照、主题 Token 同步与外链跳转。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PluginPageScreen(
    record: PluginRecord,
    title: String,
    onBack: () -> Unit,
) {
    val c = DshTheme2.colors
    val entry = remember(record.path) { PluginClientEntry.resolve(File(record.path)) }
    var activeTitle by remember(title) { mutableStateOf(title) }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(c.background)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().background(c.surface).padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = c.text)
            }
            Column(Modifier.weight(1f)) {
                Text(activeTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = c.text)
                Text(
                    "插件页面 · ${record.name}",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.faint,
                )
            }
        }
        if (entry !is PluginClientEntry.Result.Resolved) {
            Text(
                "这个插件没有可运行的整页：${(entry as PluginClientEntry.Result.Unsupported).reason}",
                Modifier.padding(20.dp),
                color = c.warn,
            )
            return@Column
        }
        InAppPluginClientWebView(
            record = record,
            slotsFilter = "*",
            containerKind = "page",
            modifier = Modifier.fillMaxSize(),
            onTitleChanged = { activeTitle = it },
            onCloseRequested = onBack,
        )
    }
}

/** 插件整页的 Activity 入口（插件详情里「以整页打开」用）。 */
class PluginPageActivity : androidx.activity.ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val pluginId = intent.getStringExtra(EXTRA_PLUGIN_ID).orEmpty()
        val routeId = intent.getStringExtra(EXTRA_ROUTE_ID).orEmpty()
        val record = PluginStore(applicationContext).list().firstOrNull { it.id == pluginId }
        if (record == null) {
            finish()
            return
        }
        val route = record.routes.firstOrNull { it.id == routeId }
        setContent {
            DshTheme {
                PluginPageScreen(
                    record = record,
                    title = route?.title ?: record.name,
                    onBack = { finish() },
                )
            }
        }
    }

    companion object {
        private const val EXTRA_PLUGIN_ID = "plugin_id"
        private const val EXTRA_ROUTE_ID = "route_id"

        /** 打开插件整页；支持路由页与任意带 client UI 的插件。 */
        fun open(context: android.content.Context, record: PluginRecord, routeId: String): Boolean {
            if (record.routes.none { it.id == routeId } && !record.clientUi) return false
            val intent = android.content.Intent(context, PluginPageActivity::class.java)
                .putExtra(EXTRA_PLUGIN_ID, record.id)
                .putExtra(EXTRA_ROUTE_ID, routeId)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return true
        }
    }
}
