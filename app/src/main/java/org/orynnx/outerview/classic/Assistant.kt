package org.orynnx.outerview.classic


import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Redo
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.menu.OverlayIconDropdownMenu
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import top.yukonga.miuix.kmp.basic.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import org.orynnx.outerview.PackageInstaller
import org.orynnx.outerview.PackageKind
import org.orynnx.outerview.core.CardImportPreview
import org.orynnx.outerview.core.ManagedCardDiagnostics
import org.orynnx.outerview.core.ManagedRearCard
import org.orynnx.outerview.core.RearCardActionResult
import org.orynnx.outerview.core.RearCardManager
import org.orynnx.outerview.core.RearCardManagerCapabilities
import org.orynnx.outerview.core.RearCardState
import org.orynnx.outerview.core.hostapi.FunCardHostContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

@Composable
internal fun FunCardManagerApp(active: Boolean, resumeTick: Int, onBusy: (Boolean) -> Unit) {
    val context = LocalContext.current
    val manager = remember(context) { RearCardManager.create(context) }
    val scope = rememberCoroutineScope()
    val refreshMutex = remember { Mutex() }
    val snackbar = remember { SnackbarHostState() }
    var cards by remember { mutableStateOf<List<ManagedRearCard>>(emptyList()) }
    var capabilities by remember { mutableStateOf(RearCardManagerCapabilities()) }
    var workingKey by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<CardImportPreview?>(null) }
    var replacementTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var payloadTarget by remember { mutableStateOf<ManagedRearCard?>(null) }
    var diagnostics by remember { mutableStateOf<ManagedCardDiagnostics?>(null) }
    var deleteTarget by remember { mutableStateOf<ManagedRearCard?>(null) }
    var deleteAllRequested by remember { mutableStateOf(false) }
    var workingMessage by remember { mutableStateOf<String?>(null) }
    var initialLoading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val currentWorkingKey by rememberUpdatedState(workingKey)
    val currentProviderInstanceId by rememberUpdatedState(capabilities.providerInstanceId)
    val serviceReady = capabilities.compatible && capabilities.hookReady && capabilities.managerCaptured
    val replacementTarget = cards.firstOrNull { it.cardId == replacementTargetId }

    suspend fun refresh(manual: Boolean = false) {
        refreshMutex.withLock {
            refreshing = true
            var completed = false
            try {
                // RearCardManager has a synchronous migration prefix (preferences
                // plus legacy NotificationManager cleanup) before repository code
                // reaches its own IO dispatcher. Dispatch the whole refresh so a
                // cold start can draw its loading state immediately.
                val snapshot = withContext(Dispatchers.IO) { manager.refresh() }
                loadError = snapshot.error
                capabilities = snapshot.capabilities
                if (snapshot.error == null || cards.isEmpty()) {
                    cards = snapshot.cards
                }
                if (manual) snapshot.error?.let { snackbar.showSnackbar(it) }
                completed = true
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                loadError = error.message ?: "无法刷新助手卡片"
                capabilities = capabilities.copy(
                    connected = false,
                    hookReady = false,
                    managerCaptured = false,
                    error = loadError,
                )
                if (manual) snackbar.showSnackbar(loadError.orEmpty())
                completed = true
            } finally {
                if (completed) initialLoading = false
                refreshing = false
                if (org.orynnx.outerview.BuildConfig.DEBUG) android.util.Log.d("OuterView-Tabs", "CARDS read complete")
            }
        }
    }

    fun runAction(
        key: String,
        message: String = "正在处理卡片，请稍候",
        action: suspend () -> RearCardActionResult,
    ) {
        if (workingKey != null) return
        workingKey = key
        workingMessage = message
        scope.launch {
            val resultMessage = try {
                val result = action()
                refresh()
                result.message
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                error.message ?: "操作失败，请重试"
            } finally {
                workingKey = null
                workingMessage = null
            }
            // Snackbar is feedback, not part of the operation lifecycle.  Controls
            // become available immediately instead of waiting for it to disappear.
            snackbar.showSnackbar(resultMessage)
        }
    }

    fun commitImport(preview: CardImportPreview, target: ManagedRearCard?) {
        pendingImport = null
        replacementTargetId = null
        runAction(target?.cardId ?: "import") {
            if (target == null) manager.importAndInstall(preview.token, preview.suggestedName)
            else manager.replaceAndInstall(target.cardId, preview.token)
        }
    }

    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) {
            replacementTargetId = null
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val requestedTargetId = replacementTargetId
            val target = requestedTargetId?.let { cardId ->
                cards.firstOrNull { it.cardId == cardId }
                    ?: withContext(Dispatchers.IO) { manager.refresh() }
                        .cards
                        .firstOrNull { it.cardId == cardId }
                    ?: run {
                        replacementTargetId = null
                        snackbar.showSnackbar("原卡片已不存在，已取消替换")
                        return@launch
                    }
            }
            workingKey = target?.cardId ?: "import"
            workingMessage = if (target == null) "正在检查卡片包…" else "正在检查替换模板…"
            try {
                // DISPLAY_NAME is optional metadata, so do not let an untrusted
                // DocumentsProvider block the UI with another synchronous query.
                // Repository-side text validation handles opaque/hostile URI ids.
                val name = uri.lastPathSegment
                    ?.substringAfterLast('/')
                    ?.substringAfterLast(':')
                val result = manager.inspectImport(uri, name)
                val preview = result.value
                when {
                    !result.success || preview == null -> {
                        replacementTargetId = null
                        snackbar.showSnackbar(result.message.ifBlank { "导入检查失败" })
                    }
                    else -> pendingImport = preview
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                replacementTargetId = null
                snackbar.showSnackbar(error.message ?: "无法读取所选文件")
            } finally {
                workingKey = null
                workingMessage = null
            }
        }
    }

    SideEffect { onBusy(workingKey != null) }
    LaunchedEffect(resumeTick) {
        if (resumeTick > 0) refresh()
    }
    DisposableEffect(context) {
        var refreshJob: Job? = null
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: android.content.Context?, intent: Intent?) {
                if (
                    intent?.action == FunCardHostContract.ACTION_CARD_RUNTIME_EVENT &&
                    currentProviderInstanceId.isNotBlank() &&
                    intent.getStringExtra(FunCardHostContract.Keys.PROVIDER_INSTANCE_ID) == currentProviderInstanceId
                ) {
                    // The host posts this as soon as a card enters/leaves its runtime;
                    // it is independent of any notification popup lifecycle.
                    // An in-flight command performs its own refresh after persisting the
                    // user's intent.  Skipping this intermediate refresh prevents a late
                    // runtime callback from writing an older desiredEnabled value back.
                    if (currentWorkingKey == null) {
                        refreshJob?.cancel()
                        refreshJob = scope.launch {
                            delay(250L)
                            refresh()
                        }
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(FunCardHostContract.ACTION_CARD_RUNTIME_EVENT),
            ContextCompat.RECEIVER_EXPORTED,
        )
        onDispose {
            refreshJob?.cancel()
            context.unregisterReceiver(receiver)
        }
    }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                actionIconPadding = 8.dp,
                title = "助手卡片",
                actions = {
                    IconButton(
                        onClick = { deleteAllRequested = true },
                        enabled = cards.isNotEmpty() && workingKey == null && !refreshing,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(MiuixIcons.Symbol.Delete.toImageVector(), contentDescription = "删除全部卡片")
                    }
                    IconButton(
                        onClick = { scope.launch { refresh(manual = true) } },
                        enabled = workingKey == null && !refreshing,
                        modifier = Modifier.size(48.dp),
                    ) {
                        org.orynnx.outerview.RefreshSymbol(refreshing, "刷新助手卡片")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (workingKey != null || refreshing) return@ExtendedFloatingActionButton
                    replacementTargetId = null
                    fileLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                },
                enabled = workingKey == null && !refreshing,
                modifier = Modifier.semantics {
                    contentDescription = "导入助手卡片"
                    if (workingKey != null || refreshing) disabled()
                },
                icon = { Icon(MiuixIcons.Symbol.Add.toImageVector(), contentDescription = null) },
                text = { Text("导入卡片") },
                expanded = workingKey == null && !refreshing,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            workingMessage?.let { message ->
                item {
                    Surface(
                        color = MiuixTheme.colorScheme.secondaryContainer,
                        contentColor = MiuixTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(message, style = MiuixTheme.textStyles.body2)
                        }
                    }
                }
            }
            if (!initialLoading && !serviceReady) {
                item {
                    HookWarningBanner(
                        message = loadError,
                        retrying = refreshing,
                        onRetry = { scope.launch { refresh(manual = true) } },
                    )
                }
            }
            if (initialLoading && cards.isEmpty()) {
                item { LoadingCards() }
            } else if (cards.isEmpty() && serviceReady) {
                item {
                    EmptyCards(
                        enabled = workingKey == null && !refreshing,
                        onImport = {
                            if (workingKey != null || refreshing) return@EmptyCards
                            replacementTargetId = null
                            fileLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                        },
                    )
                }
            }
            items(cards, key = { it.cardId }) { card ->
                CompactCardRow(
                    card = card,
                    working = workingKey == card.cardId,
                    enabled = workingKey == null && !refreshing,
                    onVisibleChange = { visible ->
                        runAction(card.cardId) { manager.setVisible(card.cardId, visible) }
                    },
                    onRetry = {
                        runAction(card.cardId) {
                            if (card.hostTemplatePath == null) manager.retryInstall(card.cardId)
                            else manager.setVisible(card.cardId, card.desiredEnabled)
                        }
                    },
                    onReplace = {
                        replacementTargetId = card.cardId
                        fileLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                    },
                    onPayload = { payloadTarget = card },
                    onDiagnostics = {
                        scope.launch {
                            workingKey = card.cardId
                            try {
                                val result = manager.diagnostics(card.cardId)
                                diagnostics = result.value
                                if (!result.success) snackbar.showSnackbar(result.message)
                            } catch (error: Throwable) {
                                if (error is CancellationException) throw error
                                snackbar.showSnackbar(error.message ?: "诊断失败")
                            } finally {
                                workingKey = null
                            }
                        }
                    },
                    onDelete = { if (workingKey == null) deleteTarget = card },
                )
            }
        }
    }

    if (active) {
        pendingImport?.let { preview ->
            PackageInstaller(
                kind = PackageKind.CARD,
                name = preview.suggestedName,
                size = preview.compressedBytes,
                author = preview.author,
                version = preview.templateVersion,
                findings = preview.findings,
                replacing = replacementTarget?.displayName,
                onRename = if (replacementTarget == null) {
                    { name -> pendingImport = preview.copy(suggestedName = name) }
                } else null,
                onDismiss = {
                    manager.discardImport(preview.token)
                    pendingImport = null
                    replacementTargetId = null
                },
                onInstall = { commitImport(preview, replacementTarget) },
            )
        }

        deleteTarget?.let { card ->
            AlertDialog(
                onDismissRequest = { deleteTarget = null },
                title = { Text("删除 ${card.displayName}？") },
                text = { Text("卡片会先从背屏隐藏，再删除宿主模板和本地文件。此操作无法撤销。") },
                confirmButton = {
                    TextButton(onClick = {
                        deleteTarget = null
                        runAction(card.cardId, "正在删除 ${card.displayName}，请等待背屏清理完成") {
                            manager.deleteCard(card.cardId)
                        }
                    }) { Text("删除", color = MiuixTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } },
            )
        }

        if (deleteAllRequested) {
            AlertDialog(
                onDismissRequest = { deleteAllRequested = false },
                title = { Text("删除全部 OuterView 卡片？") },
                text = { Text("将从背屏移除所有 OuterView 卡片，并删除宿主模板、本地 ZIP 和记录。系统卡片不会受到影响。") },
                confirmButton = {
                    TextButton(onClick = {
                        deleteAllRequested = false
                        runAction("delete_all", "正在删除全部卡片，请等待宿主和背屏清理完成") {
                            manager.deleteAllCards()
                        }
                    }) { Text("全部删除", color = MiuixTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { deleteAllRequested = false }) { Text("取消") }
                },
            )
        }

        payloadTarget?.let { card ->
            PayloadEditorDialog(
                card = card,
                onDismiss = { payloadTarget = null },
                onSave = { advanced, config, rear, focus ->
                    payloadTarget = null
                    runAction(card.cardId) {
                        manager.updatePayload(card.cardId, advanced, config, rear, focus)
                    }
                },
            )
        }

        diagnostics?.let { value ->
            DiagnosticsDialog(value, onDismiss = { diagnostics = null })
        }
    }
}

@Composable
private fun HookWarningBanner(
    message: String?,
    retrying: Boolean,
    onRetry: () -> Unit,
) {
    Surface(
        color = MiuixTheme.colorScheme.errorContainer,
        contentColor = MiuixTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(MiuixIcons.Symbol.Report.toImageVector(), contentDescription = null, Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("背屏服务未就绪", fontWeight = FontWeight.SemiBold)
            }
            Text(
                message ?: "请确认 LSPosed 中已启用 OuterView，并重启小米背屏中心后重试。",
                style = MiuixTheme.textStyles.footnote2,
            )
            Button(onClick = onRetry, enabled = !retrying) {
                if (retrying) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text("重新连接")
            }
        }
    }
}

