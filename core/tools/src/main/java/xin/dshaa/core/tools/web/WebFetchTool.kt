package xin.dshaa.core.tools.web

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import xin.dshaa.core.tools.DshTool
import xin.dshaa.core.tools.ToolContext
import xin.dshaa.core.tools.ToolResult
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * 共享 SSRF 守卫：统一做 fail-closed DNS 解析、私网/环回/特殊保留网段拦截，以及 OkHttp IP 钉死（防 DNS 重绑定 TOCTOU）。
 */
internal object WebSsrfGuard {

    fun isBlockedAddress(addr: InetAddress): Boolean {
        if (addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress ||
            addr.isMulticastAddress || addr.isSiteLocalAddress
        ) {
            return true
        }
        val raw = addr.address
        if (raw.size == 4) {
            return isBlockedIpv4Bytes(raw[0].toInt() and 0xFF, raw[1].toInt() and 0xFF, raw[2].toInt() and 0xFF)
        } else if (raw.size == 16) {
            // IPv4-mapped IPv6 (::ffff:0:0/96)
            val isV4Mapped = (0..9).all { raw[it].toInt() == 0 } &&
                (raw[10].toInt() and 0xFF) == 0xFF && (raw[11].toInt() and 0xFF) == 0xFF
            if (isV4Mapped) {
                return isBlockedIpv4Bytes(raw[12].toInt() and 0xFF, raw[13].toInt() and 0xFF, raw[14].toInt() and 0xFF)
            }
            val b0 = raw[0].toInt() and 0xFF
            val b1 = raw[1].toInt() and 0xFF
            // NAT64 64:ff9b::/96
            val isNat64 = b0 == 0x00 && b1 == 0x64 &&
                (raw[2].toInt() and 0xFF) == 0xFF && (raw[3].toInt() and 0xFF) == 0x9B &&
                (4..11).all { raw[it].toInt() == 0 }
            if (isNat64) {
                return isBlockedIpv4Bytes(raw[12].toInt() and 0xFF, raw[13].toInt() and 0xFF, raw[14].toInt() and 0xFF)
            }
            // 6to4 2002::/16
            if (b0 == 0x20 && b1 == 0x02) {
                return isBlockedIpv4Bytes(raw[2].toInt() and 0xFF, raw[3].toInt() and 0xFF, raw[4].toInt() and 0xFF)
            }
            // Teredo 2001:0000::/32
            if (b0 == 0x20 && b1 == 0x01 && raw[2].toInt() == 0 && raw[3].toInt() == 0) {
                return true
            }
            // ULA fc00::/7
            return (b0 and 0xFE) == 0xFC
        }
        return false
    }

    private fun isBlockedIpv4Bytes(a: Int, b: Int, c: Int): Boolean {
        return a == 0 || a == 127 || a == 10 || a >= 224 ||
            (a == 169 && b == 254) ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            (a == 100 && b in 64..127) ||
            (a == 192 && b == 0 && c == 0) ||
            (a == 198 && (b == 18 || b == 19))
    }

    /** 解析并校验主机；DNS 失败或包含任何私网/环回地址时 fail-closed 抛 [SecurityException] / [IOException]。 */
    fun resolveAndPin(host: String): List<InetAddress> {
        val addrs = try {
            InetAddress.getAllByName(host).toList()
        } catch (e: Exception) {
            throw UnknownHostException("DNS resolution failed for host: $host")
        }
        if (addrs.isEmpty() || addrs.any { isBlockedAddress(it) }) {
            throw SecurityException("blocked loopback or private network host: $host")
        }
        return addrs
    }

    /** 构造钉死已校验 IP 的 OkHttp Dns，防止校验后连接前的 DNS 重绑定 TOCTOU。 */
    fun pinnedDns(expectedHost: String, pinned: List<InetAddress>): Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            if (hostname.equals(expectedHost, ignoreCase = true)) {
                pinned
            } else {
                resolveAndPin(hostname)
            }
    }
}

/**
 * `web_fetch`：抓一个 HTTP(S) URL，解码成文本返回。
 * 禁用自动重定向并手动逐跳做 DNS 校验与 IP 钉死（SSRF + DNS 重绑定防护），响应体按上限流式读取防 OOM。
 */
class WebFetchTool(private val http: OkHttpClient = defaultClient()) : DshTool {
    override val name = "web_fetch"

