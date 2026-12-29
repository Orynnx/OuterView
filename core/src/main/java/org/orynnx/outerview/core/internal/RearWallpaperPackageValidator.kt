package org.orynnx.outerview.core.internal

import org.orynnx.outerview.core.TemplateCommandFinding
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile

object RearWallpaperPackageValidator {
    const val MaxCompressedBytes = 32L * 1024L * 1024L
    const val MaxExpandedBytes = 128L * 1024L * 1024L
    const val MaxEntries = 2048
    const val MaxDescriptorBytes = 2 * 1024 * 1024
    // Real rear-screen MRC packages use MAML Widget version="1". This must not be
    // confused with Smart Assistant's Widget version="2" card contract.
    const val MaxPreviewBytes = 8L * 1024 * 1024
    private val previewName = Regex(
        """(?:preview/)?preview(?:_rearscreen)?(?:_light|_dark)?(?:_[0-9]+)?\.(?:png|jpg|jpeg|webp)""",
        RegexOption.IGNORE_CASE,
    )
    private val allowedRoots = setOf("Widget", "MiWallpaper", "Wallpaper", "Root")
    // Controls understood by the theme host's rear MAML editor. Language, item and
    // other children configure their parent and are not independent controls.
    private val editTags = setOf(
        "Align", "AnimatVar", "BackgroudMode", "Color", "ColorGroup", "CustomColor",
        "CustomEditLink", "DropDown", "FontSize", "HyperMaterialOnOff", "ImagePick",
        "ImageSelect", "Intent", "MultiModeImageList", "MultiImageSelect", "OnOff",
        "SeekBar", "SetDate", "StringVar", "StylePicker", "Text", "TextPreference",
    )

    private fun hasVisibleControl(root: Element): Boolean {
        if (root.tagName != "WidgetConfig") return false
        val nodes = root.getElementsByTagName("*")
        return (0 until nodes.length).any { index ->
            val item = nodes.item(index) as Element
            val name = item.getAttribute("name").trim()
            val hidden = item.getAttribute("hidden")
            item.tagName in editTags && name.isNotEmpty() &&
                name != "isDeep" && name != "isDisplayDefaultBg" &&
                !hidden.equals("true", ignoreCase = true) && hidden != "1"
        }
    }

    fun inspect(file: File): RearWallpaperPackageInspection {
        require(file.isFile && file.length() in 1..MaxCompressedBytes) {
            "wallpaper package must be between 1 byte and 32 MB"
        }
        var expandedBytes = 0L
        var entryCount = 0
        var descriptorName: String? = null
        var descriptorBytes: ByteArray? = null
        val normalizedPaths = mutableSetOf<String>()
        val findings = linkedSetOf<TemplateCommandFinding>()
        var hasEditControls = false
        val previews = mutableListOf<String>()
        ZipFile(file).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                entryCount++
                require(entryCount <= MaxEntries) { "too many ZIP entries" }
                val normalized = SecureZipValidation.normalizedPath(
                    entry = entry,
                    unsafePathMessage = "unsafe ZIP path: ${entry.name}",
                    absolutePathMessage = "absolute ZIP path: ${entry.name}",
                )
                val normalizedKey = normalized.lowercase(Locale.ROOT)
                require(normalizedPaths.add(normalizedKey)) { "duplicate ZIP path: ${entry.name}" }
                require(entry.size >= -1L) { "invalid ZIP entry size" }
                if (!entry.isDirectory && normalizedKey.matches(previewName) && entry.size != 0L && entry.size <= MaxPreviewBytes) {
                    previews += entry.name
                }
                val isXml = !entry.isDirectory && normalizedKey.endsWith(".xml")
                val isDescriptor = !entry.isDirectory && normalizedKey in setOf("manifest.xml", "config.xml")
                val read = SecureZipValidation.readEntry(
                    zip = zip,
                    entry = entry,
                    expandedBytes = expandedBytes,
                    maxExpandedBytes = MaxExpandedBytes,
                    expandedLimitMessage = "expanded package exceeds 128 MB",
                    captureLimitBytes = MaxDescriptorBytes.takeIf { isXml },
                    captureLimitMessage = "wallpaper XML exceeds 2 MB",
                )
                expandedBytes = read.expandedBytes
                if (isXml) {
                    val scan = MamlXmlSecurityScanner.inspect(requireNotNull(read.capturedBytes), normalized)
                    scan.securityFindings.mapTo(findings) { TemplateCommandFinding(it.type, it.detail) }
                    if (normalizedKey == "var_config.xml") {
                        hasEditControls = hasVisibleControl(scan.document.documentElement)
                    }
                }
                if (isDescriptor && (descriptorName == null || normalizedKey == "manifest.xml")) {
                    descriptorName = normalizedKey
                    descriptorBytes = read.capturedBytes
                }
            }
        }
        val name = descriptorName ?: error("top-level manifest.xml or config.xml is required")
        val bytes = descriptorBytes ?: error("wallpaper descriptor is empty")
        val root = SecureManifestXml.parse(bytes).documentElement.tagName
        require(root in allowedRoots || name == "config.xml") { "unsupported wallpaper root element: $root" }
        val ordered = previews.sortedBy { !it.contains("preview_rearscreen", ignoreCase = true) }
        val dark = ordered.firstOrNull { it.contains("_dark", ignoreCase = true) }
        val light = ordered.firstOrNull { !it.contains("_dark", ignoreCase = true) }
        return RearWallpaperPackageInspection(
            file.length(), expandedBytes, entryCount, name, root, findings.toList(), hasEditControls, light ?: dark, dark,
        )
    }
}
