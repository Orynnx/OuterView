package org.orynnx.outerview.hook

/** 主题的记录是 Kotlin 数据类。按原顺序复制全部字段，保留时间、路径和来源等信息。 */
internal fun copyAiRecordWithName(record: Any, name: String): Any {
    val unsupported = "当前主题的智能应用记录结构不支持改名，未执行写入"
    val type = record.javaClass
    val copy = type.declaredMethods.singleOrNull { it.name == "copy" && it.returnType == type } ?: error(unsupported)
    check(copy.parameterTypes.getOrNull(3) == String::class.java) { unsupported }
    try {
        val getter = type.getMethod("getResName")
        val readers = (1..copy.parameterCount).map { type.getMethod("component$it") }
        val values = readers.map { it.invoke(record) }.toTypedArray()
        check(values[3] == getter.invoke(record)) { unsupported }
        values[3] = name
        val renamed = copy.invoke(record, *values)
        check(renamed != null && renamed !== record && getter.invoke(renamed) == name &&
            readers.indices.all { readers[it].invoke(renamed) == values[it] }) {
            "改名后的智能应用记录校验失败，未执行写入"
        }
        return renamed
    } catch (failure: ReflectiveOperationException) {
        throw IllegalStateException(unsupported, failure)
    }
}
