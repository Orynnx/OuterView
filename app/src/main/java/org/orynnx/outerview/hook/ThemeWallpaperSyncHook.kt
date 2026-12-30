package org.orynnx.outerview.hook

import android.app.Application
import android.content.res.Configuration
import android.os.FileObserver
import android.os.Process
import android.system.Os
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.lang.reflect.Method
import java.util.concurrent.Executors

import kotlin.math.roundToInt

/**
 * Mirrors OuterView-owned entries from rearScreen/runtime.json into ThemeManager's
 * Room database (rearScreen.db) so they appear in Xiaomi's rear-screen wallpaper list.
 *
 * Non-OuterView rows are never inserted, modified, or deleted.
 */
class ThemeWallpaperSyncHook : YukiBaseHooker() {
    companion object {
        private const val TAG = "OuterView-WallpaperSync"
        private const val THEME_PACKAGE = "com.android.thememanager"
        private const val MANAGED_PREFIX = "outerview_wallpaper_"
        private const val MAX_RUNTIME_BYTES = 8L * 1024L * 1024L
        private val MANAGED_PREVIEW = Regex(
            "/data/system/theme_magic/users/[0-9]+/rearScreen/outerview_wallpaper_[a-z0-9_]+/wallpaper[.]mrc|" +
                "/data/system/theme/rearScreen(?:White)?/rearscreen_outerview_wallpaper_[a-z0-9_]+_[0-9]+[.]mrc|" +
                "/data/system/theme_magic/users/[0-9]+/rearScreenAiApp_Theme/outerview_ai_[0-9a-f]{32}/rearScreen[.]mrc"
        )
        private val MANAGED_SCREENSHOT = Regex(
            "/data/system/theme_magic/users/[0-9]+/rearScreen/outerview_wallpaper_[a-z0-9_]+/rearScreenScreenshot"
        )
        private val LIST_ACTIVITIES = listOf(
            "com.rearScreen.RearScreenNewListActivity",
            "com.rearScreen.RearScreenListActivity",
            "com.rearScreen.RearScreenSettingActivity",
            "com.rearScreen.RearScreenDetailActivity",
        )
    }

