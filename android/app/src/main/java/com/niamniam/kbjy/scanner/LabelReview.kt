package com.niamniam.kbjy.scanner

enum class LabelField { BASIS, CALORIES, PROTEIN, FAT, CARBS }
internal enum class IssueReason { MISSING, CONFLICT, RANGE }
internal data class LabelIssue(val field: LabelField, val reason: IssueReason)

internal fun reviewLabel(label: ParsedLabel): Set<LabelIssue> = buildSet {
    fun checkField(field: LabelField, value: Double?) {
        val reason = when {
            field in label.conflicts -> IssueReason.CONFLICT
            value == null -> IssueReason.MISSING
            !value.isFinite() || value < 0 -> IssueReason.RANGE
            label.basis == LabelBasis.PER_100_GRAMS && field != LabelField.CALORIES && value > 100 -> IssueReason.RANGE
            else -> return
        }
        add(LabelIssue(field, reason))
    }
    if (label.basis == null) {
        add(LabelIssue(LabelField.BASIS, if (LabelField.BASIS in label.conflicts) IssueReason.CONFLICT else IssueReason.MISSING))
    }
    checkField(LabelField.CALORIES, label.calories)
    checkField(LabelField.PROTEIN, label.protein)
    checkField(LabelField.FAT, label.fat)
    checkField(LabelField.CARBS, label.carbs)
}
