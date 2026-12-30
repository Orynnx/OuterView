package org.orynnx.outerview.core.internal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManagedRearWallpaperRightsPolicyTest {
    private val importedId =
        "outerview_wallpaper_7958104c_3c1c_445c_8970_abcb2527c05b"
    private val importedPath =
        "/data/system/theme_magic/users/0/rearScreen/${importedId}_1798559123456/wallpaper.mrc"

    @Test
    fun `accepts OuterView imported resource id`() {
        assertTrue(ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper(importedId, null))
        assertTrue(ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper(importedId, importedPath))
    }

    @Test
    fun `accepts resolved managed mrc path when local id was lost`() {
        assertTrue(ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper(null, importedPath))
        assertTrue(ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper("", importedPath))
    }

    @Test
    fun `never grants rights to system store or other third party resources`() {
        assertFalse(ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper(null, null))
        assertFalse(ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper("", ""))
        assertFalse(ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper("system", null))
        assertFalse(
            ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper(
                "online_123456",
                "/data/system/theme_magic/users/0/rearScreen/online_123456/wallpaper.mrc",
            ),
        )
        assertFalse(
            ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper(
                "outerview_wallpaper_",
                "/data/system/theme_magic/users/0/rearScreen/other/wallpaper.mrc",
            ),
        )
    }

    @Test
    fun `suppresses synthesized null mra path only for OuterView wallpapers`() {
        val synthesized =
            "/storage/emulated/0/Android/data/com.android.thememanager/files/MIUI/theme/.data/rights/theme/null.mra"
        assertTrue(
            ManagedRearWallpaperRightsPolicy.shouldSuppressRightsReference(importedId, synthesized),
        )
        assertFalse(
            ManagedRearWallpaperRightsPolicy.shouldSuppressRightsReference(importedId, null),
        )
        assertFalse(
            ManagedRearWallpaperRightsPolicy.shouldSuppressRightsReference(importedId, ""),
        )
        assertFalse(
            ManagedRearWallpaperRightsPolicy.shouldSuppressRightsReference(
                "system",
                "/data/system/theme/rights/rearscreen_default.mra",
            ),
        )
    }

    @Test
    fun `rejects lookalike ids and path traversal`() {
        assertFalse(ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper("outerview_wallpaper", null))
        assertFalse(ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper("outerview_wallpaper_../system", null))
        assertFalse(ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper("xouterview_wallpaper_abc", null))
        assertFalse(
            ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper(
                null,
                "/data/system/theme_magic/users/0/rearScreen/outerview_wallpaper_abc/../outerview_wallpaper_abc/wallpaper.mrc",
            ),
        )
        assertFalse(
            ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper(
                null,
                "/data/system/theme_magic/users/0/rearScreen/outerview_wallpaper_abc/wallpaper.mrc.bak",
            ),
        )
        assertFalse(
            ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper(
                null,
                "/data/user/0/com.android.thememanager/rearScreen/outerview_wallpaper_abc/wallpaper.mrc",
            ),
        )
    }
}
