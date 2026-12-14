package com.batchrenamer.app.ui

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.batchrenamer.app.data.FolderEntry
import com.batchrenamer.app.data.RenameExecutionResult
import com.batchrenamer.app.domain.NamingPreset
import com.batchrenamer.app.domain.RenamePlan
import com.batchrenamer.app.domain.RenamePlanItem
import com.batchrenamer.app.domain.SortOrder
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchRenamerScreen(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollState = rememberScrollState()
    val context = LocalContext.current

    var showExecuteConfirm by remember { mutableStateOf(false) }
    var showUndoConfirm by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) viewModel.selectFolder(uri)
    }

    LaunchedEffect(state.message?.id) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message.text)
        viewModel.consumeMessage(message.id)
    }

    LaunchedEffect(state.previewSignal) {
        if (state.previewSignal > 0) {
            delay(180)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    LaunchedEffect(state.canExecute) {
        if (!state.canExecute) showExecuteConfirm = false
    }
    LaunchedEffect(state.canUndo) {
        if (!state.canUndo) showUndoConfirm = false
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "批量重命名",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Batch Renamer · 本地文件工具",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "按自增编号批量改名。先预览每一项对应关系，确认后才会写入文件。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FolderSection(
                state = state,
                onChooseFolder = { folderPicker.launch(null) },
                onRefresh = viewModel::refreshFolder,
            )

            NamingSection(
                state = state,
                controlsEnabled = !state.isExecuting,
                onPresetSelected = viewModel::selectPreset,
                onPrefixChange = viewModel::updatePrefix,
                onStartChange = viewModel::updateStartNumber,
                onStepChange = viewModel::updateStep,
                onDigitsChange = viewModel::updateDigits,
                onKeepExtensionChange = viewModel::updateKeepExtension,
            )

            SortSection(
                state = state,
                controlsEnabled = !state.isExecuting,
                onSortSelected = viewModel::selectSortOrder,
            )

            ActionRow(
                state = state,
                onPreview = viewModel::generatePreview,
                onExecute = { showExecuteConfirm = true },
            )

            if (state.canUndo) {
                OutlinedButton(
                    onClick = { showUndoConfirm = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Outlined.Undo, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("撤销上一次重命名（${state.undoItems.size} 个文件）")
                }
            }

            state.plan?.let { plan ->
                PreviewSection(
                    plan = plan,
                    state = state,
                    onExecute = { showExecuteConfirm = true },
                )
            }

            FooterNote()
        }
    }

    if (showExecuteConfirm) {
        ExecuteConfirmDialog(
            changedCount = state.plan?.changedCount ?: 0,
            onConfirm = {
                showExecuteConfirm = false
                viewModel.executePreview()
            },
            onDismiss = { showExecuteConfirm = false },
        )
    }

    if (showUndoConfirm) {
        UndoConfirmDialog(
            count = state.undoItems.size,
            onConfirm = {
                showUndoConfirm = false
                viewModel.undoLastBatch()
            },
            onDismiss = { showUndoConfirm = false },
        )
    }

    state.lastResult?.let { result ->
        RenameResultDialog(
            result = result,
            action = state.lastAction,
            canUndo = state.lastAction == BatchAction.EXECUTE &&
                result.success &&
                state.undoItems.isNotEmpty(),
            onUndo = {
                viewModel.dismissResult()
                viewModel.undoLastBatch()
            },
            onDismiss = viewModel::dismissResult,
        )
    }
}

@Composable
private fun FolderSection(
    state: MainUiState,
    onChooseFolder: () -> Unit,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    SectionCard {
        SectionHeading(
            icon = Icons.Outlined.FolderOpen,
            title = "文件夹",
            subtitle = "通过 Android 系统文件选择器授权访问",
        )

        Spacer(Modifier.height(14.dp))

        if (state.folder == null) {
            EmptyFolderPanel(
                loading = state.isLoading,
                onChooseFolder = onChooseFolder,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .padding(11.dp)
                            .size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.folder.folderName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = state.folder.displayPath,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    enabled = !state.isBusy,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "刷新文件列表",
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatPill("${state.files.size} 个文件")
                if (state.folder.subfolderCount > 0) {
                    StatPill("${state.folder.subfolderCount} 个子文件夹未处理")
                }
                Spacer(Modifier.weight(1f))
                if (state.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "文件列表",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = sortOrderShortLabel(state.sortOrder),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(8.dp))

            if (state.sortedFiles.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Outlined.InsertDriveFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "这个文件夹里没有文件",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                val visibleRows = minOf(state.sortedFiles.size, 5)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((visibleRows * 64).dp),
                    ) {
                        items(
                            items = state.sortedFiles,
                            key = { it.documentId },
                        ) { entry ->
                            FileNameRow(entry = entry, context = context)
                        }
                    }
                }
            }

            if (state.folder.subfolderCount > 0) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "子文件夹不会参与本批次，只会处理当前文件夹中的文件。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(14.dp))

            OutlinedButton(
                onClick = onChooseFolder,
                enabled = !state.isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("更改文件夹")
            }
        }

        if (state.isLoading) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun FileNameRow(entry: FolderEntry, context: android.content.Context) {
    val sizeText = if (entry.size > 0) {
        Formatter.formatShortFileSize(context, entry.size)
    } else {
        "大小未知"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.InsertDriveFile,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(21.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.displayName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = sizeText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Text(
                text = entry.extension.ifEmpty { "无扩展名" },
                modifier = Modifier
                    .widthIn(max = 88.dp)
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}

@Composable
private fun EmptyFolderPanel(loading: Boolean, onChooseFolder: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Outlined.FolderOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "先选择一个文件夹",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "应用不会申请整个存储空间的权限，只读取你亲自选择的文件夹。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onChooseFolder,
                enabled = !loading,
                shape = RoundedCornerShape(12.dp),
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("正在读取…")
                } else {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("选择文件夹")
                }
            }
        }
    }
}

@Composable
private fun NamingSection(
    state: MainUiState,
    controlsEnabled: Boolean,
    onPresetSelected: (NamingPreset) -> Unit,
    onPrefixChange: (String) -> Unit,
    onStartChange: (String) -> Unit,
    onStepChange: (String) -> Unit,
    onDigitsChange: (String) -> Unit,
    onKeepExtensionChange: (Boolean) -> Unit,
) {
    SectionCard {
        SectionHeading(
            icon = Icons.Outlined.Tune,
            title = "命名规则",
            subtitle = "按排序后的文件顺序生成自增编号",
        )

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PresetChip(
                text = "纯数字",
                selected = state.preset == NamingPreset.PURE_NUMBER,
                enabled = controlsEnabled,
                onClick = { onPresetSelected(NamingPreset.PURE_NUMBER) },
                modifier = Modifier.weight(1f),
            )
            PresetChip(
                text = "前缀命名",
                selected = state.preset == NamingPreset.CUSTOM_PREFIX,
                enabled = controlsEnabled,
                onClick = { onPresetSelected(NamingPreset.CUSTOM_PREFIX) },
                modifier = Modifier.weight(1f),
            )
            PresetChip(
                text = "固定位数",
                selected = state.preset == NamingPreset.FIXED_DIGITS,
                enabled = controlsEnabled,
                onClick = { onPresetSelected(NamingPreset.FIXED_DIGITS) },
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(10.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        ) {
            Text(
                text = namingExample(state),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                fontFamily = FontFamily.Monospace,
            )
        }

        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = state.prefix,
            onValueChange = onPrefixChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = controlsEnabled,
            singleLine = true,
            label = { Text("文件名前缀") },
            placeholder = { Text("例如：Chapter_") },
            supportingText = { Text("留空时仅使用数字，例如 1.jpg") },
        )

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = state.startNumber,
                onValueChange = onStartChange,
                modifier = Modifier.weight(1f),
                enabled = controlsEnabled,
                singleLine = true,
                label = { Text("起始数字") },
                placeholder = { Text("1") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(
                value = state.step,
                onValueChange = onStepChange,
                modifier = Modifier.weight(1f),
                enabled = controlsEnabled,
                singleLine = true,
                label = { Text("递增步长") },
                placeholder = { Text("1") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(
                value = state.digits,
                onValueChange = onDigitsChange,
                modifier = Modifier.weight(1f),
                enabled = controlsEnabled,
                singleLine = true,
                label = { Text("数字位数") },
                placeholder = { Text("0") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = "位数设为 0 时不补零，范围 0–12；例如位数 3 会生成 001。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "保留原扩展名",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "关闭后生成的新名称不包含 .jpg 等后缀",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = state.keepExtension,
                onCheckedChange = onKeepExtensionChange,
                enabled = controlsEnabled,
            )
        }
    }
}

@Composable
private fun PresetChip(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
private fun SortSection(
    state: MainUiState,
    controlsEnabled: Boolean,
    onSortSelected: (SortOrder) -> Unit,
) {
    SectionCard {
        SectionHeading(
            icon = Icons.Outlined.Sort,
            title = "排序方式",
            subtitle = "文件名使用自然数排序，而不是逐字符比较",
        )

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PresetChip(
                text = "原始顺序",
                selected = state.sortOrder == SortOrder.ORIGINAL,
                enabled = controlsEnabled,
                onClick = { onSortSelected(SortOrder.ORIGINAL) },
                modifier = Modifier.weight(1f),
            )
            PresetChip(
                text = "名称升序",
                selected = state.sortOrder == SortOrder.NAME_ASC,
                enabled = controlsEnabled,
                onClick = { onSortSelected(SortOrder.NAME_ASC) },
                modifier = Modifier.weight(1f),
            )
            PresetChip(
                text = "名称降序",
                selected = state.sortOrder == SortOrder.NAME_DESC,
                enabled = controlsEnabled,
                onClick = { onSortSelected(SortOrder.NAME_DESC) },
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(10.dp))

        Text(
            text = "自然排序示例：5_2 → 5_3 → 5_10 → 5_11 → 5_100",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun ActionRow(
    state: MainUiState,
    onPreview: () -> Unit,
    onExecute: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onPreview,
                enabled = state.canPreview,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Outlined.Visibility, contentDescription = null)
                Spacer(Modifier.width(7.dp))
                Text(if (state.plan == null) "预览重命名" else "重新预览")
            }
            Button(
                onClick = onExecute,
                enabled = state.canExecute,
                modifier = Modifier
                    .weight(1.1f)
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                if (state.isExecuting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(7.dp))
                    Text("处理中")
                } else {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(7.dp))
                    Text("执行重命名")
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = when {
                state.isExecuting -> "正在安全地处理文件，请保持应用在前台。"
                state.plan == null -> "必须先查看预览，确认对应关系后才能执行。"
                state.plan.errors.isNotEmpty() -> "请先修正命名设置。"
                state.plan.conflictCount > 0 -> "预览中存在冲突，请调整规则或排序。"
                state.plan.changedCount == 0 -> "新名称与原名相同，无需修改。"
                else -> "预览已生成，请核对后确认执行。"
            },
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PreviewSection(
    plan: RenamePlan,
    state: MainUiState,
    onExecute: () -> Unit,
) {
    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionHeading(
                icon = Icons.Outlined.Visibility,
                title = "重命名预览",
                subtitle = null,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    text = "${plan.items.size} 个",
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = "${plan.changedCount} 个文件将改名 · " +
                "${plan.items.size - plan.changedCount} 个保持不变",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (plan.errors.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            ErrorBanner(
                title = "命名设置不完整",
                lines = plan.errors,
            )
        }

        if (plan.conflictCount > 0) {
            Spacer(Modifier.height(12.dp))
            ErrorBanner(
                title = "发现 ${plan.conflictCount} 处冲突",
                lines = listOf("存在冲突时不会写入任何文件，请修改规则后重新预览。"),
            )
        }

        if (plan.items.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "#",
                    modifier = Modifier.width(28.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "原文件名",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(24.dp))
                Text(
                    text = "新文件名",
                    modifier = Modifier.weight(1.05f),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(top = 6.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
            )

            val estimatedHeight = plan.items.fold(0) { total, item ->
                total + if (item.conflict != null) 80 else 44
            }
            val previewListHeight = estimatedHeight.coerceIn(96, 360).dp

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(previewListHeight),
            ) {
                itemsIndexed(
                    items = plan.items,
                    key = { _, item -> item.source.documentId },
                ) { index, item ->
                    PreviewRow(
                        item = item,
                        index = index,
                        showDivider = index != plan.items.lastIndex,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "执行时先改成临时名称再改成目标名称，不会覆盖现有文件；任何一步失败都会自动回滚。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(14.dp))

            Button(
                onClick = onExecute,
                enabled = state.canExecute,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("确认无误，执行重命名")
            }

            if (!state.canExecute) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (plan.conflictCount > 0 || plan.errors.isNotEmpty()) {
                        "修正上面的问题后重新生成预览即可执行。"
                    } else {
                        "当前没有需要修改的名称。"
                    },
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun PreviewRow(
    item: RenamePlanItem,
    index: Int,
    showDivider: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 9.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = "${index + 1}",
                modifier = Modifier.width(28.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = item.source.displayName,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "→",
                modifier = Modifier.width(24.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = item.targetName,
                modifier = Modifier.weight(1.05f),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = if (item.conflict != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        item.conflict?.let { conflict ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 28.dp, end = 2.dp, bottom = 8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = conflict,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        if (item.conflict == null && item.isNoOp) {
            Text(
                text = "名称未变化",
                modifier = Modifier.padding(start = 28.dp, bottom = 8.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        if (showDivider) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
private fun FooterNote() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = "全部操作在设备本地完成，不联网、不收集数据",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Batch Renamer 1.0.0",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        )
    }
}

@Composable
private fun ExecuteConfirmDialog(
    changedCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text("确认执行重命名？") },
        text = {
            Column {
                Text("本次将修改 $changedCount 个文件的名称。")
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "新名称已经在上方预览中逐项列出。确认后会立即写入所选文件夹，请保持应用在前台。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("确认执行")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@Composable
private fun UndoConfirmDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.Undo,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text("撤销上一次重命名？") },
        text = {
            Text(
                "将把上一次成功改名的 $count 个文件恢复为原名称。如果文件已被其他应用修改，撤销会安全中止。",
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("撤销")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@Composable
private fun RenameResultDialog(
    result: RenameExecutionResult,
    action: BatchAction,
    canUndo: Boolean,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isUndo = action == BatchAction.UNDO
    val title = when {
        result.success && isUndo -> "撤销完成"
        result.success -> "重命名完成"
        isUndo -> "撤销未完成"
        else -> "重命名未完成"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (result.success) {
                    Icons.Filled.CheckCircle
                } else {
                    Icons.Outlined.ErrorOutline
                },
                contentDescription = null,
                tint = if (result.success) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        },
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (result.success) {
                    val successText = if (isUndo) {
                        "已恢复 ${result.renamed} 个文件的原名称，失败 ${result.failed} 个。"
                    } else {
                        "成功重命名 ${result.renamed} 个文件，失败 ${result.failed} 个。"
                    }
                    Text(
                        text = successText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    if (!isUndo && result.unchanged > 0) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "另有 ${result.unchanged} 个文件的新名称与原名相同，未做修改。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (isUndo) {
                            "文件已恢复到批量重命名前的名称。"
                        } else {
                            "修改已经写入文件系统，当前文件列表已刷新。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = if (isUndo) {
                            "撤销没有完成：成功 0 个，失败 ${result.failed} 个，共涉及 ${result.total} 个文件。"
                        } else {
                            "重命名没有完成：成功 0 个，失败 ${result.failed} 个，共涉及 ${result.total} 个文件。"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (result.rollbackComplete) {
                            "操作未生效，文件已自动恢复到修改前的名称。"
                        } else {
                            "自动回滚未完全成功。请刷新文件夹，并检查名称以 batch_renamer_tmp_ 开头的文件。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (result.rollbackComplete) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                    if (result.errors.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        result.errors.forEach { error ->
                            Row(
                                modifier = Modifier.padding(bottom = 6.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(
                                    text = "•",
                                    modifier = Modifier.width(12.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                Text(
                                    text = error,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (canUndo) {
                TextButton(onClick = onUndo) {
                    Text("撤销本次")
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("完成")
                }
            }
        },
        dismissButton = {
            if (canUndo) {
                TextButton(onClick = onDismiss) {
                    Text("完成")
                }
            }
        },
    )
}

@Composable
private fun ErrorBanner(title: String, lines: List<String>) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(5.dp))
            lines.forEach { line ->
                Text(
                    text = "• $line",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content,
        )
    }
}

@Composable
private fun SectionHeading(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .padding(8.dp)
                    .size(18.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatPill(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

private fun namingExample(state: MainUiState): String {
    val extension = if (state.keepExtension) ".jpg" else ""
    val digits = state.digits.toIntOrNull()?.coerceIn(0, 12) ?: 0
    val start = state.startNumber.toBigIntegerOrNull() ?: java.math.BigInteger.ONE
    val step = state.step.toBigIntegerOrNull()
        ?.takeIf { it.signum() > 0 }
        ?: java.math.BigInteger.ONE
    val prefix = if (state.preset == NamingPreset.CUSTOM_PREFIX) state.prefix else ""

    val samples = (0..2).map { index ->
        val number = start.add(step.multiply(java.math.BigInteger.valueOf(index.toLong())))
        prefix + number.toString().padStart(digits, '0') + extension
    }
    return "示例：${samples.joinToString("、")}"
}

private fun sortOrderShortLabel(order: SortOrder): String = when (order) {
    SortOrder.ORIGINAL -> "原始顺序"
    SortOrder.NAME_ASC -> "名称升序 · 自然排序"
    SortOrder.NAME_DESC -> "名称降序 · 自然排序"
}
