package xin.dshaa.nativeapp.pluginui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.flow.collectLatest
import org.json.JSONArray
import org.json.JSONObject
import xin.dshaa.core.plugins.ContainerSpec
import xin.dshaa.core.plugins.PluginClientEntry
import xin.dshaa.core.plugins.PluginRecord
import xin.dshaa.nativeapp.fish.BigFish
import xin.dshaa.nativeapp.fish.FishSnapshot
import xin.dshaa.nativeapp.fish.FishState
import java.io.ByteArrayInputStream
import java.io.File

internal const val PLUGIN_HOST_DOMAIN = "dsh-plugin.local"
internal const val PLUGIN_BRIDGE_NAME = "DSHNative"

/**
 * 应用内嵌 DSH 客户端插件宿主（无需 Android 悬浮窗系统权限！）。
 *
 * 将任意原生 `dsh.client` / `exports["./client"]` 插件的槽位（`sidebar.footer.action`、
 * `sidebar.panellist`、`conversation.session.header.utilities`、`conversation.input.right`、
 * `conversation.composer.dock`、`settings.section`、`main`、`shell.overlay` 等）直接渲染在
 * 应用对应的 Compose 容器内，并完整接通 `PluginWebServerRouter`（`ctx.webServer`）、
 * `BigFish` 实时会话状态、`localStorage`/KV 持久化、主题 Token 同步与外部链接打开。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppPluginClientWebView(
    record: PluginRecord,
    slotsFilter: String,
    containerKind: String = "inapp",
    modifier: Modifier = Modifier,
    autoHeightDp: Int? = null,
    onTitleChanged: ((String) -> Unit)? = null,
    onCloseRequested: (() -> Unit)? = null,
) {
    val resolved = remember(record.path) { PluginClientEntry.resolve(File(record.path)) }
    if (resolved !is PluginClientEntry.Result.Resolved) return

    var measuredHeightDp by remember(record.id, slotsFilter) { mutableIntStateOf(autoHeightDp ?: 0) }
    val webRef = remember(record.id, slotsFilter) { arrayOfNulls<WebView>(1) }
    val main = remember { Handler(Looper.getMainLooper()) }

    DisposableEffect(record.id, slotsFilter) {
        onDispose {
            val view = webRef[0]
            webRef[0] = null
            view?.let {
                runCatching { it.loadUrl("about:blank") }
                runCatching { it.removeJavascriptInterface(PLUGIN_BRIDGE_NAME) }
                runCatching { it.destroy() }
            }
        }
    }

    LaunchedEffect(record.id, slotsFilter) {
        BigFish.state.collectLatest { snap ->
            val web = webRef[0] ?: return@collectLatest
            val json = buildClientSessionJson(snap)
            val quoted = JSONObject.quote(json)
            main.post {
                web.evaluateJavascript("window.__clientSession && window.__clientSession($quoted);", null)
            }
        }
    }

    val effectiveModifier = if (autoHeightDp != null) {
        modifier
            .fillMaxWidth()
            .height(measuredHeightDp.coerceIn(0, 420).dp)
    } else {
        modifier
    }

    AndroidView(
        modifier = effectiveModifier,
        factory = { ctx ->
            val appCtx = ctx.applicationContext
            val bridge = InAppClientBridge(
                context = appCtx,
                record = record,
                containerKind = containerKind,
                webProvider = { webRef[0] },
                onHeightDp = { h ->
                    if (autoHeightDp != null) {
                        main.post { measuredHeightDp = h.coerceIn(0, 420) }
                    }
                },
                onTitle = { t -> onTitleChanged?.let { cb -> main.post { cb(t) } } },
                onClose = { onCloseRequested?.let { cb -> main.post { cb() } } },
            )
            WebView(ctx).apply {
                webRef[0] = this
                setBackgroundColor(Color.TRANSPARENT)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    mediaPlaybackRequiresUserGesture = false
                    cacheMode = WebSettings.LOAD_DEFAULT
                }
                addJavascriptInterface(bridge, PLUGIN_BRIDGE_NAME)
                webViewClient = PluginClientWebViewClient(
                    record = record,
                    assets = appCtx.assets,
                    onOpenExternal = { url -> openExternalUrl(appCtx, url) },
                )
                val url = buildHostUrl(
                    record = record,
                    entry = resolved.entry,
                    containerKind = containerKind,
                    slotsFilter = slotsFilter,
                )
                loadUrl(url)
            }
        },
    )
}

/**
 * 将某个宿主槽位（支持逗号分隔多个槽位名）对应的所有已启用且确实声明了该槽位的客户端插件
 * 纵向挂载到应用内；未声明该槽位的插件不会创建 WebView（零性能浪费）。
 */
