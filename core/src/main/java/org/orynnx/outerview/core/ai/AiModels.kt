package org.orynnx.outerview.core.ai

import org.orynnx.outerview.core.TemplateCommandFinding

data class AiCard(
    val id: String,
    val name: String,
    val resourcePath: String,
    val managed: Boolean,
    val registered: Boolean = true,
    val iconPath: String? = null,
)
data class AiAppSnapshot(val connected: Boolean, val cards: List<AiCard>, val message: String)
data class AiImportPreview(
    val token: String,
    val name: String,
    val warnings: List<String>,
    val findings: List<TemplateCommandFinding> = emptyList(),
    val compressedBytes: Long = 0,
    val icon: ByteArray? = null,
)
data class AiActionResult(val success: Boolean, val message: String, val pending: Boolean = false)

/** Validated bytes, without extracting any caller-controlled path into the filesystem. */
data class AiParsedPackage(
    val name: String,
    val mamlZipBytes: ByteArray,
    val packagedIconBytes: ByteArray?,
    val previewBytes: ByteArray?,
    val warnings: List<String>,
    val findings: List<TemplateCommandFinding> = emptyList(),
) {
    val appIconBytes: ByteArray? get() = packagedIconBytes ?: previewBytes
}
