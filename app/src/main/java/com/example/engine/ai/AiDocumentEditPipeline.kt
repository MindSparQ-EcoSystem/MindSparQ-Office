package com.example.engine.ai

import org.json.JSONObject

/**
 * AI-002: Safe, structured, schema-validated AI Document Editing Pipeline.
 *
 * Security & Fidelity Guarantees:
 * 1. Original document is strictly read-only and never overwritten by AI.
 * 2. AI output must parse into strict version-1 JSON operations (unknown ops fail closed).
 * 3. Every plan generates an in-memory before/after diff preview before anything mutates.
 * 4. Explicit user approval (`approveAndApply`) is mandatory before a new version is committed.
 * 5. Every applied edit records an immutable rollback snapshot.
 */
sealed interface AiEditOperation {
    val reason: String

    data class ReplaceParagraph(
        val paragraphIndex: Int,
        val newText: String,
        override val reason: String
    ) : AiEditOperation

    data class InsertParagraphAfter(
        val afterIndex: Int, // -1 inserts at index 0
        val text: String,
        override val reason: String
    ) : AiEditOperation

    data class DeleteParagraph(
        val paragraphIndex: Int,
        override val reason: String
    ) : AiEditOperation

    data class ReplaceTextExact(
        val find: String,
        val replaceWith: String,
        val replaceAll: Boolean = false,
        override val reason: String
    ) : AiEditOperation
}

data class AiEditPlan(
    val schemaVersion: Int,
    val summary: String,
    val operations: List<AiEditOperation>
)

enum class DiffChangeType { UNCHANGED, MODIFIED, INSERTED, DELETED }

data class ParagraphDiffItem(
    val changeType: DiffChangeType,
    val originalIndex: Int?,
    val beforeText: String?,
    val afterText: String?
)

data class AiDocumentDiffPreview(
    val plan: AiEditPlan,
    val originalParagraphs: List<String>,
    val proposedParagraphs: List<String>,
    val items: List<ParagraphDiffItem>
) {
    val modifiedCount: Int get() = items.count { it.changeType == DiffChangeType.MODIFIED }
    val insertedCount: Int get() = items.count { it.changeType == DiffChangeType.INSERTED }
    val deletedCount: Int get() = items.count { it.changeType == DiffChangeType.DELETED }
    val hasChanges: Boolean get() = originalParagraphs != proposedParagraphs
}

data class DocumentVersionSnapshot(
    val versionNumber: Int,
    val paragraphs: List<String>,
    val changeSummary: String,
    val timestampMs: Long = System.currentTimeMillis()
)

class AiEditValidationException(message: String) : IllegalArgumentException(message)

object AiEditPlanValidator {
    const val SUPPORTED_SCHEMA_VERSION = 1
    const val MAX_OPERATIONS_PER_PLAN = 50
    const val MAX_OPERATION_TEXT_CHARS = 20_000

