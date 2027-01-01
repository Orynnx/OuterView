package org.orynnx.outerview

import android.text.TextUtils
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.OpenWithOtherApp
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val AppUpdateInfo.summary get() = notes.lineSequence().firstOrNull {
    it.isNotBlank() && !it.startsWith("OuterView ")
}.orEmpty()

@Composable
internal fun ReleaseDetails(
    release: AppUpdateInfo,
    state: AppUpdateDownloadState,
    busy: Boolean,
    message: String?,
    onAction: () -> Unit,
) {
    val links = LocalUriHandler.current
    val colors = MiuixTheme.colorScheme
    Scaffold(topBar = {
        SmallTopAppBar(
            title = "更新详情",
            navigationIcon = { BackButton() },
            navigationIconPadding = 8.dp,
            actionIconPadding = 8.dp,
            actions = {
                IconButton(onClick = { links.openUri(release.releaseUrl) }, modifier = Modifier.size(48.dp)) {
                    Icon(MiuixIcons.Symbol.OpenWithOtherApp.toImageVector(), contentDescription = "在 GitHub 查看")
                }
            },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val html = release.document(colors.background, colors.onSurface, colors.primary)
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { context ->
                    WebView(context).apply {
                        setBackgroundColor(colors.background.toArgb())
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                if (request.hasGesture() && request.url.scheme == "https") links.openUri(request.url.toString())
                                return true
                            }
                        }
                        loadDataWithBaseURL(release.releaseUrl, html, "text/html", "UTF-8", null)
                    }
                },
                onRelease = { it.destroy() },
            )
            if (!message.isNullOrBlank()) {
                Text(message, modifier = Modifier.padding(horizontal = 20.dp), color = colors.onSurfaceVariantSummary)
            }
            TextButton(
                if (busy) "正在处理…" else when (state.status) {
                    AppUpdateDownloadStatus.PENDING -> "等待下载"
                    AppUpdateDownloadStatus.RUNNING -> "正在下载"
                    AppUpdateDownloadStatus.PAUSED -> "下载已暂停"
                    AppUpdateDownloadStatus.SUCCESSFUL -> "验证并安装"
                    AppUpdateDownloadStatus.FAILED -> "重新下载"
                    AppUpdateDownloadStatus.NONE -> "下载更新"
                },
                onAction, enabled = !busy && !state.inProgress,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

private fun Color.css() = "#%06x".format(toArgb() and 0xffffff)

private fun AppUpdateInfo.document(background: Color, text: Color, accent: Color): String {
    val body = notesHtml.ifBlank { "<pre>${TextUtils.htmlEncode(notes)}</pre>" }
    return """
        <!doctype html><html><head>
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src https:; style-src 'unsafe-inline'">
        <style>
        body { margin: 0; padding: 14px 21px; background: ${background.css()}; color: ${text.css()};
               font: 16px/1.65 sans-serif; overflow-wrap: anywhere }
        header { font-size: 26px; font-weight: 600; margin-bottom: 12px }
        h1,h2,h3 { font-size: 19px; margin: 26px 0 8px }
        p,ul,ol { margin: 8px 0 } ul,ol { padding-left: 1.3em } li { margin-bottom: 9px }
        a,li::marker { color: ${accent.css()} } a { text-decoration: none }
        pre { white-space: pre-wrap; font: inherit }
        summary { color: ${accent.css()}; padding: 12px 0 }
        table { width: 100%; table-layout: fixed } th { font-size: 14px }
        img { max-width: 100%; height: auto; border-radius: 12px }
        </style></head><body><header>OuterView $version</header>$body</body></html>
    """.trimIndent()
}
