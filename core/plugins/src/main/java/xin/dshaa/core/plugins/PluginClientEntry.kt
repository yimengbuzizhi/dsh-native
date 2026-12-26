package xin.dshaa.core.plugins

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * DSH 插件 `dsh.client`（浏览器半侧）的入口解析（M70）。
 *
 * 为什么要放宿主里解析、而不是安装时写死：插件目录就在 `files/plugins/<id>/`，
 * 换版本/换插件都不该重编 App。宿主按 DSH 的清单约定找入口：
 * 1. `package.json` 的 `dsh.client` 必须存在，`platform` 缺省或 `web`（其它平台不跑）；
 * 2. `exports["./client"]`（字符串，或 `{default|import: "…"}`）优先；
 * 3. 其次 `dsh.client.entry`（部分插件用这种写法）；
 * 4. 最后按约定找 `lib/client.js` / `client.js` / `dist/client.js`。
 *
 * 只做静态解析，不执行任何插件代码；解析失败给具体原因（插件页要如实显示）。
 *
 * 安全（docs/198 P2-a）：清单里写的入口先过 [PluginPackage.normalizePath]（拒绝对路径/盘符/`..`），
 * 再做 canonical 校验（符号链接不能指向插件目录之外）。旧实现只 `removePrefix("./")`，
 * `../../other-plugin/x.js` 能通过这里的校验（真正读文件时 WebView 侧还有一道 canonical 检查，
 * 但这里应该是第一道，不是靠纵深防御兜底）。
 */
object PluginClientEntry {

