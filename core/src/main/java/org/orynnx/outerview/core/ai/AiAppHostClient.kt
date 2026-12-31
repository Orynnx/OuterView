package org.orynnx.outerview.core.ai

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private const val THEME_SEARCH_AUTHORITY = "com.android.thememanager.thememanager_settings_search_provider"

// 只重发握手。主题进程先发布 Provider，再在 Application.onCreate 结束时注册接收器。
internal fun awaitAiHost(
    request: () -> Unit,
    await: (Long) -> Boolean,
    acquireTheme: () -> AutoCloseable?,
): Boolean {
    request()
    if (await(200)) return true
    acquireTheme().use {
        if (await(0)) return true
        for (waitMs in longArrayOf(150, 350, 800, 1500)) {
            request()
            if (await(waitMs)) return true
        }
    }
    return false
}

/** Called on Dispatchers.IO by AiAppManager. Receiver authentication is also enforced by the host. */
internal class AiAppHostClient {
    private var remote: IAiAppHostService? = null
    private var canRename = false
    var message: String = "尚未连接主题宿主"
        private set

    // 仅短暂连接主题主进程公开的设置搜索入口，不查询数据，也不打开界面。
    private fun acquireTheme(context: Context, hostUid: Int): AutoCloseable? {
        return try {
            val provider = context.packageManager.resolveContentProvider(
                THEME_SEARCH_AUTHORITY, PackageManager.ComponentInfoFlags.of(0),
            ) ?: return null
            if (!provider.exported || provider.packageName != AiAppHostContract.HOST_PACKAGE ||
                provider.applicationInfo.uid != hostUid || provider.processName != AiAppHostContract.HOST_PACKAGE
            ) return null
            context.contentResolver.acquireUnstableContentProviderClient(THEME_SEARCH_AUTHORITY)
        } catch (_: SecurityException) {
            // 部分主题版本限制外部访问，仍可等待正常启动的宿主。
            null
        }
    }

    fun connect(context: Context): Boolean {
        remote = null
        val hostUid = try {
            context.packageManager.getApplicationInfo(
                AiAppHostContract.HOST_PACKAGE, PackageManager.ApplicationInfoFlags.of(0),
            ).uid
        } catch (_: PackageManager.NameNotFoundException) {
            message = "主题壁纸未连接"
            return false
        }
        val candidate = AtomicReference<IAiAppHostService?>()
        val open = AtomicBoolean(true)
        val latch = CountDownLatch(1)
        val callback = object : IAiAppHostConnection.Stub() {
            override fun onServiceConnected(service: IAiAppHostService?) {
                if (Binder.getCallingUid() != hostUid || !open.get() || service == null) return
                if (candidate.compareAndSet(null, service)) latch.countDown()
            }
        }
        try {
            val extras = Bundle().apply { putBinder(AiAppHostContract.EXTRA_CALLBACK, callback.asBinder()) }
            val intent = Intent(AiAppHostContract.ACTION_REQUEST_SERVICE)
                .setPackage(AiAppHostContract.HOST_PACKAGE)
                .putExtra(AiAppHostContract.EXTRA_BUNDLE, extras)
            val connected = awaitAiHost(
                request = { context.sendBroadcast(intent) },
                await = { latch.await(it, TimeUnit.MILLISECONDS) },
                acquireTheme = { acquireTheme(context, hostUid) },
            )
            if (!connected) {
                message = "主题壁纸未响应，请打开主题壁纸后刷新。若仍无法连接，请检查 LSPosed 中的模块作用域"
                return false
            }
            val service = candidate.get() ?: return false
            val capabilities = service.getCapabilities() ?: run {
                message = "宿主没有返回能力信息"
                return false
            }
            val compatible = capabilities.getInt(AiAppHostContract.Keys.API_VERSION) == AiAppHostContract.API_VERSION &&
                capabilities.getString(AiAppHostContract.Keys.PROVIDER_PACKAGE) == AiAppHostContract.PROVIDER_PACKAGE
            if (!compatible) {
                message = "智能应用宿主协议版本不匹配"
                return false
            }
            if (!capabilities.getBoolean(AiAppHostContract.Keys.READY)) {
                message = capabilities.getString(AiAppHostContract.Keys.MESSAGE).orEmpty().ifBlank { "智能应用宿主尚未就绪" }
                return false
            }
            remote = service
            canRename = capabilities.getBoolean(AiAppHostContract.Keys.CAN_RENAME)
            message = capabilities.getString(AiAppHostContract.Keys.MESSAGE).orEmpty().ifBlank { "已连接系统主题智能应用宿主" }
            return true
        } finally {
            open.set(false)
        }
    }

    fun list(): List<AiCard> {
        val response = requireRemote().listCards() ?: error("宿主没有返回应用列表")
        message = response.getString(AiAppHostContract.Keys.MESSAGE).orEmpty().ifBlank { "宿主没有返回应用状态说明" }
        require(response.getBoolean(AiAppHostContract.Keys.SUCCESS)) {
            message
        }
        return response.getParcelableArrayList(AiAppHostContract.Keys.ITEMS, Bundle::class.java).orEmpty().map { row ->
            AiCard(
                row.getString(AiAppHostContract.Keys.ID).orEmpty(),
                row.getString(AiAppHostContract.Keys.NAME).orEmpty(),
                row.getString(AiAppHostContract.Keys.RESOURCE_PATH).orEmpty(),
                row.getBoolean(AiAppHostContract.Keys.MANAGED),
                row.getBoolean(AiAppHostContract.Keys.REGISTERED, true),
                row.getString(AiAppHostContract.Keys.ICON_PATH),
            )
        }.filter { it.id.isNotBlank() }
    }

    fun import(fd: ParcelFileDescriptor, name: String): AiActionResult = result(requireRemote().importCard(fd, name))
    fun remove(id: String): AiActionResult = result(requireRemote().removeCard(id))
    fun restore(id: String): AiActionResult = result(requireRemote().restoreCard(id))
    fun rename(card: AiCard, name: String): AiActionResult {
        if (!canRename) return AiActionResult(false, "当前主题服务不支持改名，请更新模块并重启主题壁纸")
        return result(requireRemote().renameCard(card.id, card.name, name, card.registered))
    }
    fun openSystemManager(): AiActionResult = result(requireRemote().openSystemManager())
    private fun requireRemote(): IAiAppHostService = checkNotNull(remote) { "智能应用宿主未连接" }
    private fun result(bundle: Bundle?): AiActionResult = AiActionResult(
        bundle?.getBoolean(AiAppHostContract.Keys.SUCCESS) == true,
        bundle?.getString(AiAppHostContract.Keys.MESSAGE).orEmpty().ifBlank { "宿主没有返回操作说明" },
        bundle?.getBoolean(AiAppHostContract.Keys.PENDING) == true,
    )
}
