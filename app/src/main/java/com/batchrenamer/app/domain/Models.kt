package com.batchrenamer.app.domain

/** One file in the selected folder, reduced to what the planner needs. */
data class PlanSource(
    val documentId: String,
    val displayName: String,
)

enum class SortOrder {
    ORIGINAL,
    NAME_ASC,
    NAME_DESC,
}

enum class NamingPreset {
    PURE_NUMBER,
    CUSTOM_PREFIX,
    FIXED_DIGITS,
}

data class NamingSettings(
    val prefix: String = "",
    val startNumber: String = "1",
    val step: String = "1",
    val digits: String = "0",
    val keepExtension: Boolean = true,
)

data class RenamePlanItem(
    val source: PlanSource,
    val targetName: String,
    val conflict: String? = null,
) {
    val isNoOp: Boolean
        get() = source.displayName == targetName
}

data class RenamePlan(
    val items: List<RenamePlanItem> = emptyList(),
    val errors: List<String> = emptyList(),
) {
    val conflictCount: Int
        get() = items.count { it.conflict != null }

    val canExecute: Boolean
        get() = items.isNotEmpty() && errors.isEmpty() && conflictCount == 0

    val changedCount: Int
        get() = items.count { !it.isNoOp }
}
