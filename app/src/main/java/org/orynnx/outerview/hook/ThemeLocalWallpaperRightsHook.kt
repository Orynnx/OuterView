package org.orynnx.outerview.hook

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import org.orynnx.outerview.core.internal.ManagedRearWallpaperRightsPolicy

/**
 * Lets locally imported OuterView rear-screen wallpapers pass ThemeManager's
 * online DRM gate.
 *
 * Xiaomi's `OnlineResourceDetailPresenter` asks DrmService.q() for a local
 * rights decision and, when it reports DRM_ERROR_RIGHT_FILE_NOT_EXISTS, calls
 * DrmService.k(...) to download `<productId>.mra` from the theme store. A
 * locally imported package has no productId and no store-signed `.mra`, so
 * that request is `/theme/null.mra` and returns HTTP 400. Apply aborts before
 * the native rear-screen operation can save editConfig or switch wallpaper.
 *
 * Both decisions are intercepted here, only for resource ids/paths owned by
 * OuterView's importer. Every other resource still goes through the untouched
 * Xiaomi DRM implementation. No fake `.mra` is written to disk.
 */
class ThemeLocalWallpaperRightsHook : YukiBaseHooker() {
    companion object {
        private const val TAG = "OuterView-LocalRights"
        private const val THEME_PACKAGE = "com.android.thememanager"
        private const val DRM_SERVICE = "com.android.thememanager.controller.online.DrmService"
        private const val DRM_RESULT = "miui.drm.DrmManager\$DrmResult"
        private const val ITEM_BEAN = "com.rearScreen.bean.RearScreenListItemBean"
    }

    override fun onHook() {
        loadApp(THEME_PACKAGE) {
            runCatching { hookLocalRightsDecision() }
                .onFailure { YLog.warn("[$TAG] local wallpaper rights check hook unavailable", it) }
            runCatching { hookLocalRightsDownload() }
                .onFailure { YLog.warn("[$TAG] local wallpaper rights download hook unavailable", it) }
            runCatching { hookSynthesizedRightsReference() }
                .onFailure { YLog.warn("[$TAG] local wallpaper rights-path hook unavailable", it) }
        }
    }

    /**
     * RearScreenResOperationHelper runs only after the native confirmation and
     * rebuilds its bean from Resource. For an online-less local package the
     * host synthesizes `.../rights/theme/null.mra`, then treats the non-empty
     * path as a paid licence and fails with `right_copy_fail` before switching
     * the wallpaper. OuterView's DB/runtime record has no licence reference, so
     * hide only that synthesized value from the host bean getter. Other beans
     * and other resources keep their original value untouched.
     */
    private fun hookSynthesizedRightsReference() {
        ITEM_BEAN.toClass().resolve().firstMethod {
            name = "getRightPath"
            parameterCount = 0
        }.hook().after {
            val rightsPath = result as? String ?: return@after
            val resourceId = resourceString(instance, "getResId")
            if (!ManagedRearWallpaperRightsPolicy.shouldSuppressRightsReference(resourceId, rightsPath)) return@after
            result = null
            YLog.info("[$TAG] suppressed synthesized store licence path for local wallpaper id=$resourceId path=$rightsPath")
        }
    }

    /**
     * DrmService.q(Resource): the initial check on 「应用」. Returning the
     * framework's DRM_SUCCESS enum lets the native detail page continue to its
     * normal confirmation/apply flow without entering the online download branch.
     */
    private fun hookLocalRightsDecision() {
        DRM_SERVICE.toClass().resolve().firstMethod {
            name = "q"
            parameterCount = 1
        }.hook().before {
            val resource = args.getOrNull(0) ?: return@before
            if (!isManagedRearWallpaper(resource)) return@before
            val loader = instance.javaClass.classLoader ?: javaClass.classLoader
            val success = enumConstant(loader, DRM_RESULT, "DRM_SUCCESS") ?: return@before
            result = success
            YLog.info("[$TAG] accepted local wallpaper rights check id=${resourceString(resource, "getLocalId")}")
        }
    }

    /**
     * DrmService.k(Resource, applyType, productType, hasGetServiceToken) is
     * also reached from other ThemeManager apply paths and retry callbacks.
     * Return the same success object the store flow produces after a successful
     * download; no network request, productId or .mra file is required.
     */
    private fun hookLocalRightsDownload() {
        DRM_SERVICE.toClass().resolve().firstMethod {
            name = "k"
            parameterCount = 4
        }.hook().before {
            val resource = args.getOrNull(0) ?: return@before
            if (!isManagedRearWallpaper(resource)) return@before
            val loader = instance.javaClass.classLoader ?: javaClass.classLoader
            val response = newRightsResponse(loader) ?: return@before
            result = response
            YLog.info(
                "[$TAG] granted local wallpaper without online DRM " +
                    "id=${resourceString(resource, "getLocalId")} applyType=${args.getOrNull(1)} productType=${args.getOrNull(2)}",
            )
        }
    }

    private fun isManagedRearWallpaper(resource: Any): Boolean =
        ManagedRearWallpaperRightsPolicy.isManagedRearWallpaper(
            resourceId = resourceString(resource, "getLocalId"),
            contentPath = resourceString(resource, "getContentPath"),
        )

    private fun resourceString(resource: Any, getter: String): String? =
        runCatching { resource.javaClass.getMethod(getter).invoke(resource) as? String }.getOrNull()

    private fun enumConstant(loader: ClassLoader?, className: String, name: String): Any? {
        val type = runCatching { Class.forName(className, false, loader) }
            .recoverCatching { Class.forName(className) }
            .getOrNull() ?: return null
        return type.enumConstants?.firstOrNull { (it as? Enum<*>)?.name == name }
    }

    private fun newRightsResponse(loader: ClassLoader?): Any? = runCatching {
        val type = (loader ?: ClassLoader.getSystemClassLoader())
            .loadClass("$DRM_SERVICE\$GettingRightsResponse")
        type.getConstructor(Int::class.javaPrimitiveType)
            .newInstance(ManagedRearWallpaperRightsPolicy.GrantedRightsCode)
    }.getOrNull()
}
