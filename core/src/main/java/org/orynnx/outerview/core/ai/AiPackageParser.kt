package org.orynnx.outerview.core.ai

import org.orynnx.outerview.core.TemplateCommandFinding
import org.orynnx.outerview.core.internal.MamlXmlSecurityScanner
import org.orynnx.outerview.core.internal.SecureManifestXml
import org.orynnx.outerview.core.internal.SecureZipValidation
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** Shared by the picker and privileged host. This validates data; it never executes a script. */
object AiPackageParser {
    const val MAX_PACKAGE_BYTES = 16L * 1024 * 1024
    const val MAX_EXPANDED_BYTES = 32L * 1024 * 1024
    const val MAX_ENTRIES = 512
    const val MAX_XML_BYTES = 2 * 1024 * 1024
    const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
    private const val MAX_RATIO = 200L
    private const val STREAM_BUFFER_BYTES = 16 * 1024
    private val payloadNames = setOf("rearscreen", "rearScreen.mrc")
    private val iconPaths = listOf("app/app_icon.png", "app_icon.png")
    private val previewComparator = compareBy<String> { it.contains("dark", ignoreCase = true) }
        .thenBy { it != "preview/preview.png" }
        .thenBy { it }
    private const val SCRIPT_WARNING = "此应用包含可执行 JavaScript，将由系统背屏宿主运行；请只导入可信来源。"

    /** Supports a raw MAML ZIP or one outer theme ZIP containing rearscreen/rearScreen.mrc. */
    @JvmStatic
    fun parse(file: File): AiParsedPackage = parse(file) { null }

    // 原文件名来自文件选择器。宿主和预览使用的临时文件名都不能作为应用名。
    internal fun parse(file: File, fileNameHint: () -> String?): AiParsedPackage {
        require(file.isFile && file.length() in 1..MAX_PACKAGE_BYTES) { "应用包必须是 1 字节至 16 MB 的 ZIP/MRC 文件" }
        var innerTemp: File? = null
        try {
            val budget = Budget()
            // Never use an archive entry as a path. The temporary filename is generated locally.
            val candidateTemp = File.createTempFile("ai-validate-", ".zip", file.absoluteFile.parentFile)
            innerTemp = candidateTemp
            val outer = scanArchive(file, budget, capturePayloadTo = candidateTemp, allowPayload = true)
            val hasManifest = outer.manifestBytes != null
            val hasPayload = outer.payloadNames.isNotEmpty()
            require(!(hasManifest && hasPayload)) { "应用包同时包含 manifest.xml 和内层资源，无法确定入口" }
            if (hasManifest) {
                return packageWithArtwork(budget, file.readBytes(), fileNameHint, outer)
            }
            require(outer.payloadNames.size == 1) { "需要根目录 manifest.xml，或唯一的 rearscreen/rearScreen.mrc 资源" }
            require(candidateTemp.length() in 1..MAX_PACKAGE_BYTES && isZipFile(candidateTemp)) { "内层背屏资源不是有效 ZIP" }
            val inner = scanArchive(candidateTemp, budget, capturePayloadTo = null, allowPayload = false)
            return packageWithArtwork(budget, candidateTemp.readBytes(), fileNameHint, outer, inner)
        } catch (error: IllegalArgumentException) {
            throw error
        } catch (error: Exception) {
            throw IllegalArgumentException("无法读取应用 ZIP：${error.message}", error)
        } finally {
            innerTemp?.delete()
        }
    }

    // 主题宿主只复制 preview/ 的第一个文件。先确定一张图，避免依赖 ZIP 目录顺序。
    private fun packageWithArtwork(
        budget: Budget,
        payload: ByteArray,
        fileNameHint: () -> String?,
        outer: ArchiveScan,
        inner: ArchiveScan? = null,
    ): AiParsedPackage {
        val manifest = (inner ?: outer).manifestBytes ?: throw IllegalArgumentException("内层资源缺少 manifest.xml")
        val widgetName = readWidgetName(manifest)
        val name = outer.descriptionBytes?.let(::readName)
            ?: inner?.descriptionBytes?.let(::readName)
            ?: widgetName ?: fileNameHint() ?: "智能应用"
        val preview = (outer.previewBytes ?: inner?.previewBytes)?.also { validateImage(it, "预览图") }
        val icon = (outer.iconBytes ?: inner?.iconBytes)?.also { validateImage(it, "图标") }
        val warnings = buildList {
            if (budget.findings.any { it.type == "JavaScript" }) add(SCRIPT_WARNING)
            if (icon == null && preview == null) add("应用包没有图标，将使用默认图标。")
            if (preview == null) add("未提供预览图，将使用名称占位图。")
        }
        return AiParsedPackage(name, payload, icon, preview, warnings, budget.findings.toList())
    }

