package xin.dshaa.nativeapp.pluginui

import android.util.Base64
import android.util.Log
import android.webkit.WebResourceResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONObject
import xin.dshaa.core.js.JsStatus
import xin.dshaa.nativeapp.data.PluginResidentRuntime
import java.io.ByteArrayInputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * 原生 DSH 客户端 WebView ↔ 宿主常驻插件 `ctx.webServer` HTTP 路由器。
 *
 * 真实 DSH 插件（如 dsh-quick-translate / dshmarket / dsh-whale-widget / dsh-better-sidebar /
 * dsh-plugin-save-token / dsh-client-ui-task-board / dsh-skills-manager 等）在 Host 侧通过
 * `ctx.webServer.register({ kind, path, handler })` 暴露 HTTP 接口，在 Client WebView 里直接
 * `fetch('/<prefix>/...')`。这里将所有客户端请求无感路由到对应常驻 QuickJS 运行时的 `web.request`。
 */
object PluginWebServerRouter {

    private const val TAG = "DshWebServer"

    @Volatile
    private var runtime: PluginResidentRuntime? = null

    private val executor = ThreadPoolExecutor(
        2,
        6,
        30L,
        TimeUnit.SECONDS,
        LinkedBlockingQueue(128),
        { r -> Thread(r, "dsh-plugin-http").apply { isDaemon = true } },
    ).apply { allowCoreThreadTimeOut(true) }

    data class HttpResult(
        val handled: Boolean,
        val status: Int,
        val headers: Map<String, String>,
        val bodyBytes: ByteArray,
        val error: String? = null,
    ) {
        fun toBridgeJson(): String {
            val hdr = JSONObject()
            headers.forEach { (k, v) -> hdr.put(k, v) }
            return JSONObject()
                .put("handled", handled)
                .put("status", status)
                .put("headers", hdr)
                .put("bodyBase64", Base64.encodeToString(bodyBytes, Base64.NO_WRAP))
                .apply { if (!error.isNullOrBlank()) put("error", error) }
                .toString()
        }

        fun toWebResourceResponse(origin: String): WebResourceResponse {
            val contentType = headers.entries.firstOrNull { it.key.equals("content-type", true) }?.value
                ?: "application/json; charset=utf-8"
            val mime = contentType.substringBefore(';').trim().ifBlank { "application/octet-stream" }
            val charset = if (mime.startsWith("text/") || mime.contains("json") || mime.contains("javascript") || mime.contains("xml")) {
                "UTF-8"
            } else {
                null
            }
            val respHeaders = LinkedHashMap<String, String>()
            headers.forEach { (k, v) -> respHeaders[k] = v }
            respHeaders.putIfAbsent("Access-Control-Allow-Origin", origin)
            respHeaders.putIfAbsent("Cache-Control", "no-cache")
            return WebResourceResponse(
                mime,
                charset,
                status.coerceIn(100, 599),
                reasonPhrase(status),
                respHeaders,
                ByteArrayInputStream(bodyBytes),
            )
        }
    }

    fun bind(residentRuntime: PluginResidentRuntime) {
        runtime = residentRuntime
    }

    fun unbind(residentRuntime: PluginResidentRuntime) {
        if (runtime === residentRuntime) runtime = null
    }

    /** 异步执行一条客户端 HTTP 请求（供 WebView `DSHNative.httpRequest` 调用，不阻塞 WebView 线程）。 */
    fun dispatchAsync(
        preferredPluginId: String?,
        method: String,
        url: String,
        headers: Map<String, String>,
        bodyBase64: String,
        callback: (HttpResult) -> Unit,
    ) {
        try {
            executor.execute {
                val res = dispatchSync(preferredPluginId, method, url, headers, bodyBase64)
                callback(res)
            }
        } catch (e: Exception) {
            callback(
                HttpResult(
                    handled = false,
                    status = 503,
                    headers = mapOf("content-type" to "application/json"),
                    bodyBytes = """{"error":"plugin http router busy"}""".toByteArray(Charsets.UTF_8),
                    error = e.message,
                ),
            )
        }
    }

