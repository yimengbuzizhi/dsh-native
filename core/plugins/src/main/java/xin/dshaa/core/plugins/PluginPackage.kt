package xin.dshaa.core.plugins

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * 插件包读取与清单解析（纯 JVM，可单测）。
 *
 * 设计取舍（2026-11-08，第二十六棒）：
 * - **认两种清单**：DSH 的 `package.json`（桌面端 npm 包）优先，Operit/ToolPkg 的
 *   `manifest.json` 作为兜底登记；两者入口都按「JS 模块 + apply(ctx)」试运行。
 * - **zip 读取带硬上限**：条目数 5000、单文件 32MB、解压总量 64MB、压缩包 64MB，路径不许绝对/`..`，
 *   防 zip-slip 与「用户误选了一个大压缩包把手机撑爆」。
 *   docs/188 P4（2026-11-23）：原来单文件 4MB 会把 npm 真包 `dsh-client-ui-pet@0.1.10`
 *   的 16.5MB `lib/client.js` 挡在门外；提到 32MB 后同一份包能装进来（用户可见上限见
 *   `PluginStore.limitsText()`）。**体积上限不是唯一防线**：还有压缩比上限 [MAX_RATIO]。
 * - **单顶层目录自动剥掉**：手机上常见的压缩包是 `my-plugin/package.json`，
 *   剥掉公共根之后，清单里的 `main` 路径和包内路径才对得上。
 */
object PluginPackage {

    const val MAX_ENTRIES = 5_000
    const val MAX_ENTRY_BYTES = 32L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 64L * 1024 * 1024
    const val MAX_ARCHIVE_BYTES = 64L * 1024 * 1024

    /**
     * [summarizeZip] 的上限（docs/198 P1-b）：流式预读虽然不把整包解进堆，但清单本身也要计数——
     * 构造一个「几万个浅层 package.json」的 zip 可以在导入确认框出现前把堆打爆。
     * 单份 1MB / 累计 8MB / 最多 32 份 / 最多扫 5 万条目（与原生导入的条目上限同一量级）。
     */
    const val MAX_SUMMARY_MANIFESTS = 32
    const val MAX_SUMMARY_BYTES = 8L * 1024 * 1024
    const val MAX_SUMMARY_SCAN = 50_000
    private const val MAX_SUMMARY_ENTRY_BYTES = 1024L * 1024

    /**
     * 防 zip bomb 的第二道闸：解压总量不能超过「压缩包大小（至少按 128KB 算）× 200」。
     * 绝对值上限（64MB）先挡大包；比例检查挡「几 KB 解出几十 MB」的构造包。
     */
    const val MAX_RATIO = 200L
    private const val RATIO_FLOOR_BYTES = 128L * 1024

    private val ID_PATTERN = Regex("""^[A-Za-z0-9@][A-Za-z0-9._@/-]{0,119}$""")
    private val MANIFEST_NAMES = setOf("package.json", "manifest.json")
    private val SUMMARY_MANIFEST_NAMES = setOf("package.json", "manifest.json", PackageImporter.MANIFEST_NAME)
    private val FALLBACK_ENTRIES = listOf("index.js", "index.mjs", "index.cjs", "lib/index.js", "dist/index.js", "src/index.js")

