package org.orynnx.outerview.hook

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.os.FileObserver
import android.util.AtomicFile
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.text.buildSpannedString
import androidx.core.text.scale
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.concurrent.Executors
import java.util.zip.ZipFile

private const val THEME = "com.android.thememanager"
private const val REAR = "com.xiaomi.subscreencenter"
private const val MAML_VIEW = "com.miui.maml.component.MamlView"
private const val EDIT = "com.miui.maml.widget.edit."
private const val TAG = "OuterView-Edit"
private const val SAVE_FILE = "editConfig"
private const val LIMIT = 256 * 1024

/** Reuse the two hosts' MAML implementations. No Xiaomi classes are linked into the module. */
class NativeCardEditorHook : YukiBaseHooker() {
    override fun onHook() {
        for (host in listOf(THEME, REAR)) loadApp(host) {
            runCatching {
                MAML_VIEW.toClass().resolve().firstMethod {
                    name = "initMamlview"
                    parameterCount = 2
                }.hook().after {
                    val view = instance as? View ?: return@after
                    val root = args[1] ?: return@after
                    if (host == THEME && view.javaClass.name != "com.rearScreen.aiapp.widget.RearScreenAiAppMamlView") {
                        return@after
                    }
                    runCatching {
                        val context = root.javaClass.getMethod("getContext").invoke(root)
                        val resources = context.javaClass.getField("mResourceManager").get(context)
                        val loader = resources.javaClass.getMethod("getResourceLoader").invoke(resources)
                        val path = loader.javaClass.getMethod("getResourcePath").invoke(loader) as? String
                        if (path != null && importedCard.matches(path)) {
                            CardEditor(File(path), view.javaClass.classLoader!!).bind(view, root, host == THEME)
                        }
                    }.onFailure { YLog.error("[$TAG] cannot identify MAML resource", it) }
                }
            }.onFailure { YLog.error("[$TAG] MAML view unavailable", it) }
        }
    }

    private val importedCard = Regex(
        "/data/system/theme_magic/users/[0-9]+/rearScreenAiApp_Theme/outerview_ai_[0-9a-f]{32}/rearScreen[.]mrc"
    )
}

private val editorIO = Executors.newSingleThreadExecutor { Thread(it, "OuterView-Edit") }

private class CardEditor(private val archive: File, private val loader: ClassLoader) {
    private val configFile = File(archive.parentFile, SAVE_FILE)
    private val viewType by lazy { loader.loadClass(MAML_VIEW) }
    private val oneType by lazy { loader.loadClass(EDIT + "OneConfig") }
    private val saveType by lazy { loader.loadClass(EDIT + "WidgetEditSave") }
    private val rootField by lazy { viewType.getDeclaredField("mRoot").apply { isAccessible = true } }

    // Store only scalar settings declared by this particular card. Leave image pickers,
    // intents and the host's other rich editor flows to their respective activities.
    private val maps = mapOf(
        "OnOffConfig" to "OnOffConfig", "EditTextConfig" to "TextConfig",
        "SeekBarConfig" to "SeekBarSaveConfig", "TextSizeConfig" to "TextSizeConfig",
        "ColorConfig" to "ColorConfig", "AlignStyleConfig" to "AlignStyleConfig",
        "DropDownConfig" to "DropDownSaveConfig", "TextPreference" to "TextPreference"
    )

    private fun name(field: Any) = field.javaClass.getMethod("getName").invoke(field) as String

