// SPDX-License-Identifier: GPL-3.0-or-later
// Adapted from KernelSU Manager's HomeMiuix.kt, NavigationRailMiuix.kt and
// TopAppBarScroll.kt (tiann/KernelSU@747fc27a73651f152578496f953ee0efb6787919).
// Modified by OuterView on 2026-12-29 for Xposed hosts and phone navigation.
package org.orynnx.outerview

import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.PhoneBackupRestore
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.OuterScreenApps
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Processor
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.isDynamicColor
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
internal fun HomePagerMiuix(
    state: ModuleState?,
    checking: Boolean,
    onRefresh: () -> Unit,
    onStatusClick: () -> Unit,
    latestVersion: String?,
    openAbout: () -> Unit,
    overlays: @Composable () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberLayerBackdrop(backgroundColor = colorScheme.surface)
    Scaffold(
        topBar = {
            TopBar(
                scrollBehavior = scrollBehavior,
                backdrop = backdrop,
                checking = checking,
                onRefresh = onRefresh,
            )
        },
        contentWindowInsets = miuixPageHorizontalInsets()
    ) { innerPadding ->
        Box(modifier = Modifier.layerBackdrop(backdrop)) {
            LazyColumn(
                modifier = Modifier
                    .focusRestorer()
                    .fillMaxHeight()
                    .scrollEndHaptic()
                    .overScrollTopAppBar(scrollBehavior)
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .padding(horizontal = 12.dp),
                contentPadding = innerPadding,
                overscrollEffect = null,
            ) {
                item {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.fillMaxWidth().animateContentSize(folmeSpring(0.94f, 0.36f))) {
                            StatusCard(state, onStatusClick)
                        }
                        DeviceInfo(state?.marketName ?: Build.MODEL)
                        SupportLinks(latestVersion, openAbout, Modifier.fillMaxWidth())
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
        overlays()
    }
}

@Composable
private fun TopBar(
    scrollBehavior: ScrollBehavior,
    backdrop: LayerBackdrop?,
    checking: Boolean,
    onRefresh: () -> Unit,
) {
    GlassTopAppBar(
        expandable = false,
        contentModifier = Modifier.miuixPageTopBarInsets(),
        defaultWindowInsetsPadding = false,
        backdrop = backdrop,
        progressiveBlur = true,
        title = stringResource(R.string.app_name),
        actions = {
            GlassIconButton(onClick = onRefresh) {
                RefreshSymbol(checking, "重新检测模块")
            }
        },
        scrollBehavior = scrollBehavior
    )
}

@Composable
private fun StatusCard(state: ModuleState?, onClick: () -> Unit) {
    Column {
        when {
            state != null && (state.active || state.connected) -> {
                val workingText = state.title
                val workingMode = state.framework

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.defaultColors(
                            color = when {
                                isDynamicColor -> colorScheme.secondaryContainerVariant
                                isSystemInDarkTheme() -> Color(0xFF1A3825)
                                else -> Color(0xFFDFFAE4)
                            },
                            contentColor = if (isDynamicColor) colorScheme.onSecondaryContainerVariant else colorScheme.onSurfaceContainer,
                        ),
                        onClick = onClick,
                        showIndication = true,
                        pressFeedbackType = PressFeedbackType.Tilt
                    ) {
                        Box {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .offset(27.dp, 31.dp),
                                contentAlignment = Alignment.BottomEnd
                            ) {
                                Icon(
                                    modifier = Modifier.size(110.dp),
                                    imageVector = Icons.Rounded.CheckCircleOutline,
                                    tint = if (isDynamicColor) {
                                        colorScheme.primary.copy(alpha = 0.8f)
                                    } else {
                                        Color(0xFF36D167)
                                    },
                                    contentDescription = "查看作用域"
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp, 10.dp),
                                contentAlignment = Alignment.BottomStart,
                            ) {
                                Text(
                                    text = workingMode,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp, 14.dp),
                                contentAlignment = Alignment.TopStart,
                            ) {
                                Column {
                                    Text(
                                        text = workingText,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Spacer(Modifier.height(1.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "版本 ${BuildConfig.VERSION_NAME}",
                                            modifier = Modifier.weight(1f, fill = false),
                                            fontSize = 15.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                Card(
                    onClick = onClick,
                    showIndication = true,
                    pressFeedbackType = PressFeedbackType.Tilt
                ) {
                    BasicComponent(
                        title = state?.title ?: "检测中…",
                        summary = if (state == null) "Xposed" else "检查 LSPosed 作用域",
                        startAction = {
                            Icon(
                                Icons.Rounded.ErrorOutline,
                                "查看作用域",
                                modifier = Modifier.padding(end = 16.dp),
                                tint = colorScheme.onSurfaceContainer,
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SupportLinks(
    latestVersion: String?,
    openAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier) {
        ArrowPreference(
            title = "关于与更新",
            endActions = {
                if (latestVersion != null) {
                    Text("新版 $latestVersion", color = colorScheme.primary, style = MiuixTheme.textStyles.body2)
                }
            },
            startAction = {
                Icon(
                    imageVector = MiuixIcons.Symbol.Info.toImageVector(weight = SymbolWeights.Medium),
                    contentDescription = null,
                    modifier = Modifier.padding(end = 6.dp),
                    tint = colorScheme.onBackground,
                )
            },
            onClick = openAbout,
        )
    }
}

@Composable
fun InfoText(
    icon: ImageVector,
    title: String,
    content: String,
    bottomPadding: Dp = 24.dp
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = bottomPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier
                .padding(end = 12.dp)
                .size(24.dp),
            tint = colorScheme.onSurface,
        )
        Column {
            Text(
                text = title,
                fontSize = MiuixTheme.textStyles.headline1.fontSize,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface,
            )
            Text(
                text = content,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                color = colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun DeviceInfo(name: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            InfoText(
                icon = MiuixIcons.Symbol.PhoneBackupRestore.toImageVector(weight = SymbolWeights.Medium),
                title = "设备型号",
                content = name,
            )
            InfoText(
                icon = MiuixIcons.Symbol.Processor.toImageVector(weight = SymbolWeights.Medium),
                title = "系统版本",
                content = Build.VERSION.INCREMENTAL,
                bottomPadding = 0.dp,
            )
        }
    }
}

// Keep one symbol throughout a refresh, including when the result is immediate.
@Composable
internal fun RefreshSymbol(refreshing: Boolean, label: String) {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(refreshing) {
        if (refreshing) {
            while (true) {
                androidx.compose.runtime.withFrameNanos { }
                angle.animateTo(360f, tween(780, easing = LinearEasing))
                angle.snapTo(0f)
            }
        } else if (angle.value > 0f) {
            angle.animateTo(360f, folmeSpring(0.98f, 0.42f))
            angle.snapTo(0f)
        }
    }
    Icon(
        imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
        contentDescription = label,
        modifier = Modifier.graphicsLayer { rotationZ = angle.value },
        tint = colorScheme.onBackground,
    )
}

@Composable
internal fun InfoCard(
    state: ModuleState?,
    modifier: Modifier = Modifier,
) {
    val rear = when {
        state == null -> null
        state.cards == state.wallpaper -> state.cards.label
        else -> "卡片${state.cards.label} · 壁纸${state.wallpaper.label}"
    }
    fun info(version: String?, status: String?) =
        listOfNotNull(version, status ?: "检测中").joinToString(" · ")

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                InfoText(
                    icon = MiuixIcons.Symbol.Theme.toImageVector(weight = SymbolWeights.Medium),
                    title = "主题壁纸",
                    content = info(state?.themeVersion, state?.apps?.label),
                )
                InfoText(
                    icon = MiuixIcons.Symbol.OuterScreenApps.toImageVector(weight = SymbolWeights.Medium),
                    title = "小米背屏中心",
                    content = info(state?.rearVersion, rear),
                    bottomPadding = 0.dp,
                )
            }
        }
    }
}

@Composable
private fun miuixSafeInsets(): WindowInsets {
    val systemBars = WindowInsets.systemBars
    val captionBar = WindowInsets.captionBar
    val displayCutout = WindowInsets.displayCutout
    return remember(systemBars, captionBar, displayCutout) {
        systemBars.union(captionBar).union(displayCutout)
            .union(WindowInsets(top = GlassNavigationRailDefaults.MinTopInset))
    }
}

@Composable
private fun miuixPageHorizontalInsets(): WindowInsets {
    return miuixSafeInsets().only(WindowInsetsSides.Horizontal)
}

@Composable
private fun Modifier.miuixPageTopBarInsets(): Modifier = windowInsetsPadding(miuixPageHorizontalInsets())
    .windowInsetsPadding(miuixSafeInsets().only(WindowInsetsSides.Top))

@Composable
private fun Modifier.overScrollTopAppBar(scrollBehavior: ScrollBehavior): Modifier {
    val state = scrollBehavior.state
    val onOffsetChanged: (Float) -> Unit = remember(state) { { state.overscrollOffset = it } }
    return overScrollVertical(onOffsetChanged = onOffsetChanged)
}
