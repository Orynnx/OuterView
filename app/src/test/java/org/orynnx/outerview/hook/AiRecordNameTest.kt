package org.orynnx.outerview.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRecordNameTest {
    data class Record(
        val productId: String,
        val resLocalPath: String,
        val metaPath: String?,
        val resName: String,
        val applyTime: Long,
        val position: Int,
        val isGame: Boolean,
        val source: String,
    )

    @Test fun changesOnlyTheNameAndLeavesTheOriginalIntact() {
        val original = Record("id", "/app/rearScreen.mrc", null, "智能应用", 1770000000000L, 2, true, "generated")
        val renamed = copyAiRecordWithName(original, "星眠 3D")
        assertNotSame(original, renamed)
        assertEquals(original.copy(resName = "星眠 3D"), renamed)
        assertEquals("智能应用", original.resName)
    }

    data class Reordered(val id: String, val path: String, val resName: String, val description: String)

    @Test fun rejectsAMovedNameEvenIfAnotherFieldHasTheSameText() {
        val record = Reordered("id", "path", "智能应用", "智能应用")
        val error = assertThrows(IllegalStateException::class.java) { copyAiRecordWithName(record, "星眠") }
        assertTrue(error.message.orEmpty().contains("校验失败"))
    }

    @Test fun rejectsAnUnsupportedRecordWithAnExplanation() {
        val error = assertThrows(IllegalStateException::class.java) { copyAiRecordWithName(Any(), "星眠") }
        assertTrue(error.message.orEmpty().contains("不支持改名"))
    }

    class BrokenCopy(val id: String, val path: String, val time: Long, val resName: String) {
        fun component1() = id
        fun component2() = path
        fun component3() = time
        fun component4() = resName
        fun copy(id: String, path: String, time: Long, name: String) = BrokenCopy(id, path, time + 1, name)
    }

    @Test fun rejectsACopyThatChangesAnotherField() {
        val record = BrokenCopy("id", "path", 100L, "智能应用")
        val error = assertThrows(IllegalStateException::class.java) { copyAiRecordWithName(record, "星眠") }
        assertTrue(error.message.orEmpty().contains("校验失败"))
    }
}
