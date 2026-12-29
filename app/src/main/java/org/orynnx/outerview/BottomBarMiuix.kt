// SPDX-License-Identifier: GPL-3.0-or-later
// Adapted from KernelSU Manager's component/bottombar/BottomBarMiuix.kt
// (tiann/KernelSU@747fc27a73651f152578496f953ee0efb6787919). Modified on 2026-12-29
// for OuterView destinations and the standard MIUIX glass navigation bar.
package org.orynnx.outerview

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Wallpaper
import top.yukonga.miuix.kmp.icon.symbol.Widget
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector

@Composable
internal fun BottomBarMiuix(
    page: Page,
    open: (Page) -> Unit,
    blurBackdrop: LayerBackdrop,
    modifier: Modifier = Modifier,
) {
    val destinations = remember {
        listOf(
            Page.HOME to NavigationItem(label = "首页", icon = MiuixIcons.Symbol.HomeScreen.toImageVector()),
            Page.APPS to NavigationItem(label = "应用", icon = MiuixIcons.Symbol.GridView.toImageVector()),
            Page.CARDS to NavigationItem(label = "卡片", icon = MiuixIcons.Symbol.Widget.toImageVector(weight = SymbolWeights.Max)),
            Page.WALLPAPERS to NavigationItem(label = "壁纸", icon = MiuixIcons.Symbol.Wallpaper.toImageVector()),
        )
    }
    val items = remember { destinations.map { it.second } }
    val guardedModifier = modifier.pointerInput(Unit) {
        detectTapGestures { }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        GlassNavigationBar(
            items = items.map { item ->
                GlassNavigationItem(
                    icon = item.icon,
                    label = item.label,
                )
            },
            selectedIndex = destinations.indexOfFirst { it.first == page },
            onSelect = { open(destinations[it].first) },
            backdrop = blurBackdrop,
            modifier = guardedModifier.padding(horizontal = 24.dp).widthIn(max = 400.dp),
        )
    }
}
