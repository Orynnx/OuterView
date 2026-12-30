package org.orynnx.outerview.core.internal

/**
 * Local OuterView rear-screen wallpapers never have an online product id or a
 * Xiaomi-signed `.mra` licence. ThemeManager otherwise asks the online DRM
 * service for `theme/null.mra` and aborts Apply before editConfig is saved.
 *
 * This policy deliberately recognises only resources that OuterView imported.
 * It is consumed by the ThemeManager host hook; it never grants rights to
 * system, store-downloaded or foreign third-party wallpapers.
 */
object ManagedRearWallpaperRightsPolicy {
    /** DrmService's success result (`GettingRightsResponse.n() == 100000`). */
    const val GrantedRightsCode: Int = 100000

    private val managedResourceId = Regex("^${ManagedRearWallpaperPaths.ResourcePrefix}[a-z0-9_]{1,96}$")
    private val managedContentPath = Regex(
        "^/data/system/theme_magic/users/[0-9]+/rearScreen/" +
            "${ManagedRearWallpaperPaths.ResourcePrefix}[a-z0-9_]+/" +
            Regex.escape(ManagedRearWallpaperPaths.PackageFileName) + "$",
    )

    /**
     * [resourceId] is the host Resource's localId. [contentPath] is its
     * resolved wallpaper.mrc path and is a fallback for host versions that
     * rebuild the resource without carrying localId through.
     */
    fun isManagedRearWallpaper(resourceId: String?, contentPath: String?): Boolean =
        resourceId?.let(managedResourceId::matches) == true ||
            contentPath?.replace('\\', '/')?.let(managedContentPath::matches) == true

    /**
     * ThemeManager 11.6.2.2 rebuilds the apply bean from its Resource and
     * invents `<external theme dir>/rights/theme/null.mra` for a local package
     * with no productId. RearScreenResOperationHelper treats any non-empty
     * rightPath as a store licence, tries to copy that non-existent file into
     * /data/system/theme/rights, then aborts with `right_copy_fail` after the
     * user has already confirmed Apply.
     *
     * OuterView's imported records never carry a usable store licence, so the
     * host-facing bean getter suppresses any synthesized reference. Native
     * code then takes its existing no-rights branch (runtimeDirWithAuthWhite).
     */
    fun shouldSuppressRightsReference(resourceId: String?, rightsPath: String?): Boolean =
        !rightsPath.isNullOrBlank() && isManagedRearWallpaper(resourceId, null)
}
