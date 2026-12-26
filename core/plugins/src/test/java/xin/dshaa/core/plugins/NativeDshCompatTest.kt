package xin.dshaa.core.plugins

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.zip.GZIPOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 原生 DeepSeek Harness 插件兼容层单测：
 * 覆盖 npm `.tgz` 打包解析、DSH 自动默认权限、内置宿主服务、JVM 真实 crypto/zlib 沙箱、
 * `exports["./client"]` 入口与槽位静态检测、ESM 压缩语法转换与宿主 shim 完整性。
 */
class NativeDshCompatTest {

    private fun writeTgz(target: File, entries: Map<String, ByteArray>) {
        val tarOut = ByteArrayOutputStream()
        for ((name, data) in entries) {
            val header = ByteArray(512)
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            System.arraycopy(nameBytes, 0, header, 0, nameBytes.size.coerceAtMost(100))
            writeOctal(header, 100, 8, 0b110_100_100) // 0644
            writeOctal(header, 108, 8, 0)
            writeOctal(header, 116, 8, 0)
            writeOctal(header, 124, 12, data.size.toLong())
            writeOctal(header, 136, 12, 1700000000L)
            for (i in 148 until 156) header[i] = ' '.code.toByte()
            header[156] = '0'.code.toByte()
            "ustar".toByteArray(Charsets.US_ASCII).copyInto(header, 257)
            "00".toByteArray(Charsets.US_ASCII).copyInto(header, 263)
            var sum = 0
            for (b in header) sum += (b.toInt() and 0xFF)
            writeOctal(header, 148, 7, sum.toLong())
            header[155] = ' '.code.toByte()
            tarOut.write(header)
            tarOut.write(data)
            val rem = data.size % 512
            if (rem != 0) tarOut.write(ByteArray(512 - rem))
        }
        tarOut.write(ByteArray(1024))
        GZIPOutputStream(target.outputStream()).use { gz ->
            gz.write(tarOut.toByteArray())
        }
    }

    private fun writeOctal(buf: ByteArray, offset: Int, length: Int, value: Long) {
        val str = value.toString(8).padStart(length - 1, '0')
        val bytes = str.toByteArray(Charsets.US_ASCII)
        val start = offset + (length - 1 - bytes.size).coerceAtLeast(0)
        bytes.copyInto(buf, start, 0, bytes.size.coerceAtMost(length - 1))
        buf[offset + length - 1] = 0
    }

    @Test
    fun readsNpmTgzWithDshDefaultsAndClientExport() {
        val dir = Files.createTempDirectory("dsh-tgz-test").toFile()
        val tgz = File(dir, "dsh-demo-1.0.0.tgz")
        val pkgJson = """
            {
              "name": "@community/dsh-demo",
              "version": "1.2.3",
              "description": "Demo DSH plugin",
              "main": "./lib/index.js",
              "exports": {
                ".": "./lib/index.js",
                "./client": "./lib/client.js"
              },
              "dependencies": {
                "@deepseek-ai/dsh-core": "^1.0.0"
              }
            }
        """.trimIndent()
        writeTgz(
            tgz,
            mapOf(
                "package/package.json" to pkgJson.toByteArray(Charsets.UTF_8),
                "package/lib/index.js" to "export function apply(ctx) { ctx.webServer.register('/api/demo', (req, res) => res.end('ok')); }".toByteArray(Charsets.UTF_8),
                "package/lib/client.js" to "ctx.slots.register('sidebar.footer.action', () => null);".toByteArray(Charsets.UTF_8),
            ),
        )
        val read = PluginPackage.read(tgz)
        assertTrue(read is ArchiveRead.Ok, "Expected ArchiveRead.Ok but got $read")
        val parsed = PluginPackage.parse(read.files)
        assertTrue(parsed is PackageParse.Ok, "Expected PackageParse.Ok but got $parsed")
        val manifest = parsed.manifest
        assertEquals("@community/dsh-demo", manifest.id)
        assertEquals("lib/index.js", manifest.main)
        assertTrue(manifest.clientUi)
        assertTrue(manifest.permissions.contains("net:any"))
        assertTrue(manifest.permissions.contains("ui:slot"))
        assertTrue(manifest.permissions.contains("fs:workspace"))

        val autoGranted = PluginPermissions.autoGrantsForManifest(manifest)
        assertTrue("net:any" in autoGranted)
        assertFalse("shell" in autoGranted)
        assertFalse("fs:any" in autoGranted)
        assertFalse("device" in autoGranted)
    }

    @Test
    fun builtinHostServicesAreSatisfiedWithoutMissingErrors() {
        val record = PluginRecord(
            id = "demo",
            name = "Demo",
            version = "1.0.0",
            description = "",
            path = "/tmp/demo",
            main = "lib/index.js",
            format = PluginFormat.DSH.name,
            enabled = true,
            tools = emptyList(),
            imports = emptyList(),
            error = null,
            installedAt = 0L,
            injects = listOf(
                PluginDependencyRef("webServer", optional = false),
                PluginDependencyRef("translator", optional = false),
                PluginDependencyRef("storage", optional = false),
                PluginDependencyRef("unknownCustomSvc", optional = false),
            ),
        )
        val resolved = PluginServices.resolve(listOf(record))
        assertEquals(listOf("unknownCustomSvc"), resolved.missing["demo"])
        val edgesByName = resolved.edges["demo"]!!.associateBy { it.name }
        assertTrue(edgesByName["webServer"]!!.satisfied)
        assertTrue(edgesByName["translator"]!!.satisfied)
        assertTrue(edgesByName["storage"]!!.satisfied)
        assertFalse(edgesByName["unknownCustomSvc"]!!.satisfied)
    }

