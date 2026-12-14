package com.batchrenamer.app.data

import android.net.Uri
import com.batchrenamer.app.domain.NamingPlanner
import java.io.FileNotFoundException
import java.io.IOException

data class RenameOperation(
    val documentId: String,
    val uri: Uri,
    val originalName: String,
    val targetName: String,
)

data class UndoItem(
    val documentId: String,
    val uri: Uri,
    val currentName: String,
    val originalName: String,
)

data class RenameExecutionResult(
    val total: Int,
    val renamed: Int,
    val unchanged: Int,
    val failed: Int,
    val errors: List<String> = emptyList(),
    val rollbackComplete: Boolean = true,
    val undoItems: List<UndoItem> = emptyList(),
) {
    val success: Boolean
        get() = errors.isEmpty() && failed == 0
}

/**
 * Executes a batch as an all-or-nothing transaction:
 *
 * 1. Load and validate the current folder contents.
 * 2. Rename every source to a unique temporary name.
 * 3. Rename every temporary name to its final name.
 * 4. Roll everything back if any step fails.
 *
 * The temporary pass makes swaps and renames into names vacated by another
 * member of the same batch safe, while never overwriting an existing file.
 */
class RenameEngine(private val repository: FolderRepository) {

    fun execute(treeUri: Uri, operations: List<RenameOperation>): RenameExecutionResult {
        if (operations.isEmpty()) {
            return failure(
                total = 0,
                errors = listOf("没有可执行的重命名。"),
            )
        }

        val total = operations.size
        val snapshot = try {
            repository.loadFolder(treeUri)
        } catch (error: Exception) {
            return failure(
                total = total,
                errors = listOf("读取文件夹失败，未做任何修改：${describe(error)}"),
            )
        }

        val entriesById = snapshot.entries.associateBy { it.documentId }
        val entriesByUri = snapshot.entries.associateBy { it.uri.toString() }
        val resolvedOperations = operations.map { operation ->
            val entry = entriesById[operation.documentId]
                ?: entriesByUri[operation.uri.toString()]
                ?: return failure(
                    total = total,
                    errors = listOf(
                        "“${operation.originalName}”已不在当前文件夹中，请刷新文件列表。",
                    ),
                )
            operation.copy(
                documentId = entry.documentId,
                uri = entry.uri,
            )
        }

        val validationErrors = validate(resolvedOperations, snapshot)
        if (validationErrors.isNotEmpty()) {
            return failure(total = total, errors = validationErrors)
        }

        val movers = resolvedOperations.filter { it.originalName != it.targetName }
        val unchanged = total - movers.size
        if (movers.isEmpty()) {
            return RenameExecutionResult(
                total = total,
                renamed = 0,
                unchanged = unchanged,
                failed = 0,
            )
        }

        val reservedNames = snapshot.entries.mapTo(mutableSetOf()) {
            NamingPlanner.normalize(it.displayName)
        }
        movers.mapTo(reservedNames) { NamingPlanner.normalize(it.targetName) }

        val token = System.currentTimeMillis().toString(36)
        var tempIndex = 0
        fun nextTempName(): String {
            while (true) {
                val candidate = "batch_renamer_tmp_${token}_$tempIndex"
                tempIndex++
                if (NamingPlanner.normalize(candidate) !in reservedNames) {
                    reservedNames += NamingPlanner.normalize(candidate)
                    return candidate
                }
            }
        }

        val staged = mutableListOf<StagedOperation>()
        for (operation in movers) {
            val tempName = nextTempName()
            try {
                val tempUri = repository.renameDocument(operation.uri, tempName)
                staged += StagedOperation(
                    operation = operation,
                    uri = tempUri,
                    tempName = tempName,
                    isTemp = true,
                )
            } catch (error: Exception) {
                val rollback = rollbackStagedOnly(staged)
                return failure(
                    total = total,
                    errors = buildList {
                        add(
                            "将“${operation.originalName}”移入临时名称失败：" +
                                describe(error),
                        )
                        addAll(rollback.errors)
                    },
                    rollbackComplete = rollback.complete,
                )
            }
        }

        val finalized = mutableListOf<StagedOperation>()
        for (stagedOperation in staged) {
            try {
                val finalUri = repository.renameDocument(
                    stagedOperation.uri,
                    stagedOperation.operation.targetName,
                )
                stagedOperation.uri = finalUri
                stagedOperation.isTemp = false
                finalized += stagedOperation
            } catch (error: Exception) {
                val errors = mutableListOf(
                    "将“${stagedOperation.operation.originalName}”改为" +
                        "“${stagedOperation.operation.targetName}”失败：" +
                        describe(error),
                )
                val rollback = rollbackAfterFinalFailure(staged, finalized)
                errors += rollback.errors
                return failure(
                    total = total,
                    errors = errors,
                    rollbackComplete = rollback.complete,
                )
            }
        }

        val undoItems = staged.map { stagedOperation ->
            val operation = stagedOperation.operation
            UndoItem(
                documentId = repository.documentIdOf(stagedOperation.uri)
                    ?: operation.documentId,
                uri = stagedOperation.uri,
                currentName = operation.targetName,
                originalName = operation.originalName,
            )
        }

        return RenameExecutionResult(
            total = total,
            renamed = movers.size,
            unchanged = unchanged,
            failed = 0,
            undoItems = undoItems,
        )
    }

