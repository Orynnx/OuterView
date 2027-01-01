package org.orynnx.outerview

import android.content.Context
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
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
import org.orynnx.outerview.core.hostapi.FunCardHostClient
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.nav.core.*
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerGestureNestedScrollConnection
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.pagerGestureOverride
import top.yukonga.miuix.kmp.utils.springAnimateToPage
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.overlay.OverlayDialog

internal enum class Page { HOME, APPS, CARDS, WALLPAPERS }

private enum class Route : NavKey { TABS, ABOUT, UPDATE }

private fun initialPage(action: String?) = when (action) {
    "org.orynnx.outerview.APPS" -> Page.APPS
    "org.orynnx.outerview.CARDS" -> Page.CARDS
    "org.orynnx.outerview.WALLPAPERS" -> Page.WALLPAPERS
    else -> Page.HOME
}

private val routeSaver = listSaver<NavBackStack, String>(
    save = { entries -> entries.map { (it as Route).name } },
    restore = { names ->
        if (Route.ABOUT.name in names) navBackStackOf(Route.TABS, Route.ABOUT)
        else navBackStackOf(Route.TABS)
    },
)

@Composable
internal fun Home(tick: Int, action: String?) {
    // Tabs share one root. Only a detail page changes the navigation stack.
    val routes = rememberSaveable(saver = routeSaver) { navBackStackOf(Route.TABS) }
    val navigator = remember(routes) { NavController(routes) }
    val updates = remember { AppUpdateCheck() }
    fun openAbout() {
        if (routes.last() == Route.TABS) navigator.push(Route.ABOUT)
    }

    LaunchedEffect(Unit) {
        updates.check()
    }
    NavDisplay(
        navController = navigator,
        modifier = Modifier.fillMaxSize(),
        effects = NavDisplayEffects(cornerClipRadius = rememberNavSystemCornerRadius()),
    ) {
        entry<Route>(swipeDismiss = NavSwipeDirection.LeftToRight) { route ->
            when (route) {
                Route.TABS -> MainTabs(
                    tick, action, routes.last() == Route.TABS, updates.release, ::openAbout, { navigator.push(Route.UPDATE) },
                )
                Route.ABOUT, Route.UPDATE -> AboutApp(tick, updates, route == Route.UPDATE) { navigator.push(Route.UPDATE) }
            }
        }
    }
}

