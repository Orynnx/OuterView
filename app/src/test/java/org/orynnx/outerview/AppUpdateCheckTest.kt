package org.orynnx.outerview

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckTest {
    @Test fun startupAndManualCheckShareAnInFlightRequest() = runBlocking {
        val response = CompletableDeferred<Result<AppUpdateInfo?>>()
        val release = AppUpdateInfo("4.0.0", "release", "apk", "notes")
        var calls = 0
        val check = AppUpdateCheck { calls++; response.await() }
        val startup = launch { check.check() }
        kotlinx.coroutines.yield()
        assertTrue(check.checking)
        check.check()
        assertEquals(1, calls)
        response.complete(Result.success(release))
        startup.join()
        assertFalse(check.checking)
        assertEquals(release, check.release)
    }

    @Test fun failedCheckCanBeRetriedAndDoesNotReportUpToDate() = runBlocking {
        var calls = 0
        val check = AppUpdateCheck {
            if (++calls == 1) Result.failure(IllegalStateException("offline"))
            else Result.success(null)
        }
        check.check()
        assertTrue(check.result?.isFailure == true)
        assertNull(check.release)
        check.check()
        assertTrue(check.result?.isSuccess == true)
        assertNull(check.release)
        assertEquals(2, calls)
    }
}