    private fun isPreviewPath(path: String): Boolean {
        val file = path.lowercase(Locale.ROOT)
        return (file.startsWith("preview/") || file.substringBeforeLast('.') in setOf("preview", "preview_light", "preview_dark")) &&
            file.substringAfterLast('.') in setOf("png", "jpg", "jpeg", "webp")
    }

    /** 旧版只保留了内层 MRC 和单独的预览图。只读取选中的图片，不解压整个应用。 */
    fun installedIcon(archive: File, savedPreview: File?, thumbnail: (ByteArray) -> ByteArray = { it }): ByteArray? = ZipFile(archive).use { zip ->
        val icon = iconPaths.firstNotNullOfOrNull(zip::getEntry)
        if (icon == null && savedPreview != null) return thumbnail(savedPreview.readBytes())
        val entry = icon ?: zip.entries().asSequence().filter { isPreviewPath(it.name) }
            .minWithOrNull { a, b -> previewComparator.compare(a.name, b.name) } ?: return null
        val bytes = zip.getInputStream(entry).use { it.readNBytes(MAX_IMAGE_BYTES + 1) }
        validateImage(bytes, "图标")
        if (icon == null) thumbnail(bytes) else bytes
    }

    private class Budget(var expanded: Long = 0, var entries: Int = 0) {
        val findings = linkedSetOf<TemplateCommandFinding>()
    }

    private class ArchiveScan(
        val manifestBytes: ByteArray?,
        val descriptionBytes: ByteArray?,
        val iconBytes: ByteArray?,
        val previewBytes: ByteArray?,
        val payloadNames: List<String>,
    )