@Composable
fun InAppClientSlotHost(
    records: List<PluginRecord>,
    slotName: String,
    modifier: Modifier = Modifier,
) {
    val wantedSlots = remember(slotName) {
        slotName.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }
    if (wantedSlots.isEmpty()) return
    val active = remember(records, wantedSlots) {
        records.filter { record ->
            if (!record.enabled || !record.clientUi) return@filter false
            val dir = File(record.path)
            val resolved = PluginClientEntry.resolve(dir) as? PluginClientEntry.Result.Resolved
                ?: return@filter false
            val declared = PluginClientEntry.detectSlots(dir, resolved.entry)
            "*" in wantedSlots || declared.any { it in wantedSlots }
        }
    }
    if (active.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        active.forEach { record ->
            key(record.id, slotName) {
                InAppPluginClientWebView(
                    record = record,
                    slotsFilter = slotName,
                    containerKind = "inapp",
                    autoHeightDp = 0,
                )
            }
        }
    }
}

internal fun buildHostUrl(
    record: PluginRecord,
    entry: String,
    containerKind: String,
    slotsFilter: String,
): String = "https://$PLUGIN_HOST_DOMAIN/host/index.html" +
    "?plugin=${Uri.encode(record.id)}" +
    "&entry=${Uri.encode(entry)}" +
    "&name=${Uri.encode(record.name)}" +
    "&container=${Uri.encode(containerKind)}" +
    "&slots=${Uri.encode(slotsFilter)}"

internal fun buildClientSessionJson(snapshot: FishSnapshot): String {
    val running = snapshot.state == FishState.THINKING ||
        snapshot.state == FishState.WORKING ||
        snapshot.state == FishState.WAITING
    val pending = JSONArray()
    if (snapshot.state == FishState.WAITING) pending.put(JSONObject().put("kind", "approval"))
    return JSONObject()
        .put("running", running)
        .put("nodes", JSONArray())
        .put("pending", pending)
        .put("sessionId", "dsh-native")
        .put("state", snapshot.state.name)
        .put("caption", snapshot.message.take(120))
        .put("reply", snapshot.reply ?: JSONObject.NULL)
        .put("replySeq", snapshot.replySeq)
        .put("tokens", snapshot.tokens)
        .put("tokensSeq", snapshot.tokensSeq)
        .toString()
}

internal fun openExternalUrl(context: Context, rawUrl: String) {
    val url = rawUrl.trim()
    if (!url.startsWith("https://") && !url.startsWith("http://")) return
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        Log.w("DshClientHost", "openExternalUrl failed ($url): ${it.message}")
    }
}