    /**
     * Parses and strictly validates an AI-generated JSON edit plan.
     * Fails closed on malformed JSON, unsupported schema versions, unknown operation types,
     * oversized payloads, or invalid target bounds.
     */
    fun parseAndValidate(rawModelOutput: String): AiEditPlan {
        val cleanedJson = extractJsonObject(rawModelOutput)
        val root = try {
            JSONObject(cleanedJson)
        } catch (e: Exception) {
            throw AiEditValidationException("AI edit plan is not valid JSON: ${e.message}")
        }

        val version = root.optInt("version", -1)
        if (version != SUPPORTED_SCHEMA_VERSION) {
            throw AiEditValidationException("Unsupported AI edit plan schema version: $version")
        }

        val summary = root.optString("summary", "").trim()
        if (summary.isBlank()) {
            throw AiEditValidationException("AI edit plan must include a non-empty summary.")
        }

        val opsArray = root.optJSONArray("operations")
            ?: throw AiEditValidationException("AI edit plan missing 'operations' array.")
        if (opsArray.length() == 0) {
            throw AiEditValidationException("AI edit plan contains zero operations.")
        }
        if (opsArray.length() > MAX_OPERATIONS_PER_PLAN) {
            throw AiEditValidationException(
                "AI edit plan exceeds maximum safe operation count ($MAX_OPERATIONS_PER_PLAN)."
            )
        }

        val operations = mutableListOf<AiEditOperation>()
        for (i in 0 until opsArray.length()) {
            val opObj = opsArray.optJSONObject(i)
                ?: throw AiEditValidationException("Operation #$i is not a JSON object.")
            val type = opObj.optString("type", "").trim()
            val reason = opObj.optString("reason", "").trim().ifBlank { "AI suggested edit" }

            val op = when (type) {
                "replace_paragraph" -> {
                    val idx = opObj.optInt("paragraphIndex", -1)
                    if (idx < 0) throw AiEditValidationException("Operation #$i invalid paragraphIndex: $idx")
                    if (!opObj.has("newText")) throw AiEditValidationException("Operation #$i missing newText.")
                    val newText = opObj.getString("newText")
                    requireBoundedText(newText, i)
                    AiEditOperation.ReplaceParagraph(idx, newText, reason)
                }

                "insert_paragraph_after" -> {
                    val afterIdx = opObj.optInt("afterIndex", Int.MIN_VALUE)
                    if (afterIdx < -1) {
                        throw AiEditValidationException("Operation #$i invalid afterIndex: $afterIdx")
                    }
                    if (!opObj.has("text")) throw AiEditValidationException("Operation #$i missing text.")
                    val text = opObj.getString("text")
                    requireBoundedText(text, i)
                    AiEditOperation.InsertParagraphAfter(afterIdx, text, reason)
                }

                "delete_paragraph" -> {
                    val idx = opObj.optInt("paragraphIndex", -1)
                    if (idx < 0) throw AiEditValidationException("Operation #$i invalid paragraphIndex: $idx")
                    AiEditOperation.DeleteParagraph(idx, reason)
                }

                "replace_text_exact" -> {
                    val find = opObj.optString("find", "")
                    if (find.isEmpty()) throw AiEditValidationException("Operation #$i 'find' must not be empty.")
                    val replaceWith = opObj.optString("replaceWith", "")
                    requireBoundedText(replaceWith, i)
                    val replaceAll = opObj.optBoolean("replaceAll", false)
                    AiEditOperation.ReplaceTextExact(find, replaceWith, replaceAll, reason)
                }

                else -> throw AiEditValidationException("Unsupported or disallowed operation type: '$type'")
            }
            operations.add(op)
        }

        return AiEditPlan(
            schemaVersion = version,
            summary = summary,
            operations = operations
        )
    }

    private fun requireBoundedText(text: String, opIndex: Int) {
        if (text.length > MAX_OPERATION_TEXT_CHARS) {
            throw AiEditValidationException(
                "Operation #$opIndex text exceeds max safe length ($MAX_OPERATION_TEXT_CHARS chars)."
            )
        }
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        val fenced = Regex("```(?:json)?\\s*(\\{[\\s\\S]*\\})\\s*```").find(trimmed)
        if (fenced != null) return fenced.groupValues[1].trim()
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            return trimmed.substring(firstBrace, lastBrace + 1)
        }
        return trimmed
    }
}

object AiDocumentDiffEngine {

