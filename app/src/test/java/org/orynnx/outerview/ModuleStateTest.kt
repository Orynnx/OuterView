package org.orynnx.outerview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.orynnx.outerview.HostStatus.*

class ModuleStateTest {
    private val ready = ModuleState(true, "LSPosed", READY, READY, READY)

    @Test fun healthyCardHasNoWarning() {
        assertEquals("模块已激活", ready.title)
        assertNull(ready.issue)
    }

    @Test fun aPartialConnectionNamesTheAffectedFeature() {
        assertEquals("助手卡片初始化中", ready.copy(cards = LOADING).issue)
        assertEquals("背屏壁纸初始化中", ready.copy(wallpaper = LOADING).issue)
        assertEquals("背屏壁纸未连接", ready.copy(wallpaper = WAITING).issue)
        assertEquals("主题壁纸未连接", ready.copy(apps = WAITING).issue)
    }

    @Test fun identicalRearFailuresShareOneMessage() {
        val state = ready.copy(cards = WAITING, wallpaper = WAITING)
        assertEquals("模块已激活", state.title)
        assertEquals("背屏中心未连接", state.issue)
    }

    @Test fun aHostResponseDoesNotInventAnActivationSignal() {
        val state = ready.copy(active = false, framework = "Xposed")
        assertEquals("模块已连接", state.title)
        assertEquals("模块未连接", state.copy(apps = WAITING, cards = WAITING, wallpaper = WAITING).title)
    }
}