@Composable
private fun LoadingCards() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CircularProgressIndicator()
        Text("正在读取助手卡片…", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
private fun EmptyCards(enabled: Boolean, onImport: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MiuixTheme.colorScheme.surfaceContainer,
        contentColor = MiuixTheme.colorScheme.onSurfaceContainer,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(MiuixIcons.Symbol.Add.toImageVector(), contentDescription = null, Modifier.size(40.dp), tint = MiuixTheme.colorScheme.primary)
            Text("还没有助手卡片", style = MiuixTheme.textStyles.title2, fontWeight = FontWeight.SemiBold)
            Text(
                "导入可信的 MAML ZIP 卡片，即可在小米背屏上显示。",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Button(colors = top.yukonga.miuix.kmp.basic.ButtonDefaults.buttonColorsPrimary(), onClick = onImport, enabled = enabled) { Text("选择卡片文件") }
        }
    }
}

@Composable
private fun CompactCardRow(
    card: ManagedRearCard,
    working: Boolean,
    enabled: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    onRetry: () -> Unit,
    onReplace: () -> Unit,
    onPayload: () -> Unit,
    onDiagnostics: () -> Unit,
    onDelete: () -> Unit,
) {
    val desiredVisible = card.desiredEnabled
    val installed = card.hostTemplatePath != null ||
        card.state == RearCardState.INSTALLED_DISABLED ||
        card.state == RearCardState.INSTALLED_ENABLED
    val hasError = card.state == RearCardState.ERROR
    Card(
        cornerRadius = 20.dp,
        colors = CardDefaults.cardColors(containerColor = MiuixTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(
                        card.displayName,
                        style = MiuixTheme.textStyles.title2,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    CardStatusPill(card = card, working = working)
                }
                if (working) {
                    CircularProgressIndicator(
                        Modifier
                            .size(24.dp)
                            .semantics { contentDescription = "正在处理 ${card.displayName}" },
                        strokeWidth = 2.dp,
                    )
                } else {
                    OverlayIconDropdownMenu(
                        entries = listOf(
                            DropdownEntry(
                                items = listOf(
                                    DropdownItem(
                                        text = "替换模板",
                                        enabled = enabled,
                                        onClick = onReplace,
                                        icon = { modifier -> Icon(MiuixIcons.Symbol.Edit.toImageVector(), null, modifier) },
                                    ),
                                    DropdownItem(
                                        text = "参数设置",
                                        enabled = enabled && !desiredVisible,
                                        onClick = onPayload,
                                        icon = { modifier -> Icon(MiuixIcons.Symbol.Edit.toImageVector(), null, modifier) },
                                    ),
                                    DropdownItem(
                                        text = "诊断",
                                        enabled = enabled,
                                        onClick = onDiagnostics,
                                        icon = { modifier -> Icon(MiuixIcons.Symbol.Info.toImageVector(), null, modifier) },
                                    ),
                                ),
                            ),
                            DropdownEntry(
                                items = listOf(
                                    DropdownItem(
                                        text = "删除",
                                        enabled = enabled,
                                        onClick = onDelete,
                                        icon = { modifier -> Icon(MiuixIcons.Symbol.Delete.toImageVector(), null, modifier) },
                                    ),
                                ),
                            ),
                        ),
                        enabled = enabled,
                        collapseOnSelection = true,
                        minWidth = 48.dp,
                        minHeight = 48.dp,
                    ) {
                        Icon(MiuixIcons.Symbol.More.toImageVector(), contentDescription = "管理 ${card.displayName}")
                    }
                }
            }

            if (installed) {
                SwitchPreference(
                    title = "显示到背屏",
                    summary = if (desiredVisible) "卡片将在背屏可用时显示" else "仅保留模板",
                    checked = desiredVisible,
                    onCheckedChange = onVisibleChange,
                    enabled = enabled,
                    insideMargin = PaddingValues(vertical = 8.dp),
                    modifier = Modifier.semantics {
                        contentDescription = "${card.displayName}，显示到背屏"
                        if (working) stateDescription = "正在处理"
                    },
                )
            }

            if (hasError) {
                Surface(
                    color = MiuixTheme.colorScheme.errorContainer,
                    contentColor = MiuixTheme.colorScheme.onErrorContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            card.lastMessage.orEmpty().ifBlank { "上次操作未完成，请重试。" },
                            style = MiuixTheme.textStyles.footnote2,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = onRetry, enabled = enabled) {
                                Icon(MiuixIcons.Symbol.Redo.toImageVector(), null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    when {
                                        card.hostTemplatePath == null -> "重新安装"
                                        card.desiredEnabled -> "重试显示"
                                        else -> "重试隐藏"
                                    },
                                )
                            }
                            TextButton(onClick = onDiagnostics, enabled = enabled) {
                                Text("查看诊断")
                            }
                        }
                    }
                }
            } else if (!installed) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        card.lastMessage.orEmpty().ifBlank { "卡片尚未安装" },
                        modifier = Modifier.weight(1f),
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = onRetry, enabled = enabled) {
                        Icon(MiuixIcons.Symbol.Redo.toImageVector(), null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("重试")
                    }
                }
            }
        }
    }
}