    private fun scanArchive(
        file: File,
        budget: Budget,
        capturePayloadTo: File?,
        allowPayload: Boolean,
    ): ArchiveScan {
        val seen = mutableSetOf<String>()
        val files = mutableSetOf<String>()
        var hasEntry = false
        var manifestBytes: ByteArray? = null
        var descriptionBytes: ByteArray? = null
        var iconPath: String? = null
        var iconBytes: ByteArray? = null
        var previewPath: String? = null
        var previewBytes: ByteArray? = null
        val foundPayloads = mutableListOf<String>()

        ZipFile(file).use { zip ->
            val entries = zip.entries()
            val buffer = ByteArray(STREAM_BUFFER_BYTES)
            while (entries.hasMoreElements()) {
                require(++budget.entries <= MAX_ENTRIES) { "ZIP 文件项数量超过 $MAX_ENTRIES" }
                val entry = entries.nextElement()
                val path = SecureZipValidation.normalizedPath(entry, "不安全的 ZIP 路径", "禁止 ZIP 绝对路径")
                require(path.length <= 512 && ':' !in path) { "ZIP 路径过长或含不允许的字符" }
                val key = path.lowercase(Locale.ROOT)
                require(seen.add(key)) { "ZIP 含重复或大小写冲突的路径：$path" }
                if (entry.isDirectory) {
                    require(entry.size <= 0) { "目录项不能携带文件内容" }
                    continue
                }
                hasEntry = true
                files += key
                require(entry.size in -1L..MAX_PACKAGE_BYTES && entry.compressedSize >= -1L) {
                    "ZIP 文件项大小无效或超过 16 MB"
                }

                val isPayload = path in payloadNames
                if (isPayload) {
                    require(allowPayload) { "嵌套层数超限：只支持一层主题外包" }
                    foundPayloads += path
                    require(foundPayloads.size == 1) { "需要根目录 manifest.xml，或唯一的 rearscreen/rearScreen.mrc 资源" }
                } else {
                    require(!path.endsWith(".zip", true) && !path.endsWith(".mrc", true)) {
                        "嵌套层数超限或包含额外 ZIP/MRC：只支持一层主题外包"
                    }
                }

                val isXml = path.endsWith(".xml", ignoreCase = true)
                val isIcon = path in iconPaths && (iconPath == null || path == iconPaths.first())
                val isPreview = isPreviewPath(path) &&
                    (previewPath == null || previewComparator.compare(path, previewPath) < 0)
                val captureLimit = when {
                    isXml -> MAX_XML_BYTES
                    isIcon || isPreview -> MAX_IMAGE_BYTES
                    else -> null
                }
                val captureBuffer = captureLimit?.let { ByteArrayOutputStream(minOf(it, STREAM_BUFFER_BYTES)) }
                val payloadOut = if (isPayload && capturePayloadTo != null) FileOutputStream(capturePayloadTo) else null

                val crc = CRC32()
                val header = ByteArray(4)
                var headerLen = 0
                var entryBytes = 0L
                try {
                    zip.getInputStream(entry).use { input ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            require(entryBytes <= MAX_PACKAGE_BYTES - read) { "ZIP 文件项大小无效或超过 16 MB" }
                            require(budget.expanded <= MAX_EXPANDED_BYTES - read) { "ZIP 解压总量超过 32 MB" }
                            entryBytes += read
                            budget.expanded += read
                            crc.update(buffer, 0, read)
                            if (headerLen < 4) {
                                val copy = minOf(4 - headerLen, read)
                                System.arraycopy(buffer, 0, header, headerLen, copy)
                                headerLen += copy
                            }
                            if (captureBuffer != null) {
                                require(captureBuffer.size() <= captureLimit - read) { "ZIP 文件项超过允许大小" }
                                captureBuffer.write(buffer, 0, read)
                            }
                            payloadOut?.write(buffer, 0, read)
                        }
                    }
                } finally {
                    payloadOut?.close()
                }

                if (entry.size >= 0L) {
                    require(entryBytes == entry.size) { "ZIP 文件项大小不一致" }
                }
                if (entry.crc >= 0L) {
                    require(entry.crc == crc.value) { "ZIP 文件项 CRC 校验失败" }
                }
                if (entryBytes > 1024 * 1024 && entry.compressedSize >= 0L) {
                    require(entryBytes <= maxOf(1L, entry.compressedSize) * MAX_RATIO) { "ZIP 压缩比异常" }
                }
                if (!isPayload && headerLen == 4 && isZipMagic(header)) {
                    throw IllegalArgumentException("嵌套层数超限或包含额外 ZIP/MRC：只支持一层主题外包")
                }

                if (captureBuffer != null) {
                    val bytes = captureBuffer.toByteArray()
                    if (isXml) {
                        // Validate XML syntax/entities, not a blacklist of native MAML features.
                        // ContentProviderBinder and commands are part of the host's application API.
                        MamlXmlSecurityScanner.inspect(bytes, path).securityFindings.mapTo(budget.findings) {
                            TemplateCommandFinding(it.type, it.detail)
                        }
                        if (path == "manifest.xml") manifestBytes = bytes
                        if (path == "description.xml") descriptionBytes = bytes
                    } else if (isIcon) {
                        iconPath = path
                        iconBytes = bytes
                    } else if (isPreview) {
                        previewPath = path
                        previewBytes = bytes
                    }
                }
            }
        }
        require(hasEntry) { "ZIP 为空" }
        for (path in seen) {
            val parts = path.split('/')
            for (count in 1 until parts.size) {
                require(parts.take(count).joinToString("/") !in files) { "ZIP 文件和目录路径冲突" }
            }
        }
        return ArchiveScan(manifestBytes, descriptionBytes, iconBytes, previewBytes, foundPayloads)
    }

    private fun isZipFile(file: File): Boolean {
        if (file.length() < 4) return false
        val header = ByteArray(4)
        file.inputStream().use { input ->
            if (input.read(header) != 4) return false
        }
        return isZipMagic(header)
    }

    private fun isZipMagic(bytes: ByteArray): Boolean = bytes.size >= 4 && bytes[0] == 0x50.toByte() &&
        bytes[1] == 0x4b.toByte() && ((bytes[2] == 3.toByte() && bytes[3] == 4.toByte()) ||
        (bytes[2] == 5.toByte() && bytes[3] == 6.toByte()) || (bytes[2] == 7.toByte() && bytes[3] == 8.toByte()))

    private fun readWidgetName(bytes: ByteArray): String? {
        val widget = SecureManifestXml.parse(bytes).documentElement
        require(widget.tagName == "Widget") { "manifest.xml 根节点必须是 Widget" }
        // name 是控件 ID。资源引用和变量表达式只能在宿主里解析。
        return listOf("appName", "title").firstNotNullOfOrNull { tag ->
            AiAppName.clean(widget.getAttribute(tag))?.takeUnless {
                it.first() in "@#$?" || it.contains("\${")
            }
        }
    }

    private fun readName(bytes: ByteArray): String? {
        val document = SecureManifestXml.parse(bytes)
        require(document.documentElement.tagName in setOf("theme", "MIUI-Theme")) { "description.xml 根节点必须是 theme 或 MIUI-Theme" }
        val type = document.getElementsByTagName("resourceType").item(0)?.textContent?.trim().orEmpty()
        require(type.isEmpty() || type == "rearscreen") { "这不是背屏应用资源" }
        return listOf("appName", "title").firstNotNullOfOrNull { tag ->
            AiAppName.clean(document.getElementsByTagName(tag).item(0)?.textContent)
        }
    }

    private fun validateImage(bytes: ByteArray, label: String) {
        require(bytes.size in 8..MAX_IMAGE_BYTES) { "$label 大小无效或超过 8 MB" }
        val png = bytes.take(8).toByteArray().contentEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
        val jpeg = bytes[0] == (-1).toByte() && bytes[1] == (-40).toByte() && bytes[2] == (-1).toByte()
        val webp = bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP"
        require(png || jpeg || webp) { "$label 不是支持的 PNG/JPEG/WebP" }
    }
}