    /** 读 zip / tgz / tar.gz / tar（含安全校验）。返回的路径已归一化，但还没剥公共顶层目录。 */
    fun read(file: File): ArchiveRead {
        if (!file.isFile) return ArchiveRead.Failed("文件不存在")
        if (file.length() > MAX_ARCHIVE_BYTES) {
            return ArchiveRead.Failed("压缩包太大（>${MAX_ARCHIVE_BYTES / 1024 / 1024}MB），不是插件包？")
        }
        if (isGzip(file) || isTar(file)) {
            return readTar(file, gzipped = isGzip(file))
        }
        val entries = LinkedHashMap<String, ByteArray>()
        var total = 0L
        try {
            ZipInputStream(file.inputStream().buffered()).use { zip ->
                var count = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val raw = entry.name
                    val path = normalizePath(raw)
                        ?: return ArchiveRead.Failed("压缩包里有不安全的路径：$raw")
                    if (isJunk(path)) continue
                    count++
                    if (count > MAX_ENTRIES) {
                        return ArchiveRead.Failed("压缩包文件数超过 $MAX_ENTRIES，不是插件包？")
                    }
                    val bytes = readLimited(zip, MAX_ENTRY_BYTES)
                        ?: return ArchiveRead.Failed(
                            "单个文件超过 ${MAX_ENTRY_BYTES / 1024 / 1024}MB：$path" +
                                "（这个 zip 不能按原生插件导入；如果是带大 client bundle 的 Node 包，" +
                                "可在导入确认里改选 Node）",
                        )
                    total += bytes.size
                    if (total > MAX_TOTAL_BYTES) {
                        return ArchiveRead.Failed("解压后总大小超过 ${MAX_TOTAL_BYTES / 1024 / 1024}MB")
                    }
                    if (entries.put(path, bytes) != null) return ArchiveRead.Failed("压缩包里有重复路径：$path")
                }
            }
        } catch (t: Throwable) {
            return ArchiveRead.Failed("读不了这个压缩包：${t.message ?: t.javaClass.simpleName}")
        }
        if (entries.isEmpty()) return ArchiveRead.Failed("压缩包是空的")
        if (looksLikeBomb(total, file.length())) {
            return ArchiveRead.Failed(
                "压缩比异常（${total / 1024}KB / ${file.length() / 1024}KB）：拒绝疑似 zip bomb",
            )
        }
        return ArchiveRead.Ok(entries.map { PluginFile(it.key, it.value) })
    }

    /** 魔数检测：是否 gzip（npm pack 产出的 `.tgz` / `.tar.gz`）。 */
    fun isGzip(file: File): Boolean = runCatching {
        file.inputStream().use { input ->
            val head = ByteArray(2)
            input.read(head) == 2 && (head[0].toInt() and 0xFF) == 0x1F && (head[1].toInt() and 0xFF) == 0x8B
        }
    }.getOrDefault(false)

    /** 魔数检测：是否未压缩的 POSIX USTAR `.tar`。 */
    fun isTar(file: File): Boolean = runCatching {
        if (file.length() < 512) return@runCatching false
        file.inputStream().use { input ->
            val header = ByteArray(512)
            if (readFully(input, header) < 512) return@use false
            val magic = String(header, 257, 5, Charsets.US_ASCII)
            magic == "ustar"
        }
    }.getOrDefault(false)

    /** 纯 JVM 流式读取 `.tgz` / `.tar.gz` / `.tar`（支持 USTAR prefix、GNU LongName 'L' 与 PAX 'x' 路径）。 */
    private fun readTar(file: File, gzipped: Boolean): ArchiveRead {
        val entries = LinkedHashMap<String, ByteArray>()
        var total = 0L
        try {
            val baseStream: InputStream = file.inputStream().buffered()
            val stream: InputStream = if (gzipped) java.util.zip.GZIPInputStream(baseStream) else baseStream
            stream.use { tar ->
                val header = ByteArray(512)
                var count = 0
                var pendingLongName: String? = null
                var pendingPaxPath: String? = null
                while (true) {
                    val got = readFully(tar, header)
                    if (got < 512) break
                    if (header.all { it == 0.toByte() }) break
                    val size = parseTarOctal(header, 124, 12)
                    if (size < 0) return ArchiveRead.Failed("tar 文件头损坏（size 非法）")
                    val typeFlag = header[156].toInt().toChar()
                    val namePart = readTarString(header, 0, 100)
                    val prefixPart = readTarString(header, 345, 155)
                    val combinedName = if (prefixPart.isNotEmpty()) "$prefixPart/$namePart" else namePart
                    val pad = ((512L - (size % 512L)) % 512L)
                    when (typeFlag) {
                        'L' -> {
                            // GNU LongName 扩展头：正文即下一条目的完整路径
                            if (size > 65_536) return ArchiveRead.Failed("tar 长路径异常（>${size}B）")
                            val rawBytes = readExact(tar, size.toInt())
                                ?: return ArchiveRead.Failed("tar 提前截断")
                            skipExact(tar, pad)
                            pendingLongName = rawBytes.toString(Charsets.UTF_8).trimEnd('\u0000', '\n', '\r')
                            continue
                        }
                        'x', 'g' -> {
                            // PAX 扩展头：解析 "len key=value\n" 中的 path=
                            if (size > 256 * 1024) return ArchiveRead.Failed("tar PAX 头异常（>${size}B）")
                            val rawBytes = readExact(tar, size.toInt())
                                ?: return ArchiveRead.Failed("tar 提前截断")
                            skipExact(tar, pad)
                            if (typeFlag == 'x') {
                                pendingPaxPath = parsePaxPath(rawBytes.toString(Charsets.UTF_8))
                            }
                            continue
                        }
                        '5' -> {
                            // 目录条目：跳过内容与填充
                            skipExact(tar, size + pad)
                            pendingLongName = null
                            pendingPaxPath = null
                            continue
                        }
                        '0', '\u0000' -> {
                            val rawName = pendingPaxPath ?: pendingLongName ?: combinedName
                            pendingLongName = null
                            pendingPaxPath = null
                            val path = normalizePath(rawName)
                                ?: return ArchiveRead.Failed("压缩包里有不安全的路径：$rawName")
                            if (isJunk(path)) {
                                skipExact(tar, size + pad)
                                continue
                            }
                            count++
                            if (count > MAX_ENTRIES) {
                                return ArchiveRead.Failed("压缩包文件数超过 $MAX_ENTRIES，不是插件包？")
                            }
                            if (size > MAX_ENTRY_BYTES) {
                                return ArchiveRead.Failed("单个文件超过 ${MAX_ENTRY_BYTES / 1024 / 1024}MB：$path")
                            }
                            val bytes = readExact(tar, size.toInt())
                                ?: return ArchiveRead.Failed("tar 条目提前截断：$path")
                            skipExact(tar, pad)
                            total += bytes.size
                            if (total > MAX_TOTAL_BYTES) {
                                return ArchiveRead.Failed("解压后总大小超过 ${MAX_TOTAL_BYTES / 1024 / 1024}MB")
                            }
                            entries[path] = bytes
                        }
                        else -> {
                            // 跳过符号链接/硬链接/其他非普通文件条目，避免逃逸
                            skipExact(tar, size + pad)
                            pendingLongName = null
                            pendingPaxPath = null
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            return ArchiveRead.Failed("读不了这个 tar/tgz 压缩包：${t.message ?: t.javaClass.simpleName}")
        }
        if (entries.isEmpty()) return ArchiveRead.Failed("压缩包是空的")
        if (looksLikeBomb(total, file.length())) {
            return ArchiveRead.Failed(
                "压缩比异常（${total / 1024}KB / ${file.length() / 1024}KB）：拒绝疑似压缩炸弹",
            )
        }
        return ArchiveRead.Ok(entries.map { PluginFile(it.key, it.value) })
    }

    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var offset = 0
        while (offset < buf.size) {
            val n = input.read(buf, offset, buf.size - offset)
            if (n < 0) break
            offset += n
        }
        return offset
    }

    private fun readExact(input: InputStream, count: Int): ByteArray? {
        val out = ByteArray(count)
        return if (readFully(input, out) == count) out else null
    }

    private fun skipExact(input: InputStream, count: Long) {
        var left = count
        val scratch = ByteArray(4096)
        while (left > 0) {
            val n = input.read(scratch, 0, minOf(left, scratch.size.toLong()).toInt())
            if (n < 0) break
            left -= n
        }
    }

    private fun readTarString(header: ByteArray, offset: Int, length: Int): String {
        var end = offset
        val max = offset + length
        while (end < max && header[end] != 0.toByte()) end++
        return String(header, offset, end - offset, Charsets.UTF_8)
    }

    private fun parseTarOctal(header: ByteArray, offset: Int, length: Int): Long {
        // 支持 GNU 二进制大尺寸头（首字节最高位 0x80）和常规八进制
        if ((header[offset].toInt() and 0x80) != 0) {
            var value = 0L
            for (i in 1 until length) {
                value = (value shl 8) or (header[offset + i].toLong() and 0xFFL)
            }
            return value
        }
        val text = readTarString(header, offset, length).trim()
        if (text.isEmpty()) return 0L
        return text.toLongOrNull(8) ?: -1L
    }

    private fun parsePaxPath(text: String): String? {
        for (line in text.lineSequence()) {
            val space = line.indexOf(' ')
            if (space <= 0) continue
            val kv = line.substring(space + 1)
            if (kv.startsWith("path=")) return kv.removePrefix("path=")
        }
        return null
    }

    /** 解压总量 vs 压缩包大小；小 zip 至少按 [RATIO_FLOOR_BYTES] 算，避免正常小包误判。 */
    private fun looksLikeBomb(total: Long, archiveBytes: Long): Boolean =
        total > maxOf(archiveBytes, RATIO_FLOOR_BYTES) * MAX_RATIO

    /**
     * 导入确认用的**只读摘要**：不试运行、不要求 main 存在（Node 包常把 host 入口和 web
     * client 分开放，main 缺失也要能先告诉用户这是什么包）。
     *
     * 判据与 [PluginOwnership] 一致；找不到 package.json / manifest.json 返回 null。
     */
    data class PackageSummary(
        val id: String,
        val name: String,
        val version: String,
        val description: String,
        val manifestName: String,
        val ownership: String,
        val signals: List<String>,
        val hasClient: Boolean,
        val main: String?,
        val canTryNative: Boolean = true,
    )

    /**
     * 流式预读 zip 清单摘要：只读浅层 package.json / manifest.json / dsh.package.json（跳过 node_modules），
     * 不把整包解压进堆内存，也不受原生 64MB/5000 条目上限拦截——让大体积 Node 插件能正常进入归属选择框。
     *
     * 但清单本身有硬上限（docs/198 P1-b）：单份 ≤1MB、累计 ≤[MAX_SUMMARY_BYTES]、最多
     * [MAX_SUMMARY_MANIFESTS] 份、最多扫 [MAX_SUMMARY_SCAN] 个条目，且检查压缩比。
     * 超限就**停止扫描**并用已读到的清单给摘要（不是异常、也不是继续往堆里堆）。
     * 只捕 [Exception]：OOME 是上限没守住才会出现的信号，不能在这里被 `runCatching` 吞掉。
     */
    fun summarizeZip(file: File): PackageSummary? {
        if (!file.isFile) return null
        if (isGzip(file) || isTar(file)) {
            return when (val read = readTar(file, gzipped = isGzip(file))) {
                is ArchiveRead.Ok -> summarize(read.files)
                is ArchiveRead.Failed -> null
            }
        }
        val manifests = ArrayList<PluginFile>(4)
        var totalBytes = 0L
        try {
            ZipInputStream(file.inputStream().buffered()).use { zip ->
                var scanned = 0
                while (scanned < MAX_SUMMARY_SCAN &&
                    manifests.size < MAX_SUMMARY_MANIFESTS &&
                    totalBytes < MAX_SUMMARY_BYTES
                ) {
                    val entry = zip.nextEntry ?: break
                    scanned++
                    if (entry.isDirectory) continue
                    val path = normalizePath(entry.name) ?: continue
                    if (isJunk(path)) continue
                    val base = path.substringAfterLast('/')
                    if (base !in SUMMARY_MANIFEST_NAMES) continue
                    // 跳过依赖树里的 package.json，只看包本身顶层或一层根目录下的清单
                    if (path.contains("node_modules/") || path.count { it == '/' } > 1) continue
                    // 单份清单超限：不再继续读（也就不必为剩余内容解压），直接用已读到的给摘要。
                    val bytes = readLimited(zip, MAX_SUMMARY_ENTRY_BYTES) ?: break
                    if (totalBytes + bytes.size > MAX_SUMMARY_BYTES) break
                    if (looksLikeBomb(totalBytes + bytes.size, file.length())) break
                    totalBytes += bytes.size
                    manifests += PluginFile(path, bytes)
                }
            }
        } catch (e: Exception) {
            // 坏包/截断：用已经读到的清单给摘要（与旧行为一致），别让导入流程直接崩。
        }
        return summarize(manifests)
    }

    fun summarize(files: List<PluginFile>): PackageSummary? {
        if (files.isEmpty()) return null
        val candidates = files.filter { it.path.substringAfterLast('/') in SUMMARY_MANIFEST_NAMES }
        if (candidates.isEmpty()) return null
        val minDepth = candidates.minOf { it.path.count { ch -> ch == '/' } }
        val shallowest = candidates.filter { it.path.count { ch -> ch == '/' } == minDepth }
        val manifestFile = shallowest.firstOrNull { it.path.endsWith(PackageImporter.MANIFEST_NAME) }
            ?: shallowest.firstOrNull { it.path.endsWith("package.json") }
            ?: shallowest.first()
        val json = runCatching {
            Json.parseToJsonElement(manifestFile.bytes.toString(Charsets.UTF_8)).jsonObject
        }.getOrNull() ?: return null
        val isWhaleLite = manifestFile.path.endsWith(PackageImporter.MANIFEST_NAME)
        val isDsh = manifestFile.path.endsWith("package.json") && !isWhaleLite
        val detection = if (isDsh) PluginOwnership.detect(json) else PluginOwnership.Detection(PluginOwnership.NATIVE)
        val name = json.string("name")?.trim().orEmpty().ifEmpty { json.string("id")?.trim().orEmpty() }
        val id = json.string("id")?.trim().orEmpty().ifEmpty { name }
        val mainEntry = resolveEntryFromJson(json)
        return PackageSummary(
            id = id,
            name = name.ifBlank { id },
            version = json.string("version")?.trim().orEmpty().ifEmpty { "0.0.0" },
            description = json.string("description")?.trim().orEmpty(),
            manifestName = manifestFile.path,
            ownership = detection.ownership,
            signals = detection.signals,
            hasClient = detection.hasClient || (isWhaleLite && json["contributions"]?.toString()?.contains("\"client\"") == true),
            main = mainEntry,
            canTryNative = if (isDsh) PluginOwnership.canTryNativeShim(json) else true,
        )
    }

    /**
     * 从文件列表里找清单、剥公共根、校验入口。
     *
     * 清单选择规则：最短路径优先（`package.json` 优先于 `manifest.json`）；
     * 两个不同顶层目录各有一份清单时按「分不清装哪个」报错，不让用户猜。
     */
    fun parse(files: List<PluginFile>): PackageParse {
        if (files.isEmpty()) return PackageParse.Failed("空包")
        val candidates = files.filter { it.path.substringAfterLast('/') in MANIFEST_NAMES }
        if (candidates.isEmpty()) {
            return PackageParse.Failed("包里没有 package.json / manifest.json，不知道这是什么插件")
        }
        val depth = { f: PluginFile -> f.path.count { it == '/' } }
        val minDepth = candidates.minOf(depth)
        val shallowest = candidates.filter { depth(it) == minDepth }
        if (shallowest.size > 1) {
            val roots = shallowest.map { it.path.substringBeforeLast('/', "") }.distinct()
            if (roots.size > 1) {
                return PackageParse.Failed("包里有多个顶层插件目录（${roots.joinToString("、")}），请一次只装一个")
            }
        }
        // 同一目录下两个清单都有的，优先 package.json。
        val manifestFile = shallowest.firstOrNull { it.path.endsWith("package.json") } ?: shallowest.first()
        val root = manifestFile.path.substringBeforeLast('/', "")
        val prefix = if (root.isEmpty()) "" else "$root/"
        val stripped = files.filter { it.path.startsWith(prefix) }.map { PluginFile(it.path.removePrefix(prefix), it.bytes) }
        val manifestBytes = manifestFile.bytes

        val json = runCatching {
            Json.parseToJsonElement(manifestBytes.toString(Charsets.UTF_8)).jsonObject
        }.getOrNull() ?: return PackageParse.Failed("${manifestFile.path} 不是合法 JSON")

        val format = if (manifestFile.path.endsWith("package.json")) PluginFormat.DSH else PluginFormat.OPERIT
        val explicitEntry = resolveEntryFromJson(json)
        var manifest = when (val read = manifestFrom(json, format)) {
            is ManifestRead.Ok -> read.manifest
            is ManifestRead.Failed -> return PackageParse.Failed(read.error)
            ManifestRead.Missing -> return PackageParse.Failed("清单解析失败")
        }
        if (stripped.none { it.path == manifest.main }) {
            // 没显式声明 main/exports 时，按常见入口自动探测（支持 index.js / lib/index.js / dist/index.js 等）
            val fallback = if (explicitEntry == null) {
                FALLBACK_ENTRIES.firstOrNull { cand -> stripped.any { it.path == cand } }
            } else {
                null
            }
            if (fallback != null) {
                manifest = manifest.copy(main = fallback)
            } else {
                return PackageParse.Failed("清单里的入口 main=${manifest.main} 在包里找不到")
            }
        }
        return PackageParse.Ok(manifest, root, stripped)
    }

    /**
     * 从已安装目录读清单（M37 热重载）：`package.json` 优先，其次 `manifest.json`（与安装时一致）。
     *
     * 和 [parse] 的区别：只读目录顶层的清单文件，不枚举/校验入口文件是否存在——入口检查
     * 由调用方（PluginStore.reload）做，这样「清单改了 main 但文件还没放」能给出更直白的错误。
     */
    fun readManifest(dir: File): ManifestRead {
        if (!dir.isDirectory) return ManifestRead.Failed("插件目录不在了：${dir.absolutePath}")
        val file = listOf("package.json", "manifest.json").map { File(dir, it) }.firstOrNull { it.isFile }
            ?: return ManifestRead.Missing
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrElse {
            return ManifestRead.Failed("读不了 ${file.name}：${it.message ?: it.javaClass.simpleName}")
        }
        val format = if (file.name == "package.json") PluginFormat.DSH else PluginFormat.OPERIT
        return when (val read = parseManifestText(text, format)) {
            is ManifestRead.Ok -> read
            is ManifestRead.Failed -> ManifestRead.Failed("${file.name}：${read.error}")
            ManifestRead.Missing -> ManifestRead.Missing
        }
    }

    /** 解析一段清单 JSON 文本（安装/热重载/单测共用）。 */
    fun parseManifestText(text: String, format: PluginFormat): ManifestRead {
        val json = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return ManifestRead.Failed("不是合法 JSON 对象")
        return manifestFrom(json, format)
    }

    private fun manifestFrom(json: JsonObject, format: PluginFormat): ManifestRead {
        val name = json.string("name")?.trim().orEmpty().ifEmpty { json.string("id")?.trim().orEmpty() }
        if (name.isEmpty()) return ManifestRead.Failed("清单里没有 name（插件名）")
        if (name.length > 120) return ManifestRead.Failed("插件名太长（>120 字符）")
        val id = (json.string("id")?.trim().orEmpty().ifEmpty { name })
        if (!ID_PATTERN.matches(id)) {
            return ManifestRead.Failed("插件 id 不合法：$id（只允许字母数字 @ . _ / -）")
        }
        val defaultMain = if (format == PluginFormat.DSH) "lib/index.js" else "index.js"
        val mainRaw = resolveEntryFromJson(json).orEmpty().ifEmpty { defaultMain }
        val main = normalizePath(mainRaw) ?: return ManifestRead.Failed("main 路径不合法：$mainRaw")
        // 权限：顶层 `permissions` 为准；DSH 的 package.json 也允许写在 `dsh.permissions`。
        // 官方 DSH npm 插件的 package.json 不含 Operit 的 permissions 字段：识别出它是真实 DSH 插件
        // （带 dsh 字段、exports["./client"] 或 @deepseek-ai/* 依赖）时，补齐标准 DSH 权限清单，
        // 避免所有 fetch/fs/ui 能力被静默拦截且插件页连授权入口都没有。
        val explicitPermissionRaw = json.stringList("permissions").ifEmpty {
            (json["dsh"] as? kotlinx.serialization.json.JsonObject)?.stringList("permissions").orEmpty()
        }
        val dshObject = json["dsh"] as? JsonObject
        val exportsObj = json["exports"] as? JsonObject
        val hasClientExport = exportsObj?.containsKey("./client") == true
        val hasDeepSeekDeps = listOf("dependencies", "peerDependencies", "optionalDependencies").any { section ->
            (json[section] as? JsonObject)?.keys?.any { it.startsWith("@deepseek-ai/") } == true
        }
        val isOfficialDshPackage = format == PluginFormat.DSH && (dshObject != null || hasClientExport || hasDeepSeekDeps)
        val permissionRaw = if (explicitPermissionRaw.isEmpty() && isOfficialDshPackage) {
            PluginPermissions.STANDARD_DSH_PERMISSIONS
        } else {
            explicitPermissionRaw
        }
        val permissions = PluginPermissions.parseAll(permissionRaw).map { it.raw }
        // ToolPkg/Operit 的配置：`config: { schema, default }`（docs/04 §6.1）。
        // 也容忍把 JSON Schema 直接写在 `config` 上（没有 default）。
        val configObject = json["config"] as? JsonObject
        val configSchema = (configObject?.get("schema") as? JsonObject)
            ?: configObject?.takeIf { it["type"] != null }
        val configDefaults = configObject?.get("default") as? JsonObject
        // DSH 扩展字段：客户端半侧（dsh.client 或 exports["./client"]）、组合包补丁、DSH 版本要求。
        val clientUi = dshObject?.get("client") != null || hasClientExport
        val bundlePatch = run {
            val bundle = dshObject?.get("bundle") as? JsonObject ?: return@run null
            when (val patch = bundle["patch"]) {
                is kotlinx.serialization.json.JsonPrimitive -> patch.contentOrNull
                is kotlinx.serialization.json.JsonArray ->
                    patch.firstOrNull()?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
                else -> null
            }
        }
        val enginesDsh = (json["engines"] as? JsonObject)?.string("dsh")
        return ManifestRead.Ok(
            PluginManifest(
                id = id,
                name = name,
                version = json.string("version")?.trim().orEmpty().ifEmpty { "0.0.0" },
                description = json.string("description")?.trim().orEmpty(),
                main = main,
                format = format,
                permissions = permissions,
                configSchema = configSchema,
                configDefaults = configDefaults,
                clientUi = clientUi,
                bundlePatch = bundlePatch,
                enginesDsh = enginesDsh,
                ownership = PluginOwnership.detect(json).ownership,
            ),
        )
    }

    /**
     * 路径归一化：`\` → `/`、去掉开头的 `./`，拒绝绝对路径、盘符、`..`、空段。
     * 不合法返回 null（zip-slip 第一道闸）。
     */
    fun normalizePath(raw: String): String? {
        var path = raw.trim().replace('\\', '/')
        if (path.isEmpty()) return null
        if (path.startsWith("/")) return null
        if (Regex("""^[A-Za-z]:""").containsMatchIn(path)) return null
        while (path.startsWith("./")) path = path.removePrefix("./")
        if (path.isEmpty()) return null
        val parts = path.split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) return null
        return parts.joinToString("/")
    }

    private fun isJunk(path: String): Boolean =
        path.startsWith("__MACOSX/") ||
            path.endsWith("/.DS_Store") ||
            path == ".DS_Store" ||
            path.substringAfterLast('/').startsWith("._")

    private fun readLimited(input: InputStream, limit: Long): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    /** 解析 package.json / manifest.json 入口：优先 main，再看 exports["."]（字符串或 import/default/require/node）与 module。 */
    fun resolveEntryFromJson(json: JsonObject): String? {
        json.string("main")?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        when (val exports = json["exports"]) {
            is kotlinx.serialization.json.JsonPrimitive -> exports.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            is JsonObject -> {
                val rootExport = exports["."] ?: exports
                val candidate = when (rootExport) {
                    is kotlinx.serialization.json.JsonPrimitive -> rootExport.contentOrNull
                    is JsonObject -> listOf("import", "default", "require", "node")
                        .firstNotNullOfOrNull { key ->
                            val v = rootExport[key]
                            when (v) {
                                is kotlinx.serialization.json.JsonPrimitive -> v.contentOrNull
                                is JsonObject -> (v["default"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
                                else -> null
                            }
                        }
                    else -> null
                }
                candidate?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            }
            else -> Unit
        }
        json.string("module")?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        return null
    }

    private fun kotlinx.serialization.json.JsonObject.string(key: String): String? =
        this[key]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }

    private fun kotlinx.serialization.json.JsonObject.stringList(key: String): List<String> =
        this[key]?.let { element ->
            runCatching { element.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull } }.getOrNull()
        }.orEmpty()
}