@Composable
private fun CardStatusPill(card: ManagedRearCard, working: Boolean) {
    val colors = statusPillColors(card, working)
    Surface(
        color = colors.container,
        contentColor = colors.content,
        shape = RoundedCornerShape(50),
    ) {
        Text(
            if (working) "正在处理…" else userStatus(card),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Medium,
        )
    }
}

private data class StatusPillColors(
    val container: Color,
    val content: Color,
)

@Composable
private fun statusPillColors(card: ManagedRearCard, working: Boolean): StatusPillColors = when {
    working -> StatusPillColors(
        container = MiuixTheme.colorScheme.secondaryContainer,
        content = MiuixTheme.colorScheme.onSecondaryContainer,
    )
    card.cleanupPending -> StatusPillColors(
        container = MiuixTheme.colorScheme.tertiaryContainer,
        content = MiuixTheme.colorScheme.onTertiaryContainer,
    )
    card.desiredEnabled && card.state == RearCardState.INSTALLED_ENABLED -> StatusPillColors(
        container = MiuixTheme.colorScheme.primaryContainer,
        content = MiuixTheme.colorScheme.onPrimaryContainer,
    )
    card.state == RearCardState.ERROR -> StatusPillColors(
        container = MiuixTheme.colorScheme.errorContainer,
        content = MiuixTheme.colorScheme.onErrorContainer,
    )
    else -> StatusPillColors(
        container = MiuixTheme.colorScheme.surfaceContainerHigh,
        content = MiuixTheme.colorScheme.onSurfaceContainerHigh,
    )
}