    sealed class Result {
        data class Resolved(val entry: String) : Result()
        data class Unsupported(val reason: String) : Result()
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun resolve(pluginDir: File): Result {
        val rootDir = runCatching { pluginDir.canonicalFile }.getOrElse { pluginDir }
        // 优先支持 dsh.package.json（鲸歌轻格式）里的 client 贡献物
        val whaleManifest = File(rootDir, PackageImporter.MANIFEST_NAME)
        if (whaleManifest.isFile) {
            val irRead = runCatching { PackageIrCodec.decode(whaleManifest.readText(Charsets.UTF_8), PackageImporter.MANIFEST_NAME) }
                .getOrNull()
            if (irRead is IrRead.Ok) {
                val clientContrib = irRead.ir.contributions.firstOrNull { it.kind == ContributionKind.CLIENT }
                val raw = clientContrib?.entry?.trim()?.takeIf { it.isNotEmpty() }
                if (raw != null) {
                    val entry = safeEntry(rootDir, raw)
                        ?: return Result.Unsupported("dsh.package.json 声明的 client 入口越界或路径不合法：$raw")
                    return if (File(rootDir, entry).isFile) {
                        Result.Resolved(entry)
                    } else {
                        Result.Unsupported("dsh.package.json 声明的 client 入口不存在：$raw")
                    }
                }
            }
        }
        val manifest = listOf("package.json", "manifest.json").map { File(rootDir, it) }.firstOrNull { it.isFile }
            ?: return Result.Unsupported("没有 package.json / manifest.json")
        val root = runCatching { json.parseToJsonElement(manifest.readText(Charsets.UTF_8)).jsonObject }
            .getOrNull() ?: return Result.Unsupported("${manifest.name} 不是合法 JSON")
        val dsh = root["dsh"] as? JsonObject
        val client = dsh?.get("client") as? JsonObject
        val hasClientBool = (dsh?.get("client") as? JsonPrimitive)?.contentOrNull == "true"
        val exportedClient = clientExport(root)
        if (client == null && !hasClientBool && exportedClient == null) {
            return Result.Unsupported("清单没有 dsh.client 或 exports[\"./client\"]（不是 UI 插件）")
        }
        val platform = (client?.get("platform") as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()
        if (!platform.isNullOrEmpty() && platform != "web") {
            return Result.Unsupported("dsh.client.platform=$platform，不是 web")
        }

        val declared = exportedClient ?: client?.let { clientEntry(it) }
        if (declared != null) {
            val entry = safeEntry(rootDir, declared)
                ?: return Result.Unsupported("清单声明的入口越界或路径不合法：$declared")
            return if (File(rootDir, entry).isFile) {
                Result.Resolved(entry)
            } else {
                Result.Unsupported("清单声明的入口不存在：$declared")
            }
        }
        val fallback = listOf("lib/client.js", "client.js", "dist/client.js")
            .firstOrNull { File(rootDir, it).isFile }
            ?: return Result.Unsupported("找不到 client 入口（lib/client.js 等）")
        return Result.Resolved(fallback)
    }

    /**
     * 清单声明的入口 → 插件目录内的相对路径；越界/不合法返回 null。
     *
     * [PluginPackage.normalizePath] 拦绝对路径、盘符、`..` 与空段；canonical 比较兜住
     * 「插件目录里的符号链接指向目录外」这类文件系统层面的逃逸。
     */
    private fun safeEntry(rootDir: File, raw: String): String? {
        val normalized = PluginPackage.normalizePath(raw) ?: return null
        val target = runCatching { File(rootDir, normalized).canonicalFile }.getOrNull() ?: return null
        if (!target.path.startsWith(rootDir.path + File.separator)) return null
        return normalized
    }

    /** `exports["./client"]`：字符串或 `{default|import|require: "…"}`。 */
    private fun clientExport(root: JsonObject): String? {
        val exports = root["exports"] as? JsonObject ?: return null
        val value = exports["./client"] ?: return null
        val raw = when (value) {
            is JsonPrimitive -> value.contentOrNull
            is JsonObject -> listOf("default", "import", "require", "node", "browser")
                .firstNotNullOfOrNull { key -> (value[key] as? JsonPrimitive)?.contentOrNull }
            else -> null
        }
        return raw?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun clientEntry(client: JsonObject): String? =
        (client["entry"] as? JsonPrimitive)?.contentOrNull
            ?.trim()?.takeIf { it.isNotEmpty() }

    /** 全部已知 DeepSeek Harness 客户端槽位名（用于按需在应用内挂载，避免空跑 WebView）。 */
    val KNOWN_CLIENT_SLOTS: List<String> = listOf(
        "shell.overlay",
        "main",
        "sidebar.footer.action",
        "sidebar.panellist",
        "sidebar.right.pane.tab",
        "sidebar.right.pane.tab.title",
        "conversation.composer.dock",
        "conversation.input.right",
        "conversation.session.header.utilities",
        "conversation.view",
        "settings.section",
        "settings.plugin.item",
        "settings.plugins.tab",
        "plugins.bundle.config",
        "drawer.items",
        "chat.composer.dock",
        "settings.rows",
    )

    private data class SlotScanKey(val path: String, val mtime: Long, val length: Long)

    private val slotCache = ConcurrentHashMap<SlotScanKey, Set<String>>()

    /**
     * 静态扫描客户端入口文件声明的槽位集合（带 `(path, mtime, length)` 缓存）。
     * 只扫描前 2MB 文本（真实插件入口通常 2KB–500KB），零执行开销，确保只在真正声明了该槽位的
     * 页面位置挂载 WebView。
     */
    fun detectSlots(pluginDir: File, entry: String): Set<String> {
        val file = runCatching { File(pluginDir, entry).canonicalFile }.getOrNull() ?: return emptySet()
        if (!file.isFile) return emptySet()
        val key = SlotScanKey(file.path, file.lastModified(), file.length())
        slotCache[key]?.let { return it }
        val maxBytes = 2 * 1024 * 1024
        val text = runCatching {
            file.inputStream().use { input ->
                val len = file.length().coerceAtMost(maxBytes.toLong()).toInt()
                val buf = ByteArray(len)
                var off = 0
                while (off < len) {
                    val n = input.read(buf, off, len - off)
                    if (n <= 0) break
                    off += n
                }
                String(buf, 0, off, Charsets.UTF_8)
            }
        }.getOrDefault("")
        val found = LinkedHashSet<String>()
        for (slot in KNOWN_CLIENT_SLOTS) {
            if (text.contains("\"$slot\"") || text.contains("'$slot'") || text.contains("`$slot`")) {
                found += slot
            }
        }
        val result = found.toSet()
        if (slotCache.size > 128) slotCache.clear()
        slotCache[key] = result
        return result
    }
}