    private fun parse(): List<Any> {
        if (!archive.isFile || archive.canonicalFile != archive) return emptyList()
        return ZipFile(archive).use { zip ->
            val entry = zip.getEntry("var_config.xml") ?: return emptyList()
            if (entry.size !in 1..LIMIT.toLong()) return emptyList()
            val parser = loader.loadClass(EDIT + "ParseEditMamlConfig").getMethod("parseVarXml", InputStream::class.java)
            val fields = zip.getInputStream(entry).use { parser.invoke(null, it) as List<*> }
            fields.filterNotNull().filter {
                it.javaClass.simpleName in maps && name(it) !in setOf("isDeep", "isDisplayDefaultBg", "")
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun values(one: Any, property: String) =
        oneType.getMethod("get$property").invoke(one) as? MutableMap<String, Any>

    private fun restore(fields: List<Any>): Any {
        val one = saveType.getMethod("BaseConfigToOneConfig", List::class.java).invoke(null, fields)!!
        if (!configFile.isFile || configFile.length() > LIMIT || configFile.canonicalFile != configFile) return one
        val saved = runCatching { JSONObject(configFile.readText()) }.getOrNull() ?: return one
        for (field in fields) {
            val key = name(field)
            val property = maps.getValue(field.javaClass.simpleName)
            val value = saved.optJSONObject(property.replaceFirstChar { it.lowercase() })?.opt(key) ?: continue
            val compatible = when (property) {
                "OnOffConfig" -> value is Boolean
                "SeekBarSaveConfig", "TextSizeConfig", "AlignStyleConfig" -> value is Int
                else -> value is String
            }
            if (compatible) values(one, property)?.put(key, value)
        }
        return one
    }

    private fun snapshot(fields: List<Any>, one: Any): ByteArray {
        val saved = JSONObject()
        for (field in fields) {
            val key = name(field)
            val property = maps.getValue(field.javaClass.simpleName)
            val value = values(one, property)?.get(key) ?: continue
            val group = property.replaceFirstChar { it.lowercase() }
            val section = saved.optJSONObject(group) ?: JSONObject().also { saved.put(group, it) }
            section.put(key, value)
        }
        check(saved.length() > 0)
        return saved.toString().toByteArray().also { check(it.size <= LIMIT) }
    }

    private fun save(data: ByteArray) {
        check(archive.isFile && archive.canonicalFile == archive && configFile.canonicalFile == configFile)
        val file = AtomicFile(configFile)
        val stream = file.startWrite()
        try {
            stream.write(data)
            file.finishWrite(stream)
        } catch (error: Throwable) {
            file.failWrite(stream)
            throw error
        }
        check(configFile.setReadable(true, false) && configFile.readBytes().contentEquals(data))
    }

    fun bind(view: View, root: Any, theme: Boolean) {
        editorIO.execute {
            runCatching {
                val fields = parse()
                if (fields.isEmpty()) return@execute
                val one = restore(fields)
                view.post {
                    runCatching {
                        if (rootField.get(view) !== root) return@post
                        applyConfig(view, one)
                        if (theme) populate(view, fields, one) else observe(view, root, fields)
                    }.onFailure { YLog.error("[$TAG] cannot bind native editor", it) }
                }
            }.onFailure { YLog.error("[$TAG] cannot load card settings", it) }
        }
    }

    private fun applyConfig(view: View, one: Any) {
        // Rear center reapplies this field on every resume, two frames after setConfig.
        view.javaClass.declaredFields.singleOrNull { it.type == oneType && !Modifier.isStatic(it.modifiers) }
            ?.apply { isAccessible = true }?.set(view, one)
        saveType.getMethod("restoreMamlView", oneType, viewType).invoke(null, one, view)
        viewType.getMethod("requestUpdate").invoke(view)
        YLog.info("[$TAG] applied MAML settings in ${view.context.packageName}")
    }

    private fun observe(view: View, root: Any, fields: List<Any>) {
        val target = WeakReference(view)
        val original = WeakReference(root)
        var watching = false
        val observer = object : FileObserver(archive.parentFile!!, MOVED_TO or CLOSE_WRITE) {
            override fun onEvent(event: Int, path: String?) {
                if (path != SAVE_FILE) return
                val current = target.get() ?: run {
                    stopWatching()
                    watching = false
                    return
                }
                editorIO.execute {
                    runCatching { restore(fields) }.onSuccess { one ->
                        current.post {
                            runCatching {
                                if (current.isAttachedToWindow && rootField.get(current) === original.get()) {
                                    applyConfig(current, one)
                                }
                            }.onFailure { YLog.error("[$TAG] cannot update mounted card", it) }
                        }
                    }
                }
            }
        }
        fun setWatching(active: Boolean) {
            if (active && !watching) {
                observer.startWatching()
                watching = true
            } else if (!active && watching) {
                observer.stopWatching()
                watching = false
            }
        }
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = setWatching(true)
            override fun onViewDetachedFromWindow(v: View) = setWatching(false)
        })
        setWatching(view.isAttachedToWindow)
    }

    private fun populate(view: View, fields: List<Any>, one: Any) {
        val activity = generateSequence<Context>(view.context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull() ?: return
        if (activity.javaClass.name != "com.rearScreen.aiapp.activity.RearScreenAiAppDetailActivity") return
        val id = archive.parentFile!!.name
        if (activity.intent.getStringExtra("extra_resource_id")?.let { it != id } == true) return
        fun find(name: String, parent: View = view.rootView): View? =
            parent.findViewById(view.resources.getIdentifier(name, "id", THEME))
        if (find("maml_preview") !== view) return
        val container = find("content_container") as? ViewGroup ?: return
        val button = find("btn_re_edit") as? TextView ?: return
        if (container.findViewWithTag<View>(TAG) != null) return
        val group = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; tag = TAG }
        val sliders = fields.filter { it.javaClass.simpleName == "SeekBarConfig" }
        val saved = values(one, "SeekBarSaveConfig")
        // The host uses the field default whenever the saved progress is zero.
        for (slider in sliders) {
            if (saved?.get(name(slider)) == 0) {
                slider.javaClass.getMethod("setDef", Int::class.javaPrimitiveType).invoke(slider, 0)
            }
        }
        val cacheType = loader.loadClass("com.rearScreen.maml.MAMLCacheHelper")
        val cache = cacheType.getConstructor().newInstance()
        val current = cacheType.declaredFields.single { it.type == oneType && !Modifier.isStatic(it.modifiers) }
            .apply { isAccessible = true }
        current.set(cache, one)
        val bean = loader.loadClass("com.rearScreen.bean.mamlEdit.MamlEditFillBean")
            .constructors.single { it.parameterCount == 8 }
            .newInstance(id, archive.path, true, null, null, "rearscreen", false, false)
        val model = loader.loadClass("com.rearScreen.viewModel.RearMAMLEditModel")
            .getConstructor(Application::class.java).newInstance(activity.application)
        val helper = loader.loadClass("com.rearScreen.maml.MAMLHelper").fields.single {
            Modifier.isStatic(it.modifiers) && it.type.simpleName == "Companion"
        }.get(null)!!
        val inflate = helper.javaClass.declaredMethods.single {
            it.parameterCount == 8 && it.parameterTypes[1] == ViewGroup::class.java && it.parameterTypes[4] == cacheType
        }
        val clear = helper.javaClass.declaredMethods.single {
            it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(Int::class.javaPrimitiveType))
        }
        fun release() { runCatching { clear.invoke(helper, view.hashCode()) } }
        try {
            inflate.invoke(helper, fields, group, view, "rearscreen", cache, bean, model, find("scroll_view"))
            if (group.childCount == 0) return release()
        } catch (error: Throwable) {
            release()
            throw error
        }
        group.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) = release()
        })
        find("ai_app_author_root")?.let { author ->
            if ((find("tv_author_name", author) as? TextView)?.text.isNullOrBlank()) {
                find("author_container", author)?.visibility = View.GONE
                find("divider", author)?.visibility = View.GONE
            }
        }
        for (slider in sliders) {
            val row = group.findViewWithTag<View>(name(slider)) ?: continue
            val title = find("tv_title", row) as? TextView ?: continue
            title.isSingleLine = false
            title.setPaddingRelative(title.paddingStart, title.paddingTop, title.paddingStart, 0)
            val label = title.text.toString()
            val hint = label.indexOf(" (")
            if (hint > 0 && label.endsWith(')')) {
                title.text = buildSpannedString {
                    append(label, 0, hint).append('\n')
                    scale(0.82f) { append(label, hint + 2, label.lastIndex) }
                }
            }
        }
        find("intro_view")?.let {
            it.visibility = View.GONE
            group.layoutParams = it.layoutParams
        }
        container.addView(group)
        button.text = "保存配置"
        button.setOnClickListener {
            button.isEnabled = false
            val data = runCatching { snapshot(fields, current.get(cache)!!) }
            editorIO.execute {
                val result = runCatching { save(data.getOrThrow()) }
                result.onFailure { YLog.error("[$TAG] save failed", it) }
                button.post {
                    button.isEnabled = true
                    if (!activity.isDestroyed) {
                        Toast.makeText(activity, if (result.isSuccess) "配置已保存" else "配置保存失败", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        YLog.info("[$TAG] native editor mounted, fields=${fields.size}")
    }
}
