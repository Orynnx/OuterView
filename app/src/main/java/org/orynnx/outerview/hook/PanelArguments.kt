package org.orynnx.outerview.hook

import org.orynnx.outerview.hook.dex.HostMethodRef

/** Xiaomi ships both argument orders for the two-parameter panel callback. */
internal enum class PanelArguments(val listIndex: Int) {
    LIST_FIRST(0),
    INDEX_FIRST(1);

    fun arguments(widgets: List<Any>, selected: Int): Array<Any> = when (this) {
        LIST_FIRST -> arrayOf(widgets, selected)
        INDEX_FIRST -> arrayOf(selected, widgets)
    }

    companion object {
        fun forMethod(method: HostMethodRef): PanelArguments {
            val args = method.parameterTypes
            val lists = setOf("java.util.List", "java.util.ArrayList")
            require(args.size == 2)
            return when {
                args[0] in lists && args[1] == "int" -> LIST_FIRST
                args[0] == "int" && args[1] in lists -> INDEX_FIRST
                else -> error("不支持的背屏切换参数 $args")
            }
        }
    }
}
