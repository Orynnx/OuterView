package org.orynnx.outerview

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One check shared by the launch screen and About, independent of tab visibility. */
@Stable
internal class AppUpdateCheck(
    private val fetch: suspend () -> Result<AppUpdateInfo?> = {
        AppUpdateManager.checkLatest(BuildConfig.VERSION_NAME)
    },
) {
    var checking by mutableStateOf(false)
        private set
    var result by mutableStateOf<Result<AppUpdateInfo?>?>(null)
        private set

    val release: AppUpdateInfo? get() = result?.getOrNull()

    suspend fun check() {
        if (checking) return
        checking = true
        try {
            result = fetch()
        } finally {
            checking = false
        }
    }
}
