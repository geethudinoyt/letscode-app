package com.letscode.buddy.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.letscode.buddy.core.HandbookHealth
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.data.db.DocumentEntity
import com.letscode.buddy.data.db.HandbookGapEntity
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.CircleIconButton
import com.letscode.buddy.ui.components.EmptyState
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard

@Composable
fun DocsScreen(
    docs: List<DocumentEntity>,
    activeDoc: DocumentEntity?,
    importing: Boolean,
    onImportUri: (android.net.Uri) -> Unit,
    onImportPasted: (String, String) -> Unit,
    onLoadSample: () -> Unit,
    onSetActive: (Long) -> Unit,
    onDelete: (DocumentEntity) -> Unit,
    onOpenChat: () -> Unit,
    health: HandbookHealth? = null,
    gaps: List<HandbookGapEntity> = emptyList(),
) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportUri(uri)
    }
    var showPaste by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<DocumentEntity?>(null) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 6.dp)) {
            Overline("Library", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(
                "Your handbooks",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Buddy reads only what's here and cites the page for every fact.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ------------------------------------------------------------ import actions
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PrimaryButton(
                text = "Import a PDF or text file",
                onClick = { picker.launch(arrayOf("application/pdf", "text/*")) },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.Add,
                enabled = !importing,
                loading = importing,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GhostButton(
                    text = "Paste text",
                    onClick = { showPaste = true },
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.ContentPaste,
                    enabled = !importing,
                )
                GhostButton(
                    text = "Load sample",
                    onClick = onLoadSample,
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.MenuBook,
                    enabled = !importing,
                )
            }
        }

        if (importing) {
            SurfaceCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                padding = PaddingValues(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    Text("Reading and indexing your document…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }

        if (docs.isEmpty()) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                EmptyState(
                    icon = Icons.Rounded.MenuBook,
                    title = "Nothing in your library yet",
                    body = "Add the hackathon handbook as a PDF or TXT, paste its text, or load the sample. Buddy splits it into passages, indexes them on-device, and answers with page numbers.\n\nNote: scanned image-only PDFs aren't supported — paste the text instead.",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val activeForCheck = activeDoc
                if (activeForCheck != null && health != null && docs.any { it.id == activeForCheck.id }) {
                    item(key = "health") {
                        HandbookHealthCard(
                            doc = activeForCheck,
                            health = health,
                            gaps = gaps,
                            onImportUpdated = { picker.launch(arrayOf("application/pdf", "text/*")) },
                        )
                    }
                }
                items(docs, key = { it.id }) { doc ->
                    val isActive = activeDoc?.id == doc.id
                    DocCard(
                        doc = doc,
                        isActive = isActive,
                        onAsk = onOpenChat,
                        onSetActive = { onSetActive(doc.id) },
                        onDelete = { pendingDelete = doc },
                    )
                }
                item(key = "hint") {
                    Text(
                        "Tip: PDFs with selectable text work best. Max 30 MB per file.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                    )
                }
            }
        }
    }

    // ------------------------------------------------------------ paste dialog
    if (showPaste) {
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPaste = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = {
                Text("Paste handbook text", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Got the handbook in an email or doc? Paste it and Buddy will index it like a file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    BuddyTextField(
                        value = title,
                        onValueChange = { title = it.take(60) },
                        placeholder = "Title (optional)",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    BuddyTextField(
                        value = body,
                        onValueChange = { body = it },
                        placeholder = "Paste the handbook text here…",
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = false,
                        minLines = 7,
                        maxLines = 10,
                        textStyle = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = body.trim().length >= 20,
                    onClick = {
                        showPaste = false
                        onImportPasted(title, body)
                    },
                ) {
                    Text("Add to library", color = if (body.trim().length >= 20) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPaste = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }

    // ------------------------------------------------------------ delete confirm
    pendingDelete?.let { victim ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Remove handbook?", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    "“${victim.title}” and its chats will be deleted from this phone. This can't be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    onDelete(victim)
                }) {
                    Text("Remove", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Keep it", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }
}

/**
 * Handbook completeness + freshness check: which must-have topics the active handbook covers,
 * what's missing, and recent questions the handbook couldn't answer (also sent to organizers).
 */
@Composable
private fun HandbookHealthCard(
    doc: DocumentEntity,
    health: HandbookHealth,
    gaps: List<HandbookGapEntity>,
    onImportUpdated: () -> Unit,
) {
    val tint = when {
        health.score >= 90 -> MaterialTheme.colorScheme.tertiary
        health.score >= 60 -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.error
    }
    SurfaceCard(padding = PaddingValues(16.dp), borderColor = tint.copy(alpha = 0.45f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(Icons.Rounded.CheckCircle, tint = tint, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Handbook health", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Pill("${health.score}%", tint = tint)
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "${health.statusLabel} \u00b7 imported ${TimeFmt.relative(health.updatedAt)} \u00b7 ${"%,d".format(health.wordCount)} words \u00b7 ${health.checks.size} topics checked",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (health.gaps.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Missing topics \u2014 add these to your handbook so Buddy can answer:",
                style = MaterialTheme.typography.labelMedium,
                color = tint,
            )
            Spacer(Modifier.height(4.dp))
            health.gaps.forEach { gap ->
                Text(
                    "\u2022 ${gap.label}: ${gap.hint}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Spacer(Modifier.height(8.dp))
            Text(
                "All must-have topics are covered: dates, submission, teams, judging, tracks & prizes, agenda, rules, venue and contacts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(10.dp))
        GhostButton(
            text = "Import updated handbook",
            onClick = onImportUpdated,
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Rounded.Add,
        )
        if (gaps.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Questions the handbook didn't answer (${gaps.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "Automatically shared with organizers so they know exactly what to update.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            gaps.take(4).forEach { g ->
                Text(
                    "\u2022 \u201c${g.question.take(96)}\u201d" + (if (g.count > 1) " \u00b7 asked ${g.count}\u00d7" else ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "“${doc.title.take(48)}” \u00b7 import a newer copy any time; the newest import becomes active and Buddy cites from it.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DocCard(
    doc: DocumentEntity,
    isActive: Boolean,
    onAsk: () -> Unit,
    onSetActive: () -> Unit,
    onDelete: () -> Unit,
) {
    SurfaceCard(
        padding = PaddingValues(16.dp),
        borderColor = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(
                icon = if (doc.kind == "PDF") Icons.Rounded.PictureAsPdf else Icons.Rounded.Description,
                tint = if (doc.kind == "PDF") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                size = 46.dp,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    doc.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "${doc.kind} · ${doc.pageCount} ${if (doc.kind == "PDF") "pages" else "sections"} · ${doc.chunkCount} passages · ${TimeFmt.relative(doc.addedAt)}",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.1.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(9.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (isActive) {
                        Pill(
                            text = "ACTIVE",
                            icon = Icons.Rounded.CheckCircle,
                            tint = MaterialTheme.colorScheme.primary,
                            container = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        )
                    } else {
                        Pill(
                            text = "SET ACTIVE",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            container = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    }
                    Pill(
                        text = "${"%,d".format(doc.charCount)} CHARS",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        container = Color.Transparent,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isActive) {
                GhostButton(
                    text = "Ask Buddy about this",
                    onClick = onAsk,
                    icon = Icons.Rounded.Forum,
                    tint = MaterialTheme.colorScheme.primary,
                    container = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                )
            } else {
                GhostButton(
                    text = "Set active",
                    onClick = onSetActive,
                    icon = Icons.Rounded.CheckCircle,
                )
            }
            Spacer(Modifier.weight(1f))
            CircleIconButton(
                icon = Icons.Rounded.Delete,
                contentDescription = "Remove ${doc.title}",
                onClick = onDelete,
                tint = MaterialTheme.colorScheme.error,
                container = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                size = 40.dp,
            )
        }
    }
}
