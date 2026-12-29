package org.orynnx.outerview

import android.graphics.BitmapFactory
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.orynnx.outerview.core.TemplateCommandFinding
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class PackageKind(val label: String, val icon: ImageVector) {
    APP("智能应用", MiuixIcons.Symbol.GridView.toImageVector()),
    CARD("助手卡片", MiuixIcons.Symbol.Widget.toImageVector()),
    WALLPAPER("背屏壁纸", MiuixIcons.Symbol.Wallpaper.toImageVector()),
}

// These are template operations in the host, not Android permission grants.
internal fun capabilityName(type: String): String = when (type) {
    "ContentProviderBinder" -> "读取应用数据"
    "WebServiceBinder" -> "访问网络"
    "BroadcastBinder" -> "接收广播"
    "SettingsBinder" -> "读取系统设置"
    "LocationBinder" -> "获取位置信息"
    "SensorBinder" -> "读取传感器"
    "Intent", "IntentCommand" -> "打开应用或发送意图"
    "ExternCommand" -> "调用宿主功能"
    "MethodCommand" -> "调用宿主方法"
    "Command" -> "执行系统或动态命令"
    "JavaScript" -> "运行 JavaScript"
    "Permission" -> "声明的 Android 权限"
    else -> type
}

private fun capabilityIcon(type: String) = when (type) {
    "Intent", "IntentCommand", "WebServiceBinder" -> MiuixIcons.Symbol.Link
    "LocationBinder" -> MiuixIcons.Symbol.Location
    "ContentProviderBinder", "SensorBinder" -> MiuixIcons.Symbol.Data
    "JavaScript" -> MiuixIcons.Symbol.Play
    "Command", "SettingsBinder", "ExternCommand", "MethodCommand" -> MiuixIcons.Symbol.Settings
    else -> MiuixIcons.Symbol.Privacy
}.toImageVector()

private fun capabilitySummary(item: TemplateCommandFinding): String = when (item.type) {
    "JavaScript" -> "脚本运行时可能访问其他功能"
    else -> item.detail.substringAfter(": ").replace(Regex("[\\p{Cc}\\p{Cf}]"), " ").take(220)
}

@Composable
internal fun PackageInstaller(
    kind: PackageKind,
    name: String,
    size: Long,
    findings: List<TemplateCommandFinding>,
    onDismiss: () -> Unit,
    onInstall: () -> Unit,
    icon: ByteArray? = null,
    author: String? = null,
    version: String? = null,
    replacing: String? = null,
    onRename: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val styles = MiuixTheme.textStyles
    val groups = remember(findings) { findings.distinct().groupBy { capabilityName(it.type) } }
    var visible by remember { mutableStateOf(true) }
    var confirmed by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, icon) {
        if (icon != null) value = withContext(Dispatchers.Default) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(icon, 0, icon.size, opts)
            if (opts.outWidth !in 1..8192 || opts.outHeight !in 1..8192) return@withContext null
            opts.inJustDecodeBounds = false
            while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > 256) {
                opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
            }
            BitmapFactory.decodeByteArray(icon, 0, icon.size, opts)?.asImageBitmap()
        }
    }
    val summary = listOfNotNull(
        kind.label,
        version?.takeIf { it.isNotBlank() },
        author?.takeIf { it.isNotBlank() },
        Formatter.formatShortFileSize(context, size),
    ).joinToString(" · ")
    OverlayBottomSheet(
        show = visible,
        onDismissRequest = { visible = false },
        onDismissFinished = { if (confirmed) onInstall() else onDismiss() },
        allowDismiss = !confirmed,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.60f).dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val artwork = bitmap
                    if (artwork == null) {
                        Icon(kind.icon, null, Modifier.size(44.dp), tint = colors.primary)
                    } else {
                        Image(artwork, null, Modifier.size(44.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name.ifBlank { kind.label }, style = styles.title2, fontWeight = FontWeight.SemiBold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(summary, style = styles.body2, color = colors.onSurfaceVariantSummary,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (onRename != null) {
                        IconButton(onClick = { editing = !editing }) {
                            Icon(MiuixIcons.Symbol.Edit.toImageVector(), "编辑名称")
                        }
                    }
                }
                if (onRename != null) {
                    AnimatedVisibility(editing) {
                        TextField(value = name, onValueChange = { onRename(it.take(80)) },
                            label = "应用名称", singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
                if (replacing != null) Text("将替换「$replacing」", style = styles.body2)
                if (groups.isEmpty()) {
                    Text("未检测到额外权限请求", style = styles.body1)
                } else {
                    Text("所需权限与功能", style = styles.headline2, fontWeight = FontWeight.Medium)
                    groups.forEach { (label, items) ->
                        val details = remember(items) { items.map(::capabilitySummary).distinct() }
                        var expanded by remember(label) { mutableStateOf(false) }
                        BasicComponent(
                            title = label,
                            summary = if (expanded) details.joinToString("\n") else
                                details.first().take(78) + if (details.size > 1) " 等 ${details.size} 项" else "",
                            startAction = {
                                Icon(capabilityIcon(items.first().type), null, Modifier.padding(end = 14.dp).size(23.dp),
                                    tint = colors.onSurface)
                            },
                            insideMargin = PaddingValues(vertical = 6.dp),
                            modifier = Modifier.animateContentSize(),
                            onClick = if (details.size > 1 || details.first().length > 78) ({ expanded = !expanded }) else null,
                        )
                    }
                    Text("由系统宿主执行，实际访问范围取决于宿主权限。", style = styles.footnote1,
                        color = colors.onSurfaceVariantSummary)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(text = "取消", modifier = Modifier.weight(1f), onClick = { visible = false })
                TextButton(
                    text = if (replacing == null) "安装" else "替换",
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    enabled = name.isNotBlank() && visible,
                    onClick = { confirmed = true; visible = false },
                )
            }
        }
    }
}