    /** 同步执行一条客户端 HTTP 请求（供 `shouldInterceptRequest` GET 或后台线程调用）。 */
    fun dispatchSync(
        preferredPluginId: String?,
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        bodyBase64: String = "",
    ): HttpResult {
        val rt = runtime ?: return notFound("常驻插件运行时未就绪")
        val path = url.substringBefore('?').ifBlank { "/" }
        val targetPluginId = resolveOwner(rt, preferredPluginId, path)
            ?: return notFound("未找到处理路径 $path 的插件路由")

        val outcome = rt.dispatchWebRequest(
            pluginId = targetPluginId,
            method = method,
            url = url,
            headers = headers,
            bodyBase64 = bodyBase64,
        ) ?: return notFound("插件 $targetPluginId 未响应")

        if (outcome.status != JsStatus.COMPLETED) {
            val msg = outcome.error ?: outcome.status.name
            Log.w(TAG, "web.request failed plugin=$targetPluginId $method $url: $msg")
            return HttpResult(
                handled = true,
                status = 502,
                headers = mapOf("content-type" to "application/json; charset=utf-8"),
                bodyBytes = JSONObject().put("error", msg).toString().toByteArray(Charsets.UTF_8),
                error = msg,
            )
        }

        val obj = runCatching { Json.parseToJsonElement(outcome.valueJson ?: "{}").jsonObject }.getOrNull()
            ?: return notFound("插件响应格式无效")
        val handled = obj["handled"]?.jsonPrimitive?.booleanOrNull == true
        if (!handled) {
            // 如果首选插件未命中，再尝试全局路由匹配一次
            val fallbackOwner = rt.findWebRouteOwner(path)?.takeIf { it != targetPluginId }
            if (fallbackOwner != null) {
                return dispatchSync(fallbackOwner, method, url, headers, bodyBase64)
            }
            return notFound("路由未命中：$path")
        }
        val status = obj["status"]?.jsonPrimitive?.intOrNull ?: 200
        val respHeaders = LinkedHashMap<String, String>()
        (obj["headers"] as? JsonObject)?.forEach { (k, v) ->
            v.jsonPrimitive.contentOrNull?.let { respHeaders[k] = it }
        }
        val b64 = obj["bodyBase64"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val bytes = if (b64.isEmpty()) ByteArray(0) else runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrDefault(ByteArray(0))
        val err = obj["error"]?.jsonPrimitive?.contentOrNull
        return HttpResult(
            handled = true,
            status = status,
            headers = respHeaders,
            bodyBytes = bytes,
            error = err,
        )
    }

    private fun resolveOwner(rt: PluginResidentRuntime, preferred: String?, path: String): String? {
        if (!preferred.isNullOrBlank() && rt.webRoutesOf(preferred).any { routeMatches(it, path) }) {
            return preferred
        }
        return rt.findWebRouteOwner(path)
    }

    private fun routeMatches(route: String, path: String): Boolean {
        val p = if (route.startsWith("/")) route else "/$route"
        return p == "/" || path == p || path.startsWith(if (p.endsWith("/")) p else "$p/")
    }

    private fun notFound(reason: String): HttpResult = HttpResult(
        handled = false,
        status = 404,
        headers = mapOf("content-type" to "application/json; charset=utf-8"),
        bodyBytes = JSONObject().put("error", reason).toString().toByteArray(Charsets.UTF_8),
        error = reason,
    )

    private fun reasonPhrase(code: Int): String = when (code) {
        200 -> "OK"
        201 -> "Created"
        204 -> "No Content"
        304 -> "Not Modified"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        500 -> "Internal Server Error"
        502 -> "Bad Gateway"
        else -> "HTTP $code"
    }
}