internal class PluginClientWebViewClient(
    private val record: PluginRecord,
    private val assets: android.content.res.AssetManager,
    private val onOpenExternal: (String) -> Unit,
) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val url = request?.url ?: return true
        if (url.scheme == "https" && url.host == PLUGIN_HOST_DOMAIN) return false
        if (url.scheme == "https" || url.scheme == "http") {
            onOpenExternal(url.toString())
        }
        return true
    }

    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
        val url = request?.url ?: return forbidden()
        if (url.scheme != "https" || url.host != PLUGIN_HOST_DOMAIN) return forbidden()
        val path = url.path.orEmpty()
        return when {
            path.startsWith("/host/") -> serveAsset(path.removePrefix("/host/"))
            path.startsWith("/plugin/") -> servePluginFile(path.removePrefix("/plugin/"))
            else -> {
                val query = url.encodedQuery?.takeIf { it.isNotEmpty() }?.let { "?$it" }.orEmpty()
                val res = PluginWebServerRouter.dispatchSync(
                    preferredPluginId = record.id,
                    method = request.method ?: "GET",
                    url = path + query,
                    headers = request.requestHeaders.orEmpty(),
                )
                if (res.handled) res.toWebResourceResponse("https://$PLUGIN_HOST_DOMAIN") else notFound()
            }
        }
    }

    private fun serveAsset(relative: String): WebResourceResponse {
        val clean = relative.substringBefore('?').substringBefore('#').trimStart('/')
        val segments = clean.split('/')
        if (clean.isEmpty() || clean.contains('\\') || clean.contains('\u0000') ||
            segments.any { it.isEmpty() || it == "." || it == ".." }
        ) {
            return notFound()
        }
        return runCatching {
            response(assets.open("client-host/$clean"), mimeOf(clean))
        }.getOrElse { notFound() }
    }

    private fun servePluginFile(rest: String): WebResourceResponse {
        val clean = rest.substringBefore('?').substringBefore('#')
        if (clean.isBlank() || clean.contains("..")) return notFound()
        val root = File(record.path).canonicalFile
        val candidates = LinkedHashSet<String>()
        candidates += clean
        if (clean.startsWith("media/")) candidates += clean.removePrefix("media/")
        candidates += "assets/$clean"
        candidates += "public/$clean"
        if (clean.endsWith(".png")) {
            candidates.toList().forEach { candidates += it.removeSuffix(".png") + ".webp" }
        }
        for (candidate in candidates) {
            val file = runCatching { File(root, candidate).canonicalFile }.getOrNull() ?: continue
            if (file.path != root.path && !file.path.startsWith(root.path + File.separator)) continue
            if (!file.isFile) continue
            return runCatching { response(file.inputStream(), mimeOf(file.name)) }.getOrElse { notFound() }
        }
        return notFound()
    }

    private fun response(stream: java.io.InputStream, mime: String) = WebResourceResponse(
        mime,
        if (mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json")) "UTF-8" else null,
        200,
        "OK",
        mapOf(
            "Access-Control-Allow-Origin" to "https://$PLUGIN_HOST_DOMAIN",
            "Cache-Control" to "no-cache",
            "Content-Security-Policy" to
                "default-src 'self' https://$PLUGIN_HOST_DOMAIN data: blob: 'unsafe-inline' 'unsafe-eval'; " +
                "connect-src 'self' https://$PLUGIN_HOST_DOMAIN; frame-ancestors 'none'",
        ),
        stream,
    )

    private fun notFound() = WebResourceResponse(
        "text/plain",
        "UTF-8",
        404,
        "Not Found",
        mapOf("Access-Control-Allow-Origin" to "https://$PLUGIN_HOST_DOMAIN"),
        ByteArrayInputStream("not found".toByteArray()),
    )

    private fun forbidden() = WebResourceResponse(
        "text/plain",
        "UTF-8",
        403,
        "Forbidden",
        mapOf("Cache-Control" to "no-store"),
        ByteArrayInputStream("blocked by plugin sandbox".toByteArray()),
    )

    private fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> "text/html"
        "js", "mjs" -> "application/javascript"
        "css" -> "text/css"
        "json", "map" -> "application/json"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "mp4" -> "video/mp4"
        "wasm" -> "application/wasm"
        else -> "application/octet-stream"
    }
}

