package org.orynnx.outerview.core.ai

object AiAppName {
    const val MAX_LENGTH = 80
    private val extensions = setOf("mrc", "zip", "mtz")

    fun requireValid(name: String) {
        require(name.length in 1..MAX_LENGTH && name.none(Char::isISOControl)) {
            "名称必须为 1 至 $MAX_LENGTH 个字符"
        }
    }

    fun limit(name: String) = name.take(MAX_LENGTH).dropLastWhile { it.isHighSurrogate() }

    internal fun fromDocument(displayName: String?, uriSegment: String?): String? {
        val name = displayName?.substringAfterLast('/')?.substringAfterLast('\\')
        if (name != null) {
            val stem = if (name.substringAfterLast('.', "").lowercase() in extensions) name.substringBeforeLast('.') else name
            clean(stem)?.let { return it }
        }

        // DocumentsProvider 的末段也可能只是 msf:1234 这样的文档 ID。
        val leaf = uriSegment?.substringAfterLast('/')?.substringAfterLast('\\')?.substringAfterLast(':')
            ?: return null
        if (leaf.substringAfterLast('.', "").lowercase() !in extensions) return null
        return clean(leaf.substringBeforeLast('.'))
    }

    internal fun clean(value: String?): String? {
        val name = value?.filterNot {
            it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' ||
                it == '\u200e' || it == '\u200f' || it == '\u061c'
        }?.trim() ?: return null
        return limit(name).trimEnd().ifBlank { null }
    }
}
