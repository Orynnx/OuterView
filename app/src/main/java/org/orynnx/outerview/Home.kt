package org.orynnx.outerview

import android.content.Context
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.highcapable.yukihookapi.YukiHookAPI
import kotlinx.coroutines.*
import org.orynnx.outerview.classic.FunCardManagerApp
import org.orynnx.outerview.classic.RearWallpaperManagerApp
import org.orynnx.outerview.core.ai.AiAppManager
import org.orynnx.outerview.core.hostapi.FunCardHostClient
import org.orynnx.outerview.core.wallpaperapi.RearWallpaperHostClient
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.nav.core.*
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.overlay.OverlayDialog

internal enum class Page : NavKey { HOME, APPS, CARDS, WALLPAPERS, ABOUT }

internal fun initialPages(action: String?): List<Page> = when (action) {
    "org.orynnx.outerview.APPS" -> listOf(Page.HOME, Page.APPS)
    "org.orynnx.outerview.CARDS" -> listOf(Page.HOME, Page.CARDS)
    "org.orynnx.outerview.WALLPAPERS" -> listOf(Page.HOME, Page.WALLPAPERS)
    else -> listOf(Page.HOME)
}

// MIUIX requires a unique key per live entry. Re-selecting a tab returns to
// that entry, including its scroll position, without duplicating the route.
internal fun NavController.openPage(page: Page) {
    if (page in backStack) popUntil { it == page } else push(page)
}

private val PageStackSaver = listSaver<NavBackStack, String>(
    save = { entries -> entries.map { (it as Page).name } },
    restore = { names -> navBackStackOf(*names.map(Page::valueOf).toTypedArray()) },
)

@Composable
internal fun Home(tick: Int, action: String?) {
    val pages = rememberSaveable(saver = PageStackSaver) { navBackStackOf(*initialPages(action).toTypedArray()) }
    val navigator = remember(pages) { NavController(pages) }
    val current = pages.last() as Page
    val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    val open: (Page) -> Unit = remember(navigator) { navigator::openPage }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AnimatedVisibility(
                visible = current != Page.ABOUT,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                BottomBarMiuix(current, open, backdrop)
            }
        },
    ) { insets ->
        // Keep the bar stationary while NavDisplay drives both the old and the
        // incoming entry, including the part of a back swipe before commit.
        NavDisplay(
            navController = navigator,
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop),
            effects = NavDisplayEffects(cornerClipRadius = rememberNavSystemCornerRadius()),
        ) {
            entry<Page>(swipeDismiss = NavSwipeDirection.LeftToRight) { page ->
                val barPadding = if (page == Page.ABOUT) PaddingValues(0.dp) else insets
                Box(Modifier.fillMaxSize().padding(barPadding).consumeWindowInsets(barPadding)) {
                    when (page) {
                        Page.HOME -> Dashboard(tick, open)
                        Page.APPS -> AiAppManagerApp(tick, onBack = { navigator.pop() })
                        Page.CARDS -> FunCardManagerApp(page == current, tick)
                        Page.WALLPAPERS -> RearWallpaperManagerApp(page == current, tick)
                        Page.ABOUT -> AboutApp(tick)
                    }
                }
            }
        }
    }
}

internal enum class HostStatus(val label: String) {
    WAITING("未连接"), LOADING("初始化中"), READY("已连接"), ERROR("检测失败")
}

