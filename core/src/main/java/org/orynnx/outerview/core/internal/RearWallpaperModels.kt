package org.orynnx.outerview.core.internal

data class RearWallpaperRuntimeRecord(
    val resId: String,
    val applyId: String,
    val resLocalPath: String?,
    val metaPath: String?,
    val previewPath: String?,
    val position: Int,
    val displayName: String? = null,
    val editable: Boolean = false,
) {
    val wallpaperId: Int get() = (resId + applyId).hashCode()
}

data class RearWallpaperPackageInspection(
    val compressedBytes: Long,
    val expandedBytes: Long,
    val entryCount: Int,
    val descriptorName: String,
    val rootElement: String?,
    val findings: List<org.orynnx.outerview.core.TemplateCommandFinding> = emptyList(),
    val hasEditControls: Boolean = false,
    val previewEntry: String? = null,
    val darkPreviewEntry: String? = null,
)
