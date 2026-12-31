package org.orynnx.outerview.core.ai

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AiPackageParserTest {
    @get:Rule val temporary = TemporaryFolder()
    private val manifest = """<Widget version="2"><JsCanvas name="main"><Script><![CDATA[let count = 0; function tap() { count++; }]]></Script></JsCanvas></Widget>""".toByteArray()

    @Test fun `raw script card preserves payload and explicitly warns about executable code`() {
        val bytes = archive("manifest.xml" to manifest, "assets/index.html" to "<canvas></canvas>".toByteArray())
        val parsed = AiPackageParser.parse(save(bytes))
        assertArrayEquals(bytes, parsed.mamlZipBytes)
        assertEquals("智能应用", parsed.name)
        assertNull(parsed.appIconBytes)
        assertNull(parsed.previewBytes)
        assertTrue(parsed.warnings.any { it.contains("可执行 JavaScript") })
    }

    @Test fun `unnamed raw app uses the selected document rather than its staging file`() {
        val raw = archive("manifest.xml" to manifest)
        val file = save(raw)
        val parsed = AiPackageParser.parse(file) {
            AiAppName.fromDocument("Orynnx-StarNap-3D.mrc", "msf:4321")
        }
        assertEquals("Orynnx-StarNap-3D", parsed.name)
        assertArrayEquals(raw, parsed.mamlZipBytes)
        assertEquals("智能应用", AiPackageParser.parse(file).name)
    }

    @Test fun `prefer outer title then inner metadata then static widget title without querying provider`() {
        val widget = """<Widget appName="根应用名" title="根标题" name="id"/>""".toByteArray()
        val inner = archive(
            "manifest.xml" to widget,
            "description.xml" to "<theme><title>内标题</title><appName>内应用名</appName></theme>".toByteArray(),
        )
        fun named(bytes: ByteArray) = AiPackageParser.parse(save(bytes)) { error("不应查询文件名") }.name
        fun wrapped(title: String) = archive(
            "rearscreen" to inner,
            "description.xml" to "<MIUI-Theme><title>$title</title></MIUI-Theme>".toByteArray(),
        )
        assertEquals("外标题", named(wrapped("外标题")))
        assertEquals("智能应用", named(wrapped("智能应用")))
        assertEquals("内应用名", named(wrapped(" ")))
        assertEquals("根应用名", named(archive("manifest.xml" to widget)))
        val title = """<Widget appName="@variable" title="根标题"/>""".toByteArray()
        assertEquals("根标题", named(archive("rearScreen.mrc" to archive("manifest.xml" to title))))
    }

    @Test fun `widget ids expressions and nested titles are not app names`() {
        val widget = """<Widget name="main" title="@string/title" appName="#var"><Text title="文字"/></Widget>"""
        val parsed = AiPackageParser.parse(save(archive("manifest.xml" to widget.toByteArray()))) {
            AiAppName.fromDocument(null, "primary:Download/节拍器.2.ZIP")
        }
        assertEquals("节拍器.2", parsed.name)
    }

    @Test fun `file name hints strip paths controls and bidi and stay inside the import limit`() {
        assertEquals("计时器", AiAppName.fromDocument("C:\\tmp\\计\u202E时\n器.zip", "另一个.mrc"))
        assertEquals("星轨", AiAppName.fromDocument("  .zip", "primary:Download/星轨.mrc"))
        assertNull(AiAppName.fromDocument(null, "msf:4321"))
        assertNull(AiAppName.fromDocument(null, "1327"))
        assertNull(AiAppName.fromDocument(null, "primary:Download/.mrc"))
        val prefix = "星".repeat(79)
        assertEquals(prefix, AiAppName.fromDocument("$prefix🌟.zip", null))
        assertEquals("🌟".repeat(40), AiAppName.fromDocument("🌟".repeat(41) + ".mrc", null))
    }

    @Test fun `a title is display text even if it contains a slash`() {
        val raw = archive(
            "manifest.xml" to manifest,
            "description.xml" to "<theme><title>时钟/天气</title></theme>".toByteArray(),
        )
        assertEquals("时钟/天气", AiPackageParser.parse(save(raw)) { "download" }.name)
    }

    @Test fun `provider labels keep version numbers without a package extension`() {
        assertEquals("天气 1.2", AiAppName.fromDocument("天气 1.2", "msf:42"))
        assertEquals("天气 1.2", AiAppName.fromDocument("天气 1.2.mrc", "msf:42"))
    }

    @Test fun `raw MRC preserves its artwork name and exact script payload`() {
        val png = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 0)
        val raw = archive(
            "manifest.xml" to manifest,
            "description.xml" to "<MIUI-Theme><title>星轨</title></MIUI-Theme>".toByteArray(),
            "preview/preview_dark.png" to (png + 2.toByte()),
            "preview/preview.png" to png,
            "app/app_icon.png" to (png + 1.toByte()),
        )
        val parsed = AiPackageParser.parse(save(raw))
        assertArrayEquals(raw, parsed.mamlZipBytes)
        assertEquals("星轨", parsed.name)
        assertArrayEquals(png, parsed.previewBytes)
        assertArrayEquals(png + 1.toByte(), parsed.appIconBytes)
        assertEquals(1, parsed.warnings.size)
    }

    @Test fun `missing icon reuses the preferred preview including a dark only fallback`() {
        val dark = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 0)
        val light = dark + 1.toByte()
        val raw = archive(
            "manifest.xml" to manifest,
            "preview/preview_dark.png" to dark,
            "preview/preview_light.png" to light,
        )
        val parsed = AiPackageParser.parse(save(raw))
        assertArrayEquals(light, parsed.previewBytes)
        assertSame(parsed.previewBytes, parsed.appIconBytes)
        assertFalse(parsed.warnings.any { "默认图标" in it })
        val wrapped = AiPackageParser.parse(save(archive("rearscreen" to raw, "preview_dark.png" to dark)))
        assertArrayEquals(dark, wrapped.previewBytes)
        assertSame(wrapped.previewBytes, wrapped.appIconBytes)
    }

    @Test fun `legacy installs recover inner artwork without replacing an outer preview with an inner preview`() {
        val png = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)
        val saved = save(png + 1.toByte())
        val inner = save(archive("app_icon.png" to png, "preview.png" to (png + 2.toByte())))
        assertArrayEquals(png, AiPackageParser.installedIcon(inner, saved) { error("must keep the original icon") })
        val previewOnly = save(archive("preview/preview_light.png" to png))
        assertArrayEquals(saved.readBytes(), AiPackageParser.installedIcon(previewOnly, saved))
        assertArrayEquals(png + 3.toByte(), AiPackageParser.installedIcon(previewOnly, null) { it + 3.toByte() })
        assertNull(AiPackageParser.installedIcon(save(archive("manifest.xml" to manifest)), null))
    }

    @Test fun `inner artwork fills missing outer fields but an outer preview wins`() {
        val png = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 0)
        val inner = archive("manifest.xml" to manifest, "preview.png" to png, "app_icon.png" to png)
        val wrapped = AiPackageParser.parse(save(archive("rearscreen" to inner)))
        assertArrayEquals(png, wrapped.previewBytes)
        assertArrayEquals(png, wrapped.appIconBytes)
        val outerPreview = png + 2.toByte()
        val override = AiPackageParser.parse(save(archive("rearscreen" to inner, "preview/preview.png" to outerPreview)))
        assertArrayEquals(outerPreview, override.previewBytes)
        assertArrayEquals(png, override.appIconBytes)
        assertThrows(IllegalArgumentException::class.java) {
            AiPackageParser.parse(save(archive("manifest.xml" to manifest, "preview.png" to ByteArray(12))))
        }
    }

    @Test fun `theme wrapper resolves friendly name and returns only inner maml archive`() {
        val inner = archive("manifest.xml" to manifest)
        val png = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 0)
        val outer = archive(
            "description.xml" to "<theme><resourceType>rearscreen</resourceType><appName>计数器</appName></theme>".toByteArray(),
            "rearscreen" to inner,
            "app/app_icon.png" to png,
            "preview/preview_dark.png" to png,
            "preview/preview_light.png" to (png + 1.toByte()),
        )
        val parsed = AiPackageParser.parse(save(outer))
        assertEquals("计数器", parsed.name)
        assertArrayEquals(inner, parsed.mamlZipBytes)
        assertArrayEquals(png, parsed.appIconBytes)
        assertArrayEquals(png + 1.toByte(), parsed.previewBytes)
        assertEquals(1, parsed.warnings.size)
    }

    @Test fun `MIUI Theme learning package and rearScreen mrc wrapper are supported`() {
        val inner = archive("manifest.xml" to manifest)
        val file = save(archive(
            "rearScreen.mrc" to inner,
            "description.xml" to "<MIUI-Theme><title>轻触计数器 - 实验样例</title><version>0.1.0</version></MIUI-Theme>".toByteArray(),
        ))
        val parsed = AiPackageParser.parse(file)
        assertEquals("轻触计数器 - 实验样例", parsed.name)
        assertArrayEquals(inner, parsed.mamlZipBytes)
    }

    @Test fun `rejects traversal absolute windows and backslash paths without creating files`() {
        for (unsafe in listOf("../escape", "/absolute", "C:/absolute", "assets/../../escape", "assets\\..\\escape", "assets//a", "assets/a:b")) {
            invalid(archive("manifest.xml" to manifest, unsafe to byteArrayOf(1)))
        }
        assertFalse(File(temporary.root.parentFile, "escape").exists())
    }

    @Test fun `rejects case aliases and file directory collisions`() {
        invalid(archive("manifest.xml" to manifest, "MANIFEST.XML" to manifest))
        invalid(archive("manifest.xml" to manifest, "assets" to byteArrayOf(1), "assets/a" to byteArrayOf(2)))
        invalid(archive("manifest.xml" to manifest, "assets/a" to byteArrayOf(2), "assets" to byteArrayOf(1)))
    }

    @Test fun `rejects DOCTYPE and external entities in any xml including metadata`() {
        val entity = """<!DOCTYPE Widget [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><Widget><JsCanvas><Script>&xxe;</Script></JsCanvas></Widget>""".toByteArray()
        invalid(archive("manifest.xml" to entity))
        invalid(archive("manifest.xml" to manifest, "strings/x.xml" to entity))
        val utf16 = ("\uFEFF" + String(entity)).toByteArray(Charsets.UTF_16LE)
        invalid(archive("manifest.xml" to utf16))
    }

    @Test fun `Credex provider and refresh commands preserve the native package`() {
        val provider = """
            <VariableBinders>
                <ContentProviderBinder name="credex" uri="content://com.nickwoluff.credex/quota/assistant" columns="five_hour_remaining" countName="rows">
                    <Variable name="quota" type="int" column="five_hour_remaining" row="0"/>
                </ContentProviderBinder>
            </VariableBinders>
            <ExternalCommands><Trigger action="init,resume"><BinderCommand name="credex" command="refresh"/></Trigger></ExternalCommands>
        """.trimIndent()
        val nativeManifest = String(manifest).replace("</Widget>", "$provider</Widget>")
        val bytes = archive("manifest.xml" to nativeManifest.toByteArray())
        assertArrayEquals(bytes, AiPackageParser.parse(save(bytes)).mamlZipBytes)
    }

    @Test fun `native MAML commands are passed through without a capability blacklist`() {
        val commands = """
            <VariableBinders><WebServiceBinder name="service" uri="https://example.invalid/status"/><BroadcastBinder name="events" action="example.STATE"/></VariableBinders>
            <CommandTriggers><Trigger action="up">
                <IntentCommand action="android.intent.action.MAIN" package="com.nickwoluff.credex"/>
                <MethodCommand target="view" method="requestUpdate"/>
                <ExternCommand command="refresh"/>
                <Command target="wifi" value="toggle"/>
            </Trigger></CommandTriggers>
        """.trimIndent()
        val bytes = archive("manifest.xml" to String(manifest).replace("</Widget>", "$commands</Widget>").toByteArray())
        assertArrayEquals(bytes, AiPackageParser.parse(save(bytes)).mamlZipBytes)
    }

    @Test fun `rejects extra nested archives even when hidden as image data`() {
        val inner = archive("manifest.xml" to manifest)
        val middle = archive("rearscreen" to inner)
        invalid(archive("rearscreen" to middle))
        invalid(archive("manifest.xml" to manifest, "assets/hidden.png" to inner))
        invalid(archive("rearscreen" to inner, "extras.zip" to inner))
        assertTrue(temporary.root.listFiles().orEmpty().none { it.name.startsWith("ai-validate-") })
    }

    @Test fun `pure MAML accepted without fake scripts and external capabilities remain visible`() {
        val art = """<Widget><Text text="hello"/></Widget>""".toByteArray()
        val parsed = AiPackageParser.parse(save(archive("manifest.xml" to art)))
        assertTrue(parsed.findings.isEmpty())
        assertFalse(parsed.warnings.any { "JavaScript" in it })
        val nested = """<Group><ContentProviderBinder uri="content://example/cards"/><IntentCommand action="open"/></Group>"""
        val app = AiPackageParser.parse(save(archive("manifest.xml" to manifest, "page.xml" to nested.toByteArray())))
        assertEquals(setOf("JavaScript", "ContentProviderBinder", "IntentCommand"), app.findings.map { it.type }.toSet())
    }

    @Test fun `rejects ambiguous entry points and malformed xml`() {
        val inner = archive("manifest.xml" to manifest)
        invalid(archive("manifest.xml" to manifest, "rearscreen" to inner))
        invalid(archive("rearscreen" to inner, "rearScreen.mrc" to inner))
        invalid(archive("manifest.xml" to "<Widget>".toByteArray()))
    }

    @Test fun `enforces entry count decompressed aggregate and compression ratio limits`() {
        val many = (0..AiPackageParser.MAX_ENTRIES).map { "asset/$it" to byteArrayOf(0) }.toTypedArray()
        invalid(archive("manifest.xml" to manifest, *many))
        val aggregate = (0..32).map { "asset/$it" to ByteArray(1024 * 1024) }.toTypedArray()
        invalid(archive("manifest.xml" to manifest, *aggregate))
        invalid(archive("manifest.xml" to manifest, "bomb" to ByteArray(2 * 1024 * 1024)))
    }

    @Test fun `rejects malformed and oversized input and keeps original bytes untouched`() {
        invalid("not a zip".toByteArray())
        val oversized = temporary.newFile()
        java.io.RandomAccessFile(oversized, "rw").use { it.setLength(AiPackageParser.MAX_PACKAGE_BYTES + 1) }
        assertThrows(IllegalArgumentException::class.java) { AiPackageParser.parse(oversized) }
        val outer = archive("rearscreen" to archive("manifest.xml" to manifest))
        val file = save(outer)
        AiPackageParser.parse(file)
        assertArrayEquals(outer, file.readBytes())
    }

    private fun invalid(bytes: ByteArray) {
        assertThrows(IllegalArgumentException::class.java) { AiPackageParser.parse(save(bytes)) }
    }
    private fun save(bytes: ByteArray): File = temporary.newFile().apply { writeBytes(bytes) }
    private fun archive(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().use { buffer ->
        ZipOutputStream(buffer).use { zip ->
            entries.forEach { (path, bytes) -> zip.putNextEntry(ZipEntry(path)); zip.write(bytes); zip.closeEntry() }
        }
        buffer.toByteArray()
    }
}