internal data class ModuleState(
    val active: Boolean,
    val framework: String,
    val apps: HostStatus,
    val cards: HostStatus,
    val wallpaper: HostStatus,
    val themeVersion: String? = null,
    val rearVersion: String? = null,
    val marketName: String? = null,
) : java.io.Serializable {
    // 框架激活与各宿主是否就绪是两件事，宿主未响应时不能断言模块未启用。
    val connected: Boolean get() =
        apps == HostStatus.READY || cards == HostStatus.READY || wallpaper == HostStatus.READY

    val title: String get() = when {
        active -> "模块已激活"
        connected -> "模块已连接"
        else -> "模块未连接"
    }

    val issue: String? get() {
        // 卡片、壁纸共用背屏中心，只有一个接口异常时直接指出对应功能。
        val rear = when {
            cards == wallpaper -> "背屏中心${cards.label}"
            cards == HostStatus.READY -> "背屏壁纸${wallpaper.label}"
            wallpaper == HostStatus.READY -> "助手卡片${cards.label}"
            else -> "背屏中心未就绪"
        }
        return when {
            cards == HostStatus.READY && wallpaper == HostStatus.READY ->
                if (apps == HostStatus.READY) null else "主题壁纸${apps.label}"
            apps == HostStatus.READY -> rear
            apps == cards && cards == wallpaper ->
                "主题壁纸、背屏中心均${apps.label}"
            else -> "主题壁纸${apps.label} · $rear"
        }
    }
}

private suspend fun probe(test: suspend () -> HostStatus): HostStatus {
    return try {
        test()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        HostStatus.ERROR
    }
}

private val marketName by lazy {
    runCatching {
        Class.forName("miui.os.Build").getField("MARKET_NAME").get(null) as? String
    }.getOrNull()?.takeIf(String::isNotBlank) ?: runCatching {
        val process = ProcessBuilder("/system/bin/getprop", "ro.product.marketname").start()
        process.inputStream.bufferedReader().use { it.readLine()?.trim() }
            ?.takeIf { process.waitFor() == 0 && it.isNotBlank() }
    }.getOrNull()
}

private suspend fun readModule(context: Context) = withContext(Dispatchers.IO) {
    val apps = async {
        probe {
            if (AiAppManager.create(context).isHostReady()) HostStatus.READY else HostStatus.WAITING
        }
    }
    val cards = async {
        probe {
            val client = FunCardHostClient()
            val info = try { client.connect(context) } finally { client.disconnect() }
            when {
                !info.connected -> HostStatus.WAITING
                !info.compatible -> HostStatus.ERROR
                !info.hookReady || !info.managerCaptured -> HostStatus.LOADING
                else -> HostStatus.READY
            }
        }
    }
    val wallpaper = async {
        probe {
            if (RearWallpaperHostClient().connect(context)) HostStatus.READY else HostStatus.WAITING
        }
    }
    val active = runCatching { YukiHookAPI.Status.isXposedModuleActive }.getOrDefault(false)
    val framework = if (active) runCatching { YukiHookAPI.Status.Executor.name }.getOrNull() else null
    fun versionName(pkg: String) = runCatching {
        context.packageManager.getPackageInfo(pkg, 0).versionName
    }.getOrNull()
    ModuleState(active, framework?.takeUnless { it.isBlank() || it.equals("unknown", true) } ?: "Xposed",
        apps.await(), cards.await(), wallpaper.await(),
        versionName("com.android.thememanager"), versionName("com.xiaomi.subscreencenter"), marketName)
}

@Composable
private fun Dashboard(tick: Int, open: (Page) -> Unit) {
    val context = LocalContext.current.applicationContext
    var refresh by remember { mutableIntStateOf(0) }
    var state by rememberSaveable { mutableStateOf<ModuleState?>(null) }
    var checking by remember { mutableStateOf(true) }
    var details by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(tick, refresh) {
        checking = true
        state = readModule(context)
        checking = false
    }
    HomePagerMiuix(
        state = state,
        checking = checking,
        onRefresh = { if (!checking) refresh++ },
        onStatusClick = { details = true },
        open = open,
    ) {
        if (details) {
            OverlayDialog(show = true, title = "模块作用域", onDismissRequest = { details = false }) {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    InfoCard(state, Modifier.fillMaxWidth())
                    if (state?.issue != null) {
                        Text("检查 LSPosed 作用域并重启对应应用。")
                    }
                    TextButton("重新检测", { details = false; refresh++ }, enabled = !checking, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColorsPrimary())
                }
            }
        }
    }
}

@Composable
internal fun BackButton() {
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    IconButton(onClick = { dispatcher?.onBackPressed() }, modifier = Modifier.size(48.dp)) {
        Icon(MiuixIcons.Symbol.Back.toImageVector(), contentDescription = "返回")
    }
}