    private val syncExecutor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "OuterView-WallpaperSync")
    }
    @Volatile private var hostLoader: ClassLoader? = null
    private var themeApplication: Application? = null
    private var runtimeObserver: FileObserver? = null

    override fun onHook() {
        loadApp(THEME_PACKAGE) {
            "com.android.thememanager.ThemeApplication".toClass().resolve().firstMethod {
                name = "onCreate"
                parameterCount = 0
            }.hook().after {
                if (Application.getProcessName() != THEME_PACKAGE) return@after
                hostLoader = instance.javaClass.classLoader ?: return@after
                themeApplication = instance as? Application
                startRuntimeObserver()
                scheduleSync("app-start")
            }

            LIST_ACTIVITIES.forEach { activityClass ->
                runCatching {
                    activityClass.toClass().resolve().firstMethod {
                        name = "onResume"
                        parameterCount = 0
                    }.hook().after {
                        if (Application.getProcessName() != THEME_PACKAGE) return@after
                        if (hostLoader == null) hostLoader = instance.javaClass.classLoader
                        scheduleSync(activityClass.substringAfterLast('.'))
                    }
                }.onFailure { YLog.warn("[$TAG] skipped $activityClass", it) }
            }

            // Fix MAML preview scaling inside ThemeManager's detail container:
            // MaMlHostView sets config.viewWidth/viewHeight (e.g. 1042x659) without flags=1,
            // so ScreenElementRoot otherwise scales fixed 904x572 packages to main display width (1220).
            runCatching {
                "com.miui.maml.ScreenElementRoot".toClass().resolve().firstMethod {
                    name = "setupScale"
                    parameterCount = 1
                }.hook().after {
                    val root = instance
                    runCatching { fitPreviewToContainer(root) }
                        .onFailure { YLog.warn("[$TAG] preview scale fix failed", it) }
                }
            }.onFailure { YLog.warn("[$TAG] setupScale hook unavailable", it) }

            // The settings carousel uses a JPEG from the last application. Older
            // snapshots already contain the crop, even when their dimensions are correct.
            runCatching {
                "com.rearScreen.bean.mamlEdit.RearScreenBackgroundBean".toClass().resolve().firstMethod {
                    name = "updateToPhoto"
                    parameterCount = 1
                }.hook().before {
                    val path = args[0] as? String ?: return@before
                    if (!MANAGED_SCREENSHOT.matches(path)) return@before
                    val dir = File(path).parentFile ?: return@before
                    val night = themeApplication?.resources?.configuration?.uiMode
                        ?.and(Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
                    val light = dir.resolve("preview_rearscreen_0.png")
                    val dark = dir.resolve("preview_rearscreen_dark_0.png")
                    val preview = if (night && dark.isFile) dark else light
                    if (preview.isFile && preview.canonicalFile == preview) {
                        args[0] = preview.path
                        YLog.info("[$TAG] using packaged wallpaper preview for settings")
                    }
                }
            }.onFailure { YLog.warn("[$TAG] settings preview hook unavailable", it) }
        }
    }

    private fun startRuntimeObserver() {
        if (runtimeObserver != null) return
        val uidUser = (Process.myUid() / 100000).coerceAtLeast(0)
        val dir = File("/data/system/theme_magic/users/$uidUser/rearScreen")
        if (!dir.isDirectory) return
        val observer = object : FileObserver(dir, MOVED_TO or CLOSE_WRITE) {
            override fun onEvent(event: Int, path: String?) {
                if (path == "runtime.json") {
                    scheduleSync("runtime-changed")
                }
            }
        }
        runCatching {
            observer.startWatching()
            runtimeObserver = observer
            YLog.info("[$TAG] watching ${dir.path}/runtime.json")
        }.onFailure { YLog.warn("[$TAG] failed to watch runtime.json", it) }
    }

    private fun fitPreviewToContainer(root: Any) {
        val type = root.javaClass
        val screenContext = type.getMethod("getContext").invoke(root) ?: return
        val resourceManager = screenContext.javaClass.getField("mResourceManager").get(screenContext) ?: return
        val loader = resourceManager.javaClass.getMethod("getResourceLoader").invoke(resourceManager) ?: return
        val path = loader.javaClass.getMethod("getResourcePath").invoke(loader) as? String ?: return
        if (!MANAGED_PREVIEW.matches(path)) return

        fun field(name: String) = generateSequence<Class<*>>(type) { it.superclass }
            .firstNotNullOf { runCatching { it.getDeclaredField(name) }.getOrNull() }
            .apply { isAccessible = true }

        val config = field("mMamlViewConfig").get(root) ?: return
        val viewWidth = config.javaClass.getField("viewWidth").getInt(config)
        val viewHeight = config.javaClass.getField("viewHeight").getInt(config)
        if (viewWidth <= 0 || viewHeight <= 0) return

        val defaultW = field("mDefaultScreenWidth").getInt(root)
        val targetWField = field("mTargetScreenWidth")
        val currentTargetW = targetWField.getInt(root)
        if (defaultW <= 0) return
        // A preview can be smaller or larger than the host display. Use the
        // container dimensions for either direction, including applied snapshots.

        val rawW = field("mRawWidth").getInt(root)
        val rawH = field("mRawHeight").getInt(root)
        val fitScale = if (rawW > 0 && rawH > 0) {
            minOf(viewWidth.toFloat() / rawW, viewHeight.toFloat() / rawH)
        } else {
            viewWidth.toFloat() / defaultW
        }
        val defaultDensity = field("mDefaultResourceDensity").getInt(root)
        val targetDensity = (defaultDensity * fitScale).roundToInt().coerceAtLeast(1)

        targetWField.setInt(root, viewWidth)
        field("mTargetScreenHeight").setInt(root, viewHeight)
        field("mScale").setFloat(root, fitScale)
        field("mTargetDensity").setInt(root, targetDensity)
        resourceManager.javaClass.getMethod("setTargetDensity", Int::class.javaPrimitiveType)
            .invoke(resourceManager, targetDensity)

        field("mWidth").setFloat(root, (rawW * fitScale).roundToInt().toFloat())
        field("mHeight").setFloat(root, (rawH * fitScale).roundToInt().toFloat())
        YLog.info("[$TAG] scaled preview ${viewWidth}x${viewHeight} (was $currentTargetW) defaultW=$defaultW scale=$fitScale snapshot=${path.startsWith("/data/system/theme/")}")
    }

    private fun scheduleSync(reason: String) {
        val loader = hostLoader ?: return
        syncExecutor.execute {
            runCatching { sync(loader, reason) }
                .onFailure { YLog.error("[$TAG] sync failed ($reason)", it) }
        }
    }

    private fun sync(loader: ClassLoader, reason: String) {
        val uidUser = (Process.myUid() / 100000).coerceAtLeast(0)
        val runtimeFile = File("/data/system/theme_magic/users/$uidUser/rearScreen/runtime.json")
        if (!runtimeFile.isFile || !runtimeFile.canRead() || runtimeFile.length() !in 1..MAX_RUNTIME_BYTES) {
            return
        }

        // Parse JSON ourselves rather than calling RearScreenRuntimeRepository.getAll(),
        // because Xiaomi's implementation deletes runtime.json on any deserialization error.
        val raw = runCatching { runtimeFile.readText(Charsets.UTF_8) }.getOrNull() ?: return
        val array = runCatching { JSONArray(raw.removePrefix("\uFEFF")) }.getOrNull() ?: return

        val beanClass = loader.loadClass("com.rearScreen.bean.RearScreenListItemBean")
        val gsonClass = loader.loadClass("com.google.gson.Gson")
        val gson = gsonClass.getDeclaredConstructor().newInstance()
        val fromJson = gsonClass.getMethod("fromJson", String::class.java, Class::class.java)

        val desired = linkedMapOf<Pair<String, String>, Pair<JSONObject, Any>>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val resId = item.optString("resId")
            val applyId = item.optString("applyId")
            if (!resId.startsWith(MANAGED_PREFIX) || applyId.isBlank()) continue
            val localPath = item.optString("resLocalPath").ifBlank { item.optString("resSnapshotPath") }
            if (localPath.isBlank() || !File(localPath).isFile) continue
            val localDir = File(localPath).parentFile
            // Ensure ThemeManager's detail view can resolve built-in preview filenames
            // under MIUI/theme/.data/preview/theme/<resId>/.
            mirrorPreviews(uidUser, resId, localDir)
            // Keep mamlEditConfigPath wired and readable across system_theme <-> subscreencenter UIDs.
            if (item.optBoolean("editable", false) && localDir != null) {
                val editConfig = File(localDir, "editConfig")
                if (item.optString("mamlEditConfigPath").isBlank()) {
                    item.put("mamlEditConfigPath", editConfig.path)
                }
                if (editConfig.isFile) {
                    runCatching { Os.chmod(editConfig.path, 438) } // 0666
                }
            }
            // Treat locally imported packages as already downloaded.
            item.put("isDownload", true)
            // Ensure embedded onlineInfo is populated in the shape Room/Gson expects.
            if (!item.has("onlineInfo") || item.isNull("onlineInfo")) {
                item.put(
                    "onlineInfo",
                    JSONObject()
                        .put("isOnlineResource", item.optBoolean("isOnlineResource", false))
                        .put("onlineId", item.optString("onlineId", "")),
                )
            }
            val bean = fromJson.invoke(gson, item.toString(), beanClass) ?: continue
            desired[resId to applyId] = item to bean
        }

        val repoClass = loader.loadClass("com.rearScreen.repository.RearScreenDBRepository")
        val repo = repoClass.getDeclaredConstructor().newInstance()
        val getAll = uniqueMethod(repoClass) {
            it.parameterCount == 0 && List::class.java.isAssignableFrom(it.returnType)
        }
        val upsertAll = uniqueMethod(repoClass) {
            it.parameterCount == 1 &&
                List::class.java.isAssignableFrom(it.parameterTypes[0]) &&
                List::class.java.isAssignableFrom(it.returnType)
        }
        val deleteAndUpdate = uniqueMethod(repoClass) {
            it.parameterCount == 2 &&
                List::class.java.isAssignableFrom(it.parameterTypes[0]) &&
                List::class.java.isAssignableFrom(it.parameterTypes[1]) &&
                it.returnType == Boolean::class.javaPrimitiveType
        }

        val existingRows = (getAll.invoke(repo) as? List<*>)?.filterNotNull().orEmpty()
        val existingManaged = linkedMapOf<Pair<String, String>, Any>()
        for (row in existingRows) {
            val resId = callString(row, "getResId") ?: continue
            val applyId = callString(row, "getApplyId") ?: continue
            if (resId.startsWith(MANAGED_PREFIX)) {
                existingManaged[resId to applyId] = row
            }
        }

        val toDelete = existingManaged.filterKeys { it !in desired }.values.toList()
        val toUpsert = desired.entries.mapNotNull { (key, pair) ->
            val current = existingManaged[key] ?: return@mapNotNull pair.second
            if (differs(current, pair.first)) pair.second else null
        }

        if (toDelete.isNotEmpty()) {
            toDelete.forEach { row ->
                callString(row, "getResId")?.takeIf { it.startsWith(MANAGED_PREFIX) }?.let { removeMirroredPreviews(uidUser, it) }
            }
        }
        if (toDelete.isEmpty() && toUpsert.isEmpty()) return

        if (toDelete.isNotEmpty()) {
            deleteAndUpdate.invoke(repo, toDelete, emptyList<Any>())
        }
        if (toUpsert.isNotEmpty()) {
            upsertAll.invoke(repo, toUpsert)
        }
        YLog.info("[$TAG] synced rearScreen.db ($reason) upserted=${toUpsert.size} deleted=${toDelete.size}")
    }

    private fun differs(existing: Any, desired: JSONObject): Boolean {
        val currentName = callString(existing, "getResName").orEmpty()
        val currentPreview = callString(existing, "getResPreviewPath").orEmpty()
        val currentSnapshotPreview = callString(existing, "getSnapshotPreviewPath").orEmpty()
        val currentLocal = callString(existing, "getResLocalPath").orEmpty()
        val currentMeta = callString(existing, "getMetaPath").orEmpty()
        val currentEditConfig = callString(existing, "getMamlEditConfigPath").orEmpty()
        val currentEditable = callBoolean(existing, "isEditable", "getEditable")
        val currentDownload = callBoolean(existing, "isDownload", "getDownload")
        val currentPosition = callInt(existing, "getPosition")
        return currentName != desired.optString("resName") ||
            currentPreview != desired.optString("resPreviewPath") ||
            currentSnapshotPreview != desired.optString("snapshotPreviewPath") ||
            currentLocal != desired.optString("resLocalPath") ||
            currentMeta != desired.optString("metaPath") ||
            currentEditConfig != desired.optString("mamlEditConfigPath") ||
            currentEditable != desired.optBoolean("editable", false) ||
            currentDownload != desired.optBoolean("isDownload", false) ||
            currentPosition != desired.optInt("position", -1)
    }

    private fun previewThemeDir(uidUser: Int, resId: String): File =
        File("/storage/emulated/$uidUser/Android/data/$THEME_PACKAGE/files/MIUI/theme/.data/preview/theme/$resId")

    private fun mirrorPreviews(uidUser: Int, resId: String, sourceDir: File?) {
        if (sourceDir == null || !sourceDir.isDirectory) return
        val targetDir = previewThemeDir(uidUser, resId)
        val previews = sourceDir.listFiles { file ->
            file.isFile && file.name.startsWith("preview_rearscreen_") &&
                (file.name.endsWith(".png", true) || file.name.endsWith(".jpg", true))
        }.orEmpty()
        if (previews.isEmpty()) return
        runCatching {
            if (!targetDir.isDirectory) targetDir.mkdirs()
            previews.forEach { src ->
                val dst = File(targetDir, src.name)
                if (!dst.isFile || dst.length() != src.length()) {
                    src.copyTo(dst, overwrite = true)
                }
            }
        }.onFailure { YLog.warn("[$TAG] preview mirror failed for $resId", it) }
    }

    private fun removeMirroredPreviews(uidUser: Int, resId: String) {
        val targetDir = previewThemeDir(uidUser, resId)
        if (targetDir.isDirectory) {
            runCatching { targetDir.deleteRecursively() }
        }
    }

    private fun uniqueMethod(type: Class<*>, predicate: (Method) -> Boolean): Method =
        type.declaredMethods.filter { !it.isSynthetic && predicate(it) }.singleOrNull()
            ?: error("unsupported ${type.simpleName} signature")

    private fun callString(target: Any, name: String): String? =
        runCatching { target.javaClass.getMethod(name).invoke(target) as? String }.getOrNull()

    private fun callBoolean(target: Any, vararg names: String): Boolean =
        names.firstNotNullOfOrNull { name ->
            runCatching { target.javaClass.getMethod(name).invoke(target) as? Boolean }.getOrNull()
        } ?: false

    private fun callInt(target: Any, name: String): Int =
        runCatching { target.javaClass.getMethod(name).invoke(target) as? Int }.getOrNull() ?: -1
}
