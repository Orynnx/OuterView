package org.orynnx.outerview.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiHostHandshakeTest {
    @Test fun runningHostNeedsOnlyOneBroadcast() {
        var requests = 0
        assertTrue(awaitAiHost({ requests++ }, { true }, { error("unexpected provider access") }))
        assertEquals(1, requests)
    }

    @Test fun receiverCanRegisterAfterProviderIsPublished() {
        var requests = 0
        var held = false
        var connected = false
        val ready = awaitAiHost(
            request = {
                requests++
                if (requests > 1) assertTrue(held)
                if (requests == 3) connected = true
            },
            await = { connected },
            acquireTheme = {
                held = true
                AutoCloseable { held = false }
            },
        )
        assertTrue(ready)
        assertEquals(3, requests)
        assertFalse(held)
    }

    @Test fun callbackDuringAcquisitionSkipsRetriesAndReleasesProvider() {
        var requests = 0
        var connected = false
        var closed = false
        assertTrue(awaitAiHost({ requests++ }, { connected }) {
            connected = true
            AutoCloseable { closed = true }
        })
        assertEquals(1, requests)
        assertTrue(closed)
    }

    @Test fun missingProviderDoesNotPreventNormalConnectionOrWaitForever() {
        var waited = 0L
        var requests = 0
        assertTrue(awaitAiHost({ requests++ }, { requests == 2 }, { null }))
        assertFalse(awaitAiHost({}, { waited += it; false }, { null }))
        assertEquals(3000L, waited)
    }
}