private fun userStatus(card: ManagedRearCard): String = when {
    card.cleanupPending -> "正在清理"
    card.desiredEnabled && card.state == RearCardState.INSTALLED_ENABLED -> "已显示"
    card.state == RearCardState.ERROR && card.hostTemplatePath == null -> "安装失败"
    card.desiredEnabled && card.state == RearCardState.ERROR -> "显示失败"
    !card.desiredEnabled && card.state == RearCardState.ERROR -> "隐藏失败"
    card.state == RearCardState.INSTALLED_DISABLED -> "已隐藏"
    card.state == RearCardState.ERROR -> "需要处理"
    else -> "尚未安装"
}

@Composable
private fun PayloadEditorDialog(
    card: ManagedRearCard,
    onDismiss: () -> Unit,
    onSave: (Boolean, String, String, String) -> Unit,
) {
    var advanced by remember(card.cardId) { mutableStateOf(card.advancedPayload) }
    var config by remember(card.cardId) { mutableStateOf(card.mamlConfigJson) }
    var rear by remember(card.cardId) { mutableStateOf(card.advancedRearParamJson.orEmpty()) }
    var focus by remember(card.cardId) { mutableStateOf(card.advancedFocusParamJson.orEmpty()) }
    val configError = remember(config) { jsonObjectError(config) }
    val rearError = remember(rear) { jsonObjectError(rear) }
    val focusError = remember(focus) { jsonObjectError(focus) }
    val payloadBytes = remember(advanced, config, rear, focus) {
        if (advanced) rear.toByteArray().size + focus.toByteArray().size else config.toByteArray().size
    }
    val canSave = payloadBytes <= 128 * 1024 &&
        if (advanced) rearError == null && focusError == null else configError == null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("卡片参数") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .toggleable(
                            value = advanced,
                            role = Role.Checkbox,
                            onValueChange = { advanced = it },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = advanced,
                        onCheckedChange = null,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                    Column {
                        Text("高级模式")
                        Text(
                            "仅供调试或兼容特殊模板",
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                if (advanced) {
                    OutlinedTextField(
                        rear,
                        { rear = it },
                        label = "背屏参数（miui.rear.param）",
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = rearError?.let { message -> { Text(message) } },
                        isError = rearError != null,
                    )
                    OutlinedTextField(
                        focus,
                        { focus = it },
                        label = "焦点参数（miui.focus.param）",
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = focusError?.let { message -> { Text(message) } },
                        isError = focusError != null,
                    )
                } else {
                    OutlinedTextField(
                        config,
                        { config = it },
                        label = "卡片配置（maml_config）",
                        minLines = 8,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = configError?.let { message -> { Text(message) } },
                        isError = configError != null,
                    )
                }
                if (payloadBytes > 128 * 1024) {
                    Text(
                        "Payload 超过 128 KB，请缩短内容",
                        color = MiuixTheme.colorScheme.error,
                        style = MiuixTheme.textStyles.footnote2,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(advanced, config, rear, focus) },
                enabled = canSave,
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun DiagnosticsDialog(value: ManagedCardDiagnostics, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("卡片诊断") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                item { DiagnosticLine("Hook 状态", diagnosticState(value.hookReady)) }
                item { DiagnosticLine("背屏管理器", diagnosticState(value.managerCaptured)) }
                item { DiagnosticLine("模板文件", diagnosticState(value.templateReadable)) }
                item { DiagnosticLine("宿主记录", diagnosticState(value.hostRegistryContains)) }
                item { DiagnosticLine("背屏事件", diagnosticState(value.notificationSeen)) }
                item { DiagnosticLine("Runtime 激活", diagnosticState(value.runtimeActivated)) }
                item { DiagnosticLine("背屏列表", diagnosticState(value.managerListContains)) }
                item { DiagnosticLine("MAML 实例", diagnosticState(value.liveWidgetContains)) }
                item { DiagnosticLine("加载尝试", if (value.loadAttempted) "已执行" else "尚未执行") }
                item { DiagnosticLine("加载结果", diagnosticState(value.loadSucceeded)) }
                item { DiagnosticLine("系统持久化", diagnosticState(value.systemPersistenceContains)) }
                item { HorizontalDivider(Modifier.padding(vertical = 4.dp)) }
                item { DiagnosticLine("卡片 ID", value.cardId) }
                item { DiagnosticLine("业务标识", value.business) }
                item { DiagnosticLine("模板路径", value.actualTemplatePath.orEmpty().ifBlank { "无" }) }
                item { DiagnosticLine("最后命令", value.lastCommandId.orEmpty().ifBlank { "无" }) }
                item { DiagnosticLine("最后错误", value.lastError.orEmpty().ifBlank { "无" }) }
                if (value.legacyConflicts.isNotEmpty()) {
                    item { DiagnosticLine("旧版冲突", value.legacyConflicts.joinToString()) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun DiagnosticLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.width(104.dp), style = MiuixTheme.textStyles.footnote2)
        Text(
            value,
            Modifier.weight(1f),
            style = MiuixTheme.textStyles.footnote2,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun diagnosticState(ready: Boolean): String = if (ready) "正常" else "未就绪"

private fun jsonObjectError(value: String): String? = runCatching {
    JSONObject(value.ifBlank { "{}" })
}.exceptionOrNull()?.let { "请输入有效的 JSON 对象" }

private fun safeExternalText(value: String, maxCodePoints: Int): String {
    val bidiControls = setOf(
        '\u061c', '\u200e', '\u200f', '\u202a', '\u202b', '\u202c', '\u202d', '\u202e',
        '\u2066', '\u2067', '\u2068', '\u2069',
    )
    val normalized = value
        .filterNot { it.isISOControl() || it in bidiControls }
        .replace(Regex("\\s+"), " ")
        .trim()
    if (normalized.isEmpty()) return "未声明"
    val count = normalized.codePointCount(0, normalized.length).coerceAtMost(maxCodePoints)
    return normalized.substring(0, normalized.offsetByCodePoints(0, count))
}