    private fun validate(
        operations: List<RenameOperation>,
        snapshot: FolderSnapshot,
    ): List<String> {
        val errors = mutableListOf<String>()

        val duplicateIds = operations.groupBy { it.documentId }
            .filterValues { it.size > 1 }
            .keys
        if (duplicateIds.isNotEmpty()) {
            errors += "预览数据包含重复文件，请重新生成预览。"
        }

        val duplicateTargets = operations.groupBy {
            NamingPlanner.normalize(it.targetName)
        }.filterValues { it.size > 1 }
        duplicateTargets.values.forEach { group ->
            errors += "多个文件将使用同一个新名称：“${group.first().targetName}”。"
        }

        operations.forEach { operation ->
            val nameError = validateTargetName(operation.targetName)
            if (nameError != null) {
                errors += nameError
            }
        }

        val entriesById = snapshot.entries.associateBy { it.documentId }
        val entriesByUri = snapshot.entries.associateBy { it.uri.toString() }
        val movingIds = operations
            .filter { it.originalName != it.targetName }
            .mapTo(mutableSetOf()) { it.documentId }

        for (operation in operations) {
            val entry = entriesById[operation.documentId]
                ?: entriesByUri[operation.uri.toString()]
            if (entry == null) {
                errors += "“${operation.originalName}”已不在当前文件夹中，请刷新文件列表。"
                continue
            }
            if (entry.isDirectory) {
                errors += "“${operation.originalName}”是文件夹，本版本只重命名文件。"
                continue
            }
            if (entry.displayName != operation.originalName) {
                errors += "“${operation.originalName}”已被外部修改，实际名称为" +
                    "“${entry.displayName}”，请刷新后重试。"
                continue
            }

            val targetKey = NamingPlanner.normalize(operation.targetName)
            val conflictsWith = snapshot.entries.firstOrNull { other ->
                NamingPlanner.normalize(other.displayName) == targetKey &&
                    other.documentId != entry.documentId
            }
            if (conflictsWith != null &&
                (conflictsWith.isDirectory || conflictsWith.documentId !in movingIds)
            ) {
                errors += "新文件名“${operation.targetName}”已被当前文件夹中的" +
                    "“${conflictsWith.displayName}”占用。"
            }
        }

        return errors.distinct()
    }