    @OptIn(InternalCoroutinesApi::class)
    override suspend fun execute(args: JsonObject, ctx: ToolContext): ToolResult {
        val url = runCatching { args["url"]?.jsonPrimitive?.contentOrNull }.getOrNull()
            ?: return ToolResult.err("missing url")
        val initialUrl = url.toHttpUrlOrNull()
            ?: return ToolResult.err("only valid http(s) URLs are supported")
        if (initialUrl.scheme != "http" && initialUrl.scheme != "https") {
            return ToolResult.err("only http(s) URLs are supported")
        }
        return withContext(Dispatchers.IO) {
            val activeCall = AtomicReference<Call?>(null)
            val cancelHandle = currentCoroutineContext().job.invokeOnCompletion(onCancelling = true) {
                activeCall.get()?.cancel()
            }
            try {
                var currentUrl: HttpUrl = initialUrl
                var hops = 0
                while (true) {
                    val pinned = try {
                        WebSsrfGuard.resolveAndPin(currentUrl.host)
                    } catch (e: SecurityException) {
                        return@withContext ToolResult.err(e.message ?: "blocked host: ${currentUrl.host}")
                    }
                    val hopClient = http.newBuilder()
                        .followRedirects(false)
                        .followSslRedirects(false)
                        .dns(WebSsrfGuard.pinnedDns(currentUrl.host, pinned))
                        .build()
                    val request = Request.Builder()
                        .url(currentUrl)
                        .header("User-Agent", "DSH-Native/0.2 (Android)")
                        .header("Accept", "text/html,application/xhtml+xml,text/plain,*/*")
                        .build()
                    val call = hopClient.newCall(request)
                    activeCall.set(call)
                    call.execute().use { response ->
                        if (response.code in REDIRECT_CODES) {
                            val location = response.header("Location")?.trim()
                            if (location.isNullOrBlank()) {
                                return@withContext ToolResult.err("redirect missing Location header")
                            }
                            if (hops >= MAX_REDIRECTS) {
                                return@withContext ToolResult.err("too many redirects (>$MAX_REDIRECTS)")
                            }
                            val next = currentUrl.resolve(location)
                                ?: return@withContext ToolResult.err("invalid redirect location: $location")
                            if (next.scheme != "http" && next.scheme != "https") {
                                return@withContext ToolResult.err("redirected to unsupported scheme: ${next.scheme}")
                            }
                            currentUrl = next
                            hops++
                            return@use
                        }
                        if (!response.isSuccessful) {
                            return@withContext ToolResult.err("HTTP ${response.code}: ${response.message}")
                        }
                        val contentType = response.header("content-type").orEmpty()
                        val bodyStream = response.body?.byteStream() ?: return@withContext ToolResult.err("empty body")
                        val bytes = readBounded(bodyStream, MAX_RESPONSE_BYTES)
                        val raw = bytes.toString(Charsets.UTF_8)
                        val text = if (contentType.contains("html", true)) htmlToText(raw) else raw
                        return@withContext ToolResult.ok(if (text.length > 30_000) text.take(30_000) + "\n…(truncated)" else text)
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                return@withContext ToolResult.err("too many redirects (>$MAX_REDIRECTS)")
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (!currentCoroutineContext().isActive) {
                    throw CancellationException("web_fetch cancelled", e)
                }
                return@withContext ToolResult.err("fetch failed: ${e.message ?: e.javaClass.simpleName}")
            } catch (e: Exception) {
                return@withContext ToolResult.err("fetch failed: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                activeCall.set(null)
                cancelHandle.dispose()
            }
        }
    }

    private fun readBounded(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var remaining = maxBytes
        while (remaining > 0) {
            val n = input.read(buf, 0, minOf(buf.size, remaining))
            if (n < 0) break
            out.write(buf, 0, n)
            remaining -= n
        }
        return out.toByteArray()
    }

    private fun htmlToText(html: String): String {
        var s = html
        s = s.replace(SCRIPT_RE, " ")
        s = s.replace(STYLE_RE, " ")
        s = s.replace(NOSCRIPT_RE, " ")
        s = s.replace(BR_RE, "\n")
        s = s.replace(BLOCK_END_RE, "\n")
        s = s.replace(TAG_RE, " ")
        s = s.replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&mdash;", "—")
            .replace("&hellip;", "…")
        s = s.replace(HSPACE_RE, " ")
        s = s.replace(TRIM_NL_RE, "\n")
        s = s.replace(MULTI_NL_RE, "\n\n")
        return s.trim()
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024
        private const val MAX_REDIRECTS = 5
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val SCRIPT_RE = Regex("(?is)<script.*?</script>")
        private val STYLE_RE = Regex("(?is)<style.*?</style>")
        private val NOSCRIPT_RE = Regex("(?is)<noscript.*?</noscript>")
        private val BR_RE = Regex("(?i)<br\\s*/?>")
        private val BLOCK_END_RE = Regex("(?i)</(p|div|h[1-6]|li|tr|section|article|header|footer)>")
        private val TAG_RE = Regex("(?s)<[^>]+>")
        private val HSPACE_RE = Regex("[ \\t\\x0B\\f\\r]+")
        private val TRIM_NL_RE = Regex(" *\\n *")
        private val MULTI_NL_RE = Regex("\\n{3,}")

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}