internal class InAppClientBridge(
    private val context: Context,
    private val record: PluginRecord,
    private val containerKind: String,
    private val webProvider: () -> WebView?,
    private val onHeightDp: (Int) -> Unit = {},
    private val onTitle: (String) -> Unit = {},
    private val onClose: () -> Unit = {},
) {
    private val prefs = context.getSharedPreferences("dsh", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val kvPrefix = "cph_kv_${record.id.replace(Regex("[^A-Za-z0-9_-]"), "_")}_"

    @JavascriptInterface
    fun state(): String = JSONObject()
        .put("session", JSONObject(buildClientSessionJson(BigFish.state.value)))
        .toString()

    @JavascriptInterface
    fun info(): String = JSONObject()
        .put("id", record.id)
        .put("name", record.name)
        .put("version", record.version)
        .toString()

    @JavascriptInterface
    fun container(): String = JSONObject()
        .put("kind", containerKind)
        .put("pluginId", record.id)
        .put("name", record.name)
        .put("title", record.name)
        .put("capabilities", JSONArray(ContainerSpec.capabilities))
        .toString()

    @JavascriptInterface
    fun theme(): String {
        val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val themeChoice = prefs.getString("theme", "system").orEmpty()
        val dark = when (themeChoice) {
            "dark" -> true
            "light" -> false
            else -> night
        }
        return JSONObject()
            .put("dark", dark)
            .put("liquid", true)
            .put("background", "#00000000")
            .put("source", "dsh-native-liquid-glass")
            .toString()
    }

    @JavascriptInterface
    fun device(): String {
        val m = context.resources.displayMetrics
        return JSONObject()
            .put("sdk", Build.VERSION.SDK_INT)
            .put("release", Build.VERSION.RELEASE)
            .put("model", Build.MODEL)
            .put("brand", Build.BRAND)
            .put("density", m.density.toDouble())
            .put("widthDp", (m.widthPixels / m.density).toInt())
            .put("heightDp", (m.heightPixels / m.density).toInt())
            .put("overlay", false)
            .put("capabilities", JSONArray(ContainerSpec.capabilities))
            .toString()
    }

    @JavascriptInterface
    fun log(message: String?) {
        Log.i("DshClientHost", "[${record.id}] ${message.orEmpty().take(500)}")
    }

    @JavascriptInterface
    fun ready() = Unit

    @JavascriptInterface
    fun kvGet(key: String?): String =
        if (key.isNullOrBlank()) "" else prefs.getString(kvPrefix + key, "").orEmpty()

    @JavascriptInterface
    fun kvSet(key: String?, value: String?) {
        if (key.isNullOrBlank()) return
        prefs.edit().putString(kvPrefix + key, value.orEmpty()).apply()
    }

    @JavascriptInterface
    fun setContentSize(widthDp: Double, heightDp: Double) {
        onHeightDp(heightDp.toInt())
    }

    @JavascriptInterface
    fun setTouchRegion(json: String?) = Unit

    @JavascriptInterface
    fun setPassThrough(enabled: Boolean) = Unit

    @JavascriptInterface
    fun moveWindowBy(dx: Double, dy: Double) = Unit

    @JavascriptInterface
    fun endDrag() = Unit

    @JavascriptInterface
    fun collapse() = onClose()

    @JavascriptInterface
    fun openApp() = Unit

    @JavascriptInterface
    fun setTitle(title: String?) {
        if (!title.isNullOrBlank()) onTitle(title.take(80))
    }

    @JavascriptInterface
    fun closeSelf() = onClose()

    @JavascriptInterface
    fun postMessage(message: String?) {
        Log.i("DshClientHost", "[${record.id}] postMessage: ${message.orEmpty().take(400)}")
    }

    @JavascriptInterface
    fun openExternalUrl(url: String?) {
        if (!url.isNullOrBlank()) openExternalUrl(context, url)
    }

    /** 异步桥接客户端 `fetch('/...')` 到常驻插件 `ctx.webServer`（支持 GET/POST/PUT/DELETE 及请求体）。 */
    @JavascriptInterface
    fun httpRequest(reqId: String?, method: String?, url: String?, headersJson: String?, bodyBase64: String?) {
        val id = reqId.orEmpty()
        if (id.isEmpty()) return
        val hdrs = LinkedHashMap<String, String>()
        runCatching {
            val obj = JSONObject(headersJson.orEmpty().ifBlank { "{}" })
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                hdrs[k] = obj.optString(k)
            }
        }
        PluginWebServerRouter.dispatchAsync(
            preferredPluginId = record.id,
            method = method.orEmpty().ifBlank { "GET" },
            url = url.orEmpty().ifBlank { "/" },
            headers = hdrs,
            bodyBase64 = bodyBase64.orEmpty(),
        ) { result ->
            val payload = result.toBridgeJson()
            val js = "window.__dshHttpResult && window.__dshHttpResult(${JSONObject.quote(id)}, ${JSONObject.quote(payload)});"
            main.post { webProvider()?.evaluateJavascript(js, null) }
        }
    }
}