    /**
     * Simulates [plan] purely in memory against [originalParagraphs] without mutating inputs,
     * returning a structured before/after diff preview for explicit user approval.
     */
    fun preview(
        originalParagraphs: List<String>,
        plan: AiEditPlan
    ): AiDocumentDiffPreview {
        // Track each paragraph with its original index (null for newly inserted paragraphs)
        val working = originalParagraphs.mapIndexed { idx, text -> idx as Int? to text }.toMutableList()
        val deletedItems = mutableListOf<Pair<Int, String>>()

        for (op in plan.operations) {
            when (op) {
                is AiEditOperation.ReplaceParagraph -> {
                    if (op.paragraphIndex !in working.indices) {
                        throw AiEditValidationException(
                            "replace_paragraph index ${op.paragraphIndex} out of bounds (size=${working.size})."
                        )
                    }
                    val origIdx = working[op.paragraphIndex].first
                    working[op.paragraphIndex] = origIdx to op.newText
                }

                is AiEditOperation.InsertParagraphAfter -> {
                    if (op.afterIndex < -1 || op.afterIndex >= working.size) {
                        throw AiEditValidationException(
                            "insert_paragraph_after index ${op.afterIndex} out of bounds (size=${working.size})."
                        )
                    }
                    working.add(op.afterIndex + 1, null to op.text)
                }

                is AiEditOperation.DeleteParagraph -> {
                    if (op.paragraphIndex !in working.indices) {
                        throw AiEditValidationException(
                            "delete_paragraph index ${op.paragraphIndex} out of bounds (size=${working.size})."
                        )
                    }
                    val removed = working.removeAt(op.paragraphIndex)
                    if (removed.first != null) {
                        deletedItems.add(removed.first!! to originalParagraphs[removed.first!!])
                    }
                }

                is AiEditOperation.ReplaceTextExact -> {
                    var matchedAny = false
                    for (i in working.indices) {
                        val current = working[i].second
                        if (current.contains(op.find)) {
                            val updated = if (op.replaceAll) {
                                current.replace(op.find, op.replaceWith)
                            } else {
                                current.replaceFirst(op.find, op.replaceWith)
                            }
                            working[i] = working[i].first to updated
                            matchedAny = true
                            if (!op.replaceAll) break
                        }
                    }
                    if (!matchedAny) {
                        throw AiEditValidationException(
                            "replace_text_exact could not find target text '${op.find.take(40)}'."
                        )
                    }
                }
            }
        }

        val items = mutableListOf<ParagraphDiffItem>()
        deletedItems.forEach { (origIdx, oldText) ->
            items.add(
                ParagraphDiffItem(
                    changeType = DiffChangeType.DELETED,
                    originalIndex = origIdx,
                    beforeText = oldText,
                    afterText = null
                )
            )
        }
        working.forEach { (origIdx, newText) ->
            if (origIdx == null) {
                items.add(
                    ParagraphDiffItem(
                        changeType = DiffChangeType.INSERTED,
                        originalIndex = null,
                        beforeText = null,
                        afterText = newText
                    )
                )
            } else {
                val oldText = originalParagraphs[origIdx]
                items.add(
                    ParagraphDiffItem(
                        changeType = if (oldText == newText) DiffChangeType.UNCHANGED else DiffChangeType.MODIFIED,
                        originalIndex = origIdx,
                        beforeText = oldText,
                        afterText = newText
                    )
                )
            }
        }

        return AiDocumentDiffPreview(
            plan = plan,
            originalParagraphs = originalParagraphs.toList(),
            proposedParagraphs = working.map { it.second },
            items = items
        )
    }
}

/**
 * Transactional AI Edit Session Controller enforcing:
 * Read-Only Original -> Proposed Diff Preview -> Explicit User Approval -> New Version + Rollback.
 */
class AiDocumentEditSessionController(
    originalParagraphs: List<String>
) {
    /** Immutable original document snapshot — never modified by AI operations. */
    val originalSnapshot: DocumentVersionSnapshot = DocumentVersionSnapshot(
        versionNumber = 0,
        paragraphs = originalParagraphs.toList(),
        changeSummary = "Original document"
    )

    private val history: MutableList<DocumentVersionSnapshot> = mutableListOf(originalSnapshot)
    var pendingPreview: AiDocumentDiffPreview? = null
        private set

    val currentSnapshot: DocumentVersionSnapshot get() = history.last()
    val canRollback: Boolean get() = history.size > 1
    val versionCount: Int get() = history.size

    /**
     * Parses, validates, and builds a diff preview against [currentSnapshot] WITHOUT applying it.
     */
    fun proposeFromAiJson(rawAiJson: String): AiDocumentDiffPreview {
        val plan = AiEditPlanValidator.parseAndValidate(rawAiJson)
        val preview = AiDocumentDiffEngine.preview(currentSnapshot.paragraphs, plan)
        pendingPreview = preview
        return preview
    }

    /**
     * Rejects and discards the pending AI edit preview with zero changes to the document.
     */
    fun rejectPendingEdit() {
        pendingPreview = null
    }

    /**
     * Explicitly approves and commits the pending preview as a brand-new document version.
     * Throws if no validated preview is awaiting approval.
     */
    fun approveAndApplyPendingEdit(): DocumentVersionSnapshot {
        val preview = pendingPreview
            ?: throw IllegalStateException("No validated AI edit preview is awaiting approval.")
        val nextVersion = DocumentVersionSnapshot(
            versionNumber = currentSnapshot.versionNumber + 1,
            paragraphs = preview.proposedParagraphs.toList(),
            changeSummary = preview.plan.summary
        )
        history.add(nextVersion)
        pendingPreview = null
        return nextVersion
    }

    /**
     * Rolls back the last approved AI edit, restoring the exact previous document snapshot.
     */
    fun rollbackLastEdit(): DocumentVersionSnapshot {
        if (!canRollback) {
            throw IllegalStateException("Already at original document version; nothing to roll back.")
        }
        pendingPreview = null
        history.removeAt(history.lastIndex)
        return currentSnapshot
    }
}
