package com.batchrenamer.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.batchrenamer.app.data.FolderEntry
import com.batchrenamer.app.data.FolderRepository
import com.batchrenamer.app.data.FolderSnapshot
import com.batchrenamer.app.data.RenameEngine
import com.batchrenamer.app.data.RenameExecutionResult
import com.batchrenamer.app.data.RenameOperation
import com.batchrenamer.app.data.UndoItem
import com.batchrenamer.app.domain.NamingPlanner
import com.batchrenamer.app.domain.NamingPreset
import com.batchrenamer.app.domain.NamingSettings
import com.batchrenamer.app.domain.NaturalNameComparator
import com.batchrenamer.app.domain.PlanSource
import com.batchrenamer.app.domain.RenamePlan
import com.batchrenamer.app.domain.SortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class BatchAction {
    EXECUTE,
    UNDO,
}

data class UiMessage(
    val id: Long,
    val text: String,
)

data class MainUiState(
    val folder: FolderSnapshot? = null,
    val sortOrder: SortOrder = SortOrder.NAME_ASC,
    val preset: NamingPreset = NamingPreset.PURE_NUMBER,
    val prefix: String = "",
    val startNumber: String = "1",
    val step: String = "1",
    val digits: String = "0",
    val keepExtension: Boolean = true,
    val isLoading: Boolean = false,
    val isExecuting: Boolean = false,
    val plan: RenamePlan? = null,
    val previewSignal: Int = 0,
    val message: UiMessage? = null,
    val lastResult: RenameExecutionResult? = null,
    val lastAction: BatchAction = BatchAction.EXECUTE,
    val undoItems: List<UndoItem> = emptyList(),
) {
    val files: List<FolderEntry>
        get() = folder?.files.orEmpty()

    val sortedFiles: List<FolderEntry>
        get() = when (sortOrder) {
            SortOrder.ORIGINAL -> files
            SortOrder.NAME_ASC -> files.sortedWith { first, second ->
                NaturalNameComparator.compare(first.displayName, second.displayName)
            }
            SortOrder.NAME_DESC -> files.sortedWith { first, second ->
                NaturalNameComparator.compare(second.displayName, first.displayName)
            }
        }

    val settings: NamingSettings
        get() = NamingSettings(
            prefix = prefix,
            startNumber = startNumber,
            step = step,
            digits = digits,
            keepExtension = keepExtension,
        )

    val isBusy: Boolean
        get() = isLoading || isExecuting

    val canPreview: Boolean
        get() = folder != null && files.isNotEmpty() && !isBusy

    val canExecute: Boolean
        get() = canPreview && plan?.canExecute == true && plan.changedCount > 0

    val canUndo: Boolean
        get() = undoItems.isNotEmpty() && !isBusy
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = FolderRepository(application)
    private val engine = RenameEngine(repository)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var currentTreeUri: Uri? = null
    private var undoTreeUri: Uri? = null
    private var loadJob: Job? = null
    private var loadGeneration = 0
    private var messageCounter = 0L

    fun selectFolder(treeUri: Uri) {
        if (_uiState.value.isExecuting) return
        repository.takePersistablePermission(treeUri)
        loadJob?.cancel()
        val generation = ++loadGeneration
        _uiState.update {
            it.copy(isLoading = true, plan = null, message = null)
        }

        loadJob = viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { repository.loadFolder(treeUri) }
            }
            if (generation != loadGeneration) return@launch

            result.onSuccess { snapshot ->
                currentTreeUri = treeUri
                undoTreeUri = null
                _uiState.update {
                    it.copy(
                        folder = snapshot,
                        isLoading = false,
                        plan = null,
                        undoItems = emptyList(),
                        lastResult = null,
                        lastAction = BatchAction.EXECUTE,
                        message = null,
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        message = message(
                            "无法打开文件夹：${friendlyError(error)}",
                        ),
                    )
                }
            }
        }
    }

    fun refreshFolder() {
        val treeUri = currentTreeUri ?: return
        val state = _uiState.value
        if (state.isBusy) return

        val hadPreview = state.plan != null
        _uiState.update {
            it.copy(
                isLoading = true,
                plan = null,
                message = null,
            )
        }

        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { repository.loadFolder(treeUri) }
            }
            result.onSuccess { snapshot ->
                _uiState.update {
                    it.copy(
                        folder = snapshot,
                        isLoading = false,
                        plan = null,
                        message = message(
                            if (hadPreview) {
                                "文件列表已刷新，请重新生成预览。"
                            } else {
                                "文件列表已刷新。"
                            },
                        ),
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        message = message("刷新失败：${friendlyError(error)}"),
                    )
                }
            }
        }
    }

    fun selectPreset(preset: NamingPreset) {
        if (_uiState.value.isExecuting) return
        _uiState.update { state ->
            val adjusted = when (preset) {
                NamingPreset.PURE_NUMBER -> state.copy(
                    preset = preset,
                    prefix = "",
                    digits = "0",
                )
                NamingPreset.CUSTOM_PREFIX -> state.copy(
                    preset = preset,
                    prefix = state.prefix.ifBlank { "Chapter_" },
                    digits = "0",
                )
                NamingPreset.FIXED_DIGITS -> state.copy(
                    preset = preset,
                    prefix = "",
                    digits = "3",
                )
            }
            adjusted.copy(plan = null)
        }
    }

    fun updatePrefix(value: String) {
        if (_uiState.value.isExecuting) return
        val prefix = value.take(MAX_PREFIX_LENGTH)
        _uiState.update { state ->
            val preset = NamingPlanner.presetOf(state.copy(prefix = prefix).settings)
            state.copy(prefix = prefix, preset = preset, plan = null)
        }
    }

    fun updateStartNumber(value: String) {
        if (_uiState.value.isExecuting) return
        val sanitized = value.filter(Char::isDigit).take(MAX_NUMBER_LENGTH)
        _uiState.update { it.copy(startNumber = sanitized, plan = null) }
    }

    fun updateStep(value: String) {
        if (_uiState.value.isExecuting) return
        val sanitized = value.filter(Char::isDigit).take(MAX_NUMBER_LENGTH)
        _uiState.update { it.copy(step = sanitized, plan = null) }
    }

    fun updateDigits(value: String) {
        if (_uiState.value.isExecuting) return
        val sanitized = value.filter(Char::isDigit).take(2)
        _uiState.update { state ->
            val settings = state.copy(digits = sanitized).settings
            state.copy(
                digits = sanitized,
                preset = NamingPlanner.presetOf(settings),
                plan = null,
            )
        }
    }

    fun updateKeepExtension(checked: Boolean) {
        if (_uiState.value.isExecuting) return
        _uiState.update { it.copy(keepExtension = checked, plan = null) }
    }

    fun selectSortOrder(order: SortOrder) {
        if (_uiState.value.isExecuting) return
        _uiState.update {
            it.copy(sortOrder = order, plan = null)
        }
    }

    fun generatePreview() {
        val state = _uiState.value
        val folder = state.folder
        if (folder == null) {
            publishMessage("请先选择文件夹。")
            return
        }
        if (state.isBusy) return

        val plan = NamingPlanner.buildPlan(
            sources = folder.files.map {
                PlanSource(documentId = it.documentId, displayName = it.displayName)
            },
            allChildNames = folder.allChildNames,
            settings = state.settings,
            order = state.sortOrder,
        )

        _uiState.update {
            it.copy(
                plan = plan,
                previewSignal = it.previewSignal + 1,
                message = when {
                    plan.errors.isNotEmpty() -> message("设置需要修正后才能执行。")
                    plan.conflictCount > 0 ->
                        message("发现 ${plan.conflictCount} 处文件名冲突，请调整规则。")
                    plan.changedCount == 0 ->
                        message("新名称与原名称相同，无需修改。")
                    else -> null
                },
            )
        }
    }

    fun executePreview() {
        val state = _uiState.value
        val folder = state.folder ?: return
        val plan = state.plan ?: return
        if (!state.canExecute || state.isExecuting) return

        val entryByDocumentId = folder.entries.associateBy { it.documentId }
        val operations = plan.items.mapNotNull { item ->
            val entry = entryByDocumentId[item.source.documentId]
                ?: return@mapNotNull null
            RenameOperation(
                documentId = entry.documentId,
                uri = entry.uri,
                originalName = item.source.displayName,
                targetName = item.targetName,
            )
        }
        if (operations.size != plan.items.size) {
            _uiState.update {
                it.copy(
                    plan = null,
                    message = message("文件列表已变化，请刷新并重新生成预览。"),
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isExecuting = true,
                message = null,
                lastResult = null,
            )
        }

        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    engine.execute(folder.rootUri, operations)
                }
            }.getOrElse { error ->
                RenameExecutionResult(
                    total = operations.size,
                    renamed = 0,
                    unchanged = 0,
                    failed = operations.size,
                    errors = listOf("执行失败：${friendlyError(error)}"),
                    rollbackComplete = false,
                )
            }

            val refreshed = if (result.success) {
                runCatching {
                    withContext(Dispatchers.IO) { repository.loadFolder(folder.rootUri) }
                }.getOrNull()
            } else {
                null
            }

            _uiState.update { current ->
                val keepPreviousUndo = !result.success && result.rollbackComplete
                if (result.success) {
                    undoTreeUri = folder.rootUri
                } else if (!keepPreviousUndo) {
                    undoTreeUri = null
                }
                current.copy(
                    folder = refreshed ?: current.folder,
                    isExecuting = false,
                    plan = null,
                    lastResult = result,
                    lastAction = BatchAction.EXECUTE,
                    undoItems = when {
                        result.success -> result.undoItems
                        keepPreviousUndo -> current.undoItems
                        else -> emptyList()
                    },
                    message = if (result.success && refreshed == null) {
                        message("重命名已完成，但刷新文件列表失败，请手动刷新。")
                    } else {
                        current.message
                    },
                )
            }
        }
    }

    fun requestUndo() {
        // Retained as a semantic entry point for callers that already confirmed.
        undoLastBatch()
    }

    fun undoLastBatch() {
        val state = _uiState.value
        val treeUri = undoTreeUri
        val items = state.undoItems
        if (treeUri == null || items.isEmpty() || state.isBusy) return

        val operations = items.map {
            RenameOperation(
                documentId = it.documentId,
                uri = it.uri,
                originalName = it.currentName,
                targetName = it.originalName,
            )
        }

        _uiState.update {
            it.copy(
                isExecuting = true,
                lastResult = null,
                plan = null,
                message = null,
            )
        }

        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    engine.execute(treeUri, operations)
                }
            }.getOrElse { error ->
                RenameExecutionResult(
                    total = operations.size,
                    renamed = 0,
                    unchanged = 0,
                    failed = operations.size,
                    errors = listOf("撤销失败：${friendlyError(error)}"),
                    rollbackComplete = false,
                )
            }

            val refreshed = if (result.success) {
                runCatching {
                    withContext(Dispatchers.IO) { repository.loadFolder(treeUri) }
                }.getOrNull()
            } else {
                null
            }

            _uiState.update { current ->
                current.copy(
                    folder = if (current.folder?.rootUri == treeUri && refreshed != null) {
                        refreshed
                    } else {
                        current.folder
                    },
                    isExecuting = false,
                    plan = null,
                    lastResult = result,
                    lastAction = BatchAction.UNDO,
                    undoItems = if (result.success || !result.rollbackComplete) {
                        emptyList()
                    } else {
                        current.undoItems
                    },
                    message = if (result.success && refreshed == null) {
                        message("撤销已完成，但刷新文件列表失败，请手动刷新。")
                    } else {
                        current.message
                    },
                )
            }
            if (result.success) {
                undoTreeUri = null
            } else if (!result.rollbackComplete) {
                undoTreeUri = null
            }
        }
    }

    fun dismissResult() {
        _uiState.update { it.copy(lastResult = null) }
    }

    fun consumeMessage(id: Long) {
        _uiState.update { state ->
            if (state.message?.id == id) state.copy(message = null) else state
        }
    }

    fun publishMessage(text: String) {
        _uiState.update { it.copy(message = message(text)) }
    }

    private fun message(text: String): UiMessage {
        messageCounter++
        return UiMessage(id = messageCounter, text = text)
    }

    private fun friendlyError(error: Throwable): String {
        return error.message
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "发生未知错误。"
    }

    private companion object {
        const val MAX_PREFIX_LENGTH = 80
        const val MAX_NUMBER_LENGTH = 9
    }
}