    private fun validateTargetName(name: String): String? {
        if (name.isBlank()) {
            return "新文件名不能为空。"
        }
        if (name == "." || name == "..") {
            return "新文件名“$name”无效。"
        }
        if (name.any { it in INVALID_FILE_NAME_CHARS || it.isISOControl() }) {
            return "新文件名“$name”包含系统不允许的字符。"
        }
        if (name.toByteArray(Charsets.UTF_8).size > NamingPlanner.MAX_FILE_NAME_BYTES) {
            return "新文件名“$name”过长。"
        }
        return null
    }

    private fun rollbackStagedOnly(staged: List<StagedOperation>): RollbackResult {
        val errors = mutableListOf<String>()
        var complete = true

        for (operation in staged.asReversed()) {
            try {
                operation.uri = repository.renameDocument(
                    operation.uri,
                    operation.operation.originalName,
                )
                operation.isTemp = false
            } catch (error: Exception) {
                complete = false
                errors += "恢复“${operation.operation.originalName}”失败：" +
                    describe(error)
            }
        }

        if (!complete) {
            errors += ROLLBACK_INCOMPLETE_HINT
        }
        return RollbackResult(complete = complete, errors = errors)
    }

    private fun rollbackAfterFinalFailure(
        staged: List<StagedOperation>,
        finalized: List<StagedOperation>,
    ): RollbackResult {
        val errors = mutableListOf<String>()
        var complete = true

        // Move successfully finalized files back to their temporary names so
        // that their original names become available again.
        for (operation in finalized.asReversed()) {
            try {
                operation.uri = repository.renameDocument(operation.uri, operation.tempName)
                operation.isTemp = true
            } catch (error: Exception) {
                complete = false
                errors += "回滚“${operation.operation.targetName}”到临时名称失败：" +
                    describe(error)
            }
        }

        // Restore every staged file, in reverse order, to its original name.
        for (operation in staged.asReversed()) {
            if (!operation.isTemp) {
                complete = false
                errors += "无法安全恢复“${operation.operation.originalName}”，" +
                    "请检查该文件当前名称。"
                continue
            }
            try {
                operation.uri = repository.renameDocument(
                    operation.uri,
                    operation.operation.originalName,
                )
                operation.isTemp = false
            } catch (error: Exception) {
                complete = false
                errors += "恢复“${operation.operation.originalName}”失败：" +
                    describe(error)
            }
        }

        if (!complete) {
            errors += ROLLBACK_INCOMPLETE_HINT
        }
        return RollbackResult(complete = complete, errors = errors)
    }

    private fun failure(
        total: Int,
        errors: List<String>,
        rollbackComplete: Boolean = true,
    ): RenameExecutionResult {
        return RenameExecutionResult(
            total = total,
            renamed = 0,
            unchanged = 0,
            failed = total,
            errors = errors,
            rollbackComplete = rollbackComplete,
        )
    }

    private fun describe(error: Throwable): String {
        val detail = error.message
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val summary = when (error) {
            is SecurityException ->
                "系统拒绝访问，请重新选择文件夹并允许读写。"
            is FileNotFoundException ->
                "文件不存在或已被移动。"
            is IllegalArgumentException ->
                "文件提供方不接受该名称或操作。"
            is IOException -> "文件提供方执行失败。"
            else -> "发生未知错误。"
        }
        return if (detail.isNullOrBlank() || detail == summary) {
            summary
        } else {
            "$summary（$detail）"
        }
    }

    private data class StagedOperation(
        val operation: RenameOperation,
        var uri: Uri,
        val tempName: String,
        var isTemp: Boolean,
    )

    private data class RollbackResult(
        val complete: Boolean,
        val errors: List<String>,
    )

    private companion object {
        val INVALID_FILE_NAME_CHARS = charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')
        const val ROLLBACK_INCOMPLETE_HINT =
            "自动回滚未完全成功，请刷新文件夹并检查名称以 batch_renamer_tmp_ 开头的文件。"
    }
}