@Composable
private fun MainTabs(
    tick: Int,
    action: String?,
    visible: Boolean,
    release: AppUpdateInfo?,
    openAbout: () -> Unit,
    openUpdate: () -> Unit,
) {
    val pager = rememberPagerState(initialPage = initialPage(action).ordinal) { Page.entries.size }
    val scope = rememberCoroutineScope()
    val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    val fling = PagerDefaults.flingBehavior(pager, snapAnimationSpec = PagerNavigationSpringSpec)
    var busy by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var appsStatus by remember(tick, refresh) { mutableStateOf(HostStatus.LOADING) }
    var wallpaperStatus by remember(tick, refresh) { mutableStateOf<HostStatus?>(null) }
    val select: (Page) -> Unit = { page ->
        if (!busy && page.ordinal != pager.targetPage) {
            scope.launch { pager.springAnimateToPage(page.ordinal) }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            BottomBarMiuix(Page.entries[pager.targetPage], select, backdrop, visible)
        },
    ) { insets ->
        var prompt by rememberSaveable { mutableStateOf(true) }
        if (visible && !busy && prompt && release != null) {
            OverlayDialog(show = true, title = "发现新版本", onDismissRequest = { prompt = false }) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("OuterView ${release.version}", style = MiuixTheme.textStyles.title2)
                    if (release.summary.isNotEmpty()) {
                        Text(release.summary, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 4,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton("稍后", { prompt = false }, modifier = Modifier.weight(1f))
                        TextButton("查看更新", {
                            prompt = false
                            openUpdate()
                        }, modifier = Modifier.weight(1f), colors = ButtonDefaults.textButtonColorsPrimary())
                    }
                }
            }
        }
        HorizontalPager(
            state = pager,
            // Keep the four tabs alive so their initial reads run together on launch.
            // Settling on a new tab only changes which page can handle input.
            beyondViewportPageCount = Page.entries.lastIndex,
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)
                .padding(insets).consumeWindowInsets(insets)
                .pagerGestureOverride(pager, fling, enabled = visible && !busy),
            userScrollEnabled = false,
            flingBehavior = fling,
            pageNestedScrollConnection = PagerGestureNestedScrollConnection,
            key = { Page.entries[it].name },
        ) { index ->
            val active = visible && pager.settledPage == index
            val onBusy: (Boolean) -> Unit = { if (active) busy = it }
            when (Page.entries[index]) {
                Page.HOME -> {
                    if (active) SideEffect { busy = false }
                    Dashboard(tick, refresh, appsStatus, wallpaperStatus, { refresh++ }, release?.version, openAbout)
                }
                Page.APPS -> AiAppManagerApp(active, tick, refresh, onBusy) { appsStatus = it }
                Page.CARDS -> FunCardManagerApp(active, tick, onBusy)
                Page.WALLPAPERS -> RearWallpaperManagerApp(
                    active, tick, refresh, wallpaperStatus == HostStatus.READY, onBusy,
                ) { wallpaperStatus = it }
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
    val cards = async {
        try {
            val client = FunCardHostClient()
            val info = try { client.connect(context) } finally { client.disconnect() }
            when {
                !info.connected -> HostStatus.WAITING
                !info.compatible -> HostStatus.ERROR
                !info.hookReady || !info.managerCaptured -> HostStatus.LOADING
                else -> HostStatus.READY
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            HostStatus.ERROR
        }
    }
    val active = runCatching { YukiHookAPI.Status.isXposedModuleActive }.getOrDefault(false)
    val framework = if (active) runCatching { YukiHookAPI.Status.Executor.name }.getOrNull() else null
    fun versionName(pkg: String) = runCatching {
        context.packageManager.getPackageInfo(pkg, 0).versionName
    }.getOrNull()
    ModuleState(active, framework?.takeUnless { it.isBlank() || it.equals("unknown", true) } ?: "Xposed",
        HostStatus.LOADING, cards.await(), HostStatus.LOADING,
        versionName("com.android.thememanager"), versionName("com.xiaomi.subscreencenter"), marketName)
}

@Composable
private fun Dashboard(
    tick: Int, refresh: Int, appsStatus: HostStatus, wallpaperStatus: HostStatus?, onRefresh: () -> Unit,
    latestVersion: String?, openAbout: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    var module by rememberSaveable { mutableStateOf<ModuleState?>(null) }
    val state = module?.copy(apps = appsStatus, wallpaper = wallpaperStatus ?: HostStatus.LOADING)
    var checking by remember { mutableStateOf(true) }
    var details by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(tick, refresh) {
        if (tick == 0) return@LaunchedEffect
        checking = true
        module = readModule(context)
        checking = false
        if (BuildConfig.DEBUG) android.util.Log.d("OuterView-Tabs", "HOME ready")
    }
    HomePagerMiuix(
        state = state,
        checking = checking || appsStatus == HostStatus.LOADING || wallpaperStatus == null,
        onRefresh = onRefresh,
        onStatusClick = { details = true },
        latestVersion = latestVersion,
        openAbout = openAbout,
    ) {
        if (details) {
            OverlayDialog(show = true, title = "模块作用域", onDismissRequest = { details = false }) {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    InfoCard(state, Modifier.fillMaxWidth())
                    if (state?.issue != null) {
                        Text("检查 LSPosed 作用域并重启对应应用。")
                    }
                    TextButton("重新检测", { details = false; onRefresh() }, enabled = !checking, modifier = Modifier.fillMaxWidth(),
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
