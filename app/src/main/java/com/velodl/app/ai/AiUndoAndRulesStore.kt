package com.velodl.app.ai

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class RenameUndoEntry(
    val oldUriString: String,
    val newUriString: String,
    val oldName: String,
    val newName: String,
    val oldFolder: String,
    val newFolder: String,
    val oldArabicTitle: String = "",
    val srtOldPath: String? = null,
    val srtNewPath: String? = null
)

@Serializable
data class RenameUndoBatch(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val createdAt: Long = System.currentTimeMillis(),
    val entries: List<RenameUndoEntry>
)

@Serializable
data class OrganizationRule(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Persists:
 * 1) Rollback batches for physical file renames/moves so any bulk AI change can be undone in one tap.
 * 2) User organization rules learned from chat (e.g. "أي فيديو فيه 第 أو 季 ضعه في مجلد مسلسلات صينية").
 */
class AiUndoAndRulesStore(context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val undoFile = File(context.filesDir, "ai_rename_undo.json")
    private val rulesFile = File(context.filesDir, "ai_org_rules.json")

    private val _undoHistory = MutableStateFlow(loadUndo())
    val undoHistory: StateFlow<List<RenameUndoBatch>> = _undoHistory.asStateFlow()

    private val _rules = MutableStateFlow(loadRules())
    val rules: StateFlow<List<OrganizationRule>> = _rules.asStateFlow()

    @Synchronized
    fun pushUndoBatch(label: String, entries: List<RenameUndoEntry>) {
        if (entries.isEmpty()) return
        val batch = RenameUndoBatch(label = label, entries = entries)
        val next = (listOf(batch) + _undoHistory.value).take(20)
        _undoHistory.value = next
        runCatching { undoFile.writeText(json.encodeToString(next)) }
    }

    @Synchronized
    fun popLatestUndoBatch(): RenameUndoBatch? {
        val current = _undoHistory.value
        val latest = current.firstOrNull() ?: return null
        val next = current.drop(1)
        _undoHistory.value = next
        runCatching { undoFile.writeText(json.encodeToString(next)) }
        return latest
    }

    @Synchronized
    fun clearUndoHistory() {
        _undoHistory.value = emptyList()
        runCatching { undoFile.delete() }
    }

    @Synchronized
    fun addRule(rawText: String): OrganizationRule? {
        val clean = rawText.trim().take(240)
        if (clean.isBlank()) return null
        val existing = _rules.value.firstOrNull { it.text.equals(clean, ignoreCase = true) }
        if (existing != null) return existing
        val rule = OrganizationRule(text = clean)
        val next = (listOf(rule) + _rules.value).take(30)
        _rules.value = next
        runCatching { rulesFile.writeText(json.encodeToString(next)) }
        return rule
    }

    @Synchronized
    fun removeRule(id: String) {
        val next = _rules.value.filterNot { it.id == id }
        _rules.value = next
        runCatching { rulesFile.writeText(json.encodeToString(next)) }
    }

    fun formatRulesForPrompt(): String {
        val list = _rules.value
        if (list.isEmpty()) return "(لا توجد قواعد مخصصة محفوظة بعد)"
        return list.mapIndexed { idx, r -> "${idx + 1}. ${r.text}" }.joinToString("\n")
    }

    private fun loadUndo(): List<RenameUndoBatch> {
        if (!undoFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<RenameUndoBatch>>(undoFile.readText())
        }.getOrDefault(emptyList())
    }

    private fun loadRules(): List<OrganizationRule> {
        if (!rulesFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<OrganizationRule>>(rulesFile.readText())
        }.getOrDefault(emptyList())
    }
}
