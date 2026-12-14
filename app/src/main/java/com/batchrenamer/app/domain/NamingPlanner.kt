package com.batchrenamer.app.domain

import java.math.BigInteger
import java.util.Locale

/**
 * Pure naming and preview logic. Keeping this independent from Android makes
 * the safety-critical ordering and conflict rules easy to unit test.
 */
object NamingPlanner {
    const val MAX_PADDING_DIGITS = 12
    const val MAX_FILE_NAME_BYTES = 240

    private val invalidPrefixCharacters = charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')

    fun extensionOf(displayName: String): String {
        val dot = displayName.lastIndexOf('.')
        return if (dot > 0 && dot < displayName.lastIndex) {
            displayName.substring(dot)
        } else {
            ""
        }
    }

    fun presetOf(settings: NamingSettings): NamingPreset {
        val digits = settings.digits.trim()
        return when {
            settings.prefix.isNotEmpty() -> NamingPreset.CUSTOM_PREFIX
            digits.isNotEmpty() && digits != "0" -> NamingPreset.FIXED_DIGITS
            else -> NamingPreset.PURE_NUMBER
        }
    }

    fun settingsForPreset(preset: NamingPreset, current: NamingSettings): NamingSettings {
        return when (preset) {
            NamingPreset.PURE_NUMBER -> current.copy(prefix = "", digits = "0")
            NamingPreset.CUSTOM_PREFIX -> current.copy(prefix = "Chapter_", digits = "0")
            NamingPreset.FIXED_DIGITS -> current.copy(prefix = "", digits = "3")
        }
    }

    /**
     * Builds a preview plan for every source file.
     *
     * [allChildNames] must include the names of files, directories, and any
     * other items currently in the selected folder. Targets occupied by a
     * source that is itself moving away are allowed because execution uses a
     * two-phase temp-name pass.
     */
    fun buildPlan(
        sources: List<PlanSource>,
        allChildNames: Collection<String>,
        settings: NamingSettings,
        order: SortOrder,
    ): RenamePlan {
        if (sources.isEmpty()) {
            return RenamePlan(errors = listOf("当前文件夹中没有可重命名的文件。"))
        }

        val errors = mutableListOf<String>()
        val prefix = settings.prefix
        if (prefix.any { it in invalidPrefixCharacters || it.isISOControl() }) {
            errors += "前缀不能包含 / \\ : * ? \" < > | 等特殊字符。"
        }

        val start = parseBigInteger(settings.startNumber)
        val step = parseBigInteger(settings.step)
        val digits = settings.digits.trim().toIntOrNull()

        if (start == null || start.signum() < 0) {
            errors += "起始数字必须是不小于 0 的整数。"
        }
        if (step == null || step.signum() <= 0) {
            errors += "递增步长必须是大于 0 的整数。"
        }
        if (digits == null || digits < 0 || digits > MAX_PADDING_DIGITS) {
            errors += "数字位数必须是 0 到 $MAX_PADDING_DIGITS 之间的整数。"
        }

        if (start == null || step == null || digits == null) {
            return RenamePlan(errors = errors.distinct())
        }

        val orderedSources = when (order) {
            SortOrder.ORIGINAL -> sources
            SortOrder.NAME_ASC -> sources.sortedWith(
                compareBy(NaturalNameComparator) { it.displayName },
            )
            SortOrder.NAME_DESC -> sources.sortedWith { first, second ->
                NaturalNameComparator.compare(second.displayName, first.displayName)
            }
        }

        val items = orderedSources.mapIndexed { index, source ->
            val number = start.add(step.multiply(BigInteger.valueOf(index.toLong())))
            val numberText = number.toString().padStart(digits, '0')
            val extension = if (settings.keepExtension) extensionOf(source.displayName) else ""
            RenamePlanItem(
                source = source,
                targetName = prefix + numberText + extension,
            )
        }

        val overlong = items.any {
            it.targetName.toByteArray(Charsets.UTF_8).size > MAX_FILE_NAME_BYTES
        }
        if (overlong) {
            errors += "生成的文件名过长，请缩短前缀或减少数字位数。"
        }

        val normalizedTargets = items.groupBy { normalize(it.targetName) }
        val duplicateConflicts = mutableMapOf<String, String>()
        val positionByDocumentId = items.mapIndexed { index, item ->
            item.source.documentId to index + 1
        }.toMap()
        normalizedTargets.values.filter { it.size > 1 }.forEach { group ->
            val positions = group.map { item ->
                positionByDocumentId.getValue(item.source.documentId)
            }
            group.forEach { item ->
                val ownPosition = positionByDocumentId.getValue(item.source.documentId)
                val otherPositions = positions
                    .filter { it != ownPosition }
                    .joinToString("、")
                duplicateConflicts[item.source.documentId] =
                    "新文件名与第 $otherPositions 个文件重复"
            }
        }

        val itemByDocumentId = items.associateBy { it.source.documentId }
        val sourceByCurrentName = sources.associateBy { normalize(it.displayName) }
        val existingNameCounts = allChildNames
            .groupingBy { normalize(it) }
            .eachCount()

        val itemsWithConflicts = items.map { item ->
            val duplicateConflict = duplicateConflicts[item.source.documentId]
            if (duplicateConflict != null) {
                return@map item.copy(conflict = duplicateConflict)
            }

            if (item.targetName == item.source.displayName) {
                return@map item
            }

            val targetKey = normalize(item.targetName)
            val matchingNameCount = existingNameCounts[targetKey] ?: 0
            if (matchingNameCount > 1) {
                return@map item.copy(
                    conflict = "当前文件夹中存在多个仅大小写不同的同名项目",
                )
            }
            if (matchingNameCount == 0) {
                return@map item
            }

            if (targetKey == normalize(item.source.displayName)) {
                // Case-only rename of this same file.
                return@map item
            }

            val owner = sourceByCurrentName[targetKey]
            if (owner == null) {
                item.copy(conflict = "当前文件夹中已存在同名项目")
            } else {
                val ownerTarget = itemByDocumentId[owner.documentId]?.targetName
                    ?: owner.displayName
                if (ownerTarget != owner.displayName) {
                    // That other file is moving away and will be staged first.
                    item
                } else {
                    item.copy(conflict = "目标名称与文件夹中保留的文件重名")
                }
            }
        }

        return RenamePlan(
            items = itemsWithConflicts,
            errors = errors.distinct(),
        )
    }

    fun normalize(name: String): String = name.lowercase(Locale.ROOT)

    private fun parseBigInteger(value: String): BigInteger? {
        return try {
            value.trim().takeIf { it.isNotEmpty() }?.toBigInteger()
        } catch (_: NumberFormatException) {
            null
        }
    }
}