    @Test
    fun sandboxCryptoAndZlibExecuteRealJvmPrimitives() {
        val dir = Files.createTempDirectory("dsh-sandbox-crypto").toFile()
        val sandbox = PluginSandbox("demo", dir, emptyList(), emptyList())
        val helloB64 = Base64.getEncoder().encodeToString("hello".toByteArray(Charsets.UTF_8))
        val secretB64 = Base64.getEncoder().encodeToString("secret".toByteArray(Charsets.UTF_8))
        val shaRes = Json.parseToJsonElement(
            sandbox.call("crypto.hash", """{"algorithm":"sha256","base64":"$helloB64"}""").payloadJson,
        ).jsonObject
        assertEquals("true", shaRes["ok"]?.jsonPrimitive?.content)
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            shaRes["hex"]?.jsonPrimitive?.content,
        )

        val hmacRes = Json.parseToJsonElement(
            sandbox.call("crypto.hmac", """{"algorithm":"sha256","keyBase64":"$secretB64","base64":"$helloB64"}""").payloadJson,
        ).jsonObject
        assertEquals("true", hmacRes["ok"]?.jsonPrimitive?.content)
        assertEquals(
            "88aab3ede8d3adf94d26ab90d3bafd4a2083070c3bcce9c014ee04a443847c0b",
            hmacRes["hex"]?.jsonPrimitive?.content,
        )

        val rawB64 = Base64.getEncoder().encodeToString("DeepSeek Harness Liquid Glass!".toByteArray(Charsets.UTF_8))
        val gzRes = Json.parseToJsonElement(
            sandbox.call("zlib.gzip", """{"base64":"$rawB64"}""").payloadJson,
        ).jsonObject
        assertEquals("true", gzRes["ok"]?.jsonPrimitive?.content)
        val compressedB64 = gzRes["base64"]!!.jsonPrimitive.content

        val ungzRes = Json.parseToJsonElement(
            sandbox.call("zlib.gunzip", """{"base64":"$compressedB64"}""").payloadJson,
        ).jsonObject
        assertEquals("true", ungzRes["ok"]?.jsonPrimitive?.content)
        assertEquals(rawB64, ungzRes["base64"]?.jsonPrimitive?.content)
    }

    @Test
    fun clientEntryResolvesExportsWithoutDshClientBlockAndDetectsSlots() {
        val root = Files.createTempDirectory("dsh-client-slots").toFile()
        File(root, "package.json").writeText(
            """{"name":"x","exports":{"./client":{"import":"./lib/client.js"}}}""",
            Charsets.UTF_8,
        )
        File(root, "lib").mkdirs()
        File(root, "lib/client.js").writeText(
            """
            export function apply(ctx) {
              ctx.slots.register('sidebar.footer.action', () => null);
              ctx.slots.register("conversation.composer.dock", () => null);
            }
            """.trimIndent(),
            Charsets.UTF_8,
        )
        val res = PluginClientEntry.resolve(root)
        assertTrue(res is PluginClientEntry.Result.Resolved)
        assertEquals("lib/client.js", res.entry)
        val slots = PluginClientEntry.detectSlots(root, res.entry)
        assertTrue("sidebar.footer.action" in slots)
        assertTrue("conversation.composer.dock" in slots)
        assertFalse("shell.overlay" in slots)
    }

    @Test
    fun transformHandlesMinifiedExportsAndImportMetaFilename() {
        val src = """
            import path from 'node:path';
            const here = import.meta.filename;
            const { a, b } = { a: 1, b: 2 };
            function apply(ctx) { return path.basename(here) + a + b; }
            export{apply as apply,here as file};
        """.trimIndent()
        val transformed = PluginModule.transform(src)
        assertFalse(transformed.code.contains("export{"))
        assertFalse(transformed.code.contains("import.meta.filename"))
        val exportMap = transformed.exports.associate { it.exported to it.local }
        assertEquals("apply", exportMap["apply"])
        assertEquals("here", exportMap["file"])
        assertTrue("node:path" in transformed.imports)
    }

    @Test
    fun realLocalDshPluginsResolveAndTransformCleanlyIfPresent() {
        val candidates = listOf(
            File("D:/dsh/dsh-quick-translate"),
            File("D:/dsh/sidebar-usage-plugin"),
        ).filter { it.isDirectory && File(it, "package.json").isFile }
        for (dir in candidates) {
            val clientRes = PluginClientEntry.resolve(dir)
            if (clientRes is PluginClientEntry.Result.Resolved) {
                val slots = PluginClientEntry.detectSlots(dir, clientRes.entry)
                assertTrue(slots.isNotEmpty(), "Expected detected client slots in ${dir.name}")
            }
            val mainFile = listOf("lib/index.js", "dist/index.js", "index.js")
                .map { File(dir, it) }
                .firstOrNull { it.isFile }
            if (mainFile != null) {
                val transformed = PluginModule.transform(mainFile.readText(Charsets.UTF_8))
                assertTrue(transformed.code.isNotBlank())
            }
        }
    }
}
