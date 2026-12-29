package org.orynnx.outerview.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.orynnx.outerview.hook.dex.HostMethodRef

class PanelArgumentsTest {
    @Test
    fun bothPanelSignaturesKeepTheSelectedIndexAndWidgetList() {
        val widgets = listOf(Any(), Any())
        for (types in listOf(listOf("int", "java.util.List"), listOf("java.util.ArrayList", "int"))) {
            val order = PanelArguments.forMethod(HostMethodRef("MainPanel", "f", types))
            val args = order.arguments(widgets, 1)
            assertSame(widgets, args[order.listIndex])
            assertEquals(1, args[types.indexOf("int")])
        }
    }

    @Test
    fun anUnrelatedCallbackCannotReceivePanelState() {
        assertThrows(IllegalStateException::class.java) {
            PanelArguments.forMethod(HostMethodRef("MainPanel", "f", listOf("int", "boolean")))
        }
    }
}
