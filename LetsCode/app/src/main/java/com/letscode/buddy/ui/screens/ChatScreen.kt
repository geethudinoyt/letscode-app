package com.letscode.buddy.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letscode.buddy.agent.BuddyAgent
import com.letscode.buddy.ai.BuddyModels
import com.letscode.buddy.ai.BuddyEngine
import com.letscode.buddy.ai.ModelState
import com.letscode.buddy.ai.Prompting
import com.letscode.buddy.ai.TextGuard
import com.letscode.buddy.data.AppSettings
import com.letscode.buddy.data.db.AsyncQuestionEntity
import com.letscode.buddy.data.db.DocumentEntity
import com.letscode.buddy.data.db.MessageEntity
import com.letscode.buddy.ui.AppViewModel
import com.letscode.buddy.ui.ChatViewModel
import com.letscode.buddy.ui.components.BuddyMarkdown
import com.letscode.buddy.ui.components.BuddyOrb
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.CircleIconButton
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.OrbMode
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.components.TypingDots
import com.letscode.buddy.ui.theme.JetBrainsMono

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    chatVm: ChatViewModel,
    appVm: AppViewModel,
    doc: DocumentEntity?,
    settings: AppSettings,
    onOpenDocs: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val messages by chatVm.messages.collectAsStateWithLifecycle()
    val pendingQuestions by chatVm.pendingQuestions.collectAsStateWithLifecycle()
    val gen by chatVm.gen.collectAsStateWithLifecycle()
    val queued by chatVm.queuedQuestion.collectAsStateWithLifecycle()
    val citation by chatVm.citation.collectAsStateWithLifecycle()
    val modelState by appVm.modelState.collectAsStateWithLifecycle()

    // Source passage dialog for a tapped citation pill ("p.3").
    citation?.let { c ->
        AlertDialog(
            onDismissRequest = { chatVm.closeCitation() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.MenuBook, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text("Page ${c.page}", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                }
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        c.docTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        c.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "This is the handbook passage Buddy used to ground the answer.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { chatVm.closeCitation() }) {
                    Text("Close", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            },
        )
    }

    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    val chatModel = BuddyModels.byId(settings.modelId)

    // Consume a question queued from elsewhere (Home "Ask Buddy" bar or shortcuts).
    // Works with or without a handbook — general questions are answered by AI too.
    LaunchedEffect(queued) {
        val q = queued ?: return@LaunchedEffect
        chatVm.consumeQueued()
        if (!gen.generating) chatVm.send(q)
    }

    // Keep the latest message / streamed token in view.
    LaunchedEffect(messages.size, gen.streamingText.length, gen.generating) {
        val count = listState.layoutInfo.totalItemsCount
        if (count > 0) runCatching { listState.animateScrollToItem(count - 1) }
    }

    fun submit(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || gen.generating) return
        draft = ""
        keyboard?.hide()
        chatVm.send(clean)
    }

    Column(Modifier.fillMaxSize()) {
        // ------------------------------------------------------------ header
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Overline(
                    if (doc != null) "Buddy chat \u00b7 handbook" else "Buddy chat \u00b7 general AI",
                    color = MaterialTheme.colorScheme.secondary,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = doc?.title
                        ?.replace("Official Handbook", "Handbook")
                        ?.let { if (it.length > 24) it.take(22).trimEnd() + "\u2026" else it }
                        ?: "Ask Buddy",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            CircleIconButton(
                icon = Icons.Rounded.PhoneInTalk,
                contentDescription = "Call Buddy",
                onClick = { appVm.callMeNow() },
                tint = MaterialTheme.colorScheme.primary,
                container = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            )
            if (messages.isNotEmpty()) {
                CircleIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "New chat",
                    onClick = { chatVm.newChat() },
                )
            }
        }

        // ------------------------------------------------------------ model notice
        if (modelState !is ModelState.Ready && doc != null && settings.workerUrl.isBlank()) {
            SurfaceCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                padding = PaddingValues(14.dp),
                borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            when (val ms = modelState) {
                                is ModelState.Downloading -> "Downloading Buddy's brain · ${(ms.fraction * 100).toInt()}%"
                                is ModelState.Error -> "Download paused · ${(ms.downloaded * 100 / chatModel.expectedBytes).toInt()}%"
                                else -> "Buddy needs its on-device brain to answer"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "${chatModel.name} · ${chatModel.sizeLabel} · one-time download (or turn on Cloud AI in Settings)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (modelState !is ModelState.Downloading) {
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable(onClick = onOpenSettings)
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        ) {
                            Text("Get it", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // ------------------------------------------------------------ messages
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty() && pendingQuestions.isEmpty() && !gen.generating) {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    BuddyOrb(size = 104.dp, mode = OrbMode.IDLE)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        if (doc == null) "Ask anything \u2014 or put me to work" else "What do you want to know?",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (doc == null) {
                            "Ask anything, or give Buddy a job. General answers work without a handbook \u2014 load one for page-cited event rules."
                        } else {
                            "Answers come from \u201c${doc.title.take(34)}\u201d with page citations. Ask anything else and Buddy uses general AI."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(18.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BuddyAgent.suggestions.forEach { q ->
                            SuggestionChip(q) { submit(q) }
                        }
                        if (doc != null) {
                            BuddyEngine.suggestions(doc.title).take(3).forEach { q ->
                                SuggestionChip(q) { submit(q) }
                            }
                        } else {
                            // General-knowledge starters: answered by AI even with no handbook loaded.
                            BuddyEngine.generalSuggestions.forEach { q ->
                                SuggestionChip(q) { submit(q) }
                            }
                        }
                    }
                    if (doc == null) {
                        Spacer(Modifier.height(14.dp))
                        GhostButton(
                            text = "Load a handbook for cited answers",
                            onClick = onOpenDocs,
                            icon = Icons.Rounded.MenuBook,
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(messages, key = { it.id }) { msg ->
                        if (msg.role == "user") UserBubble(msg.content) else AssistantBubble(message = msg, onCitation = { chatVm.openCitation(it) })
                    }
                    items(pendingQuestions, key = { "async-${it.id}" }) { q ->
                        AsyncQuestionCard(
                            q = q,
                            onRetry = { chatVm.retryAsync(q) },
                            onDismiss = { chatVm.dismissAsync(q) },
                        )
                    }
                    if (gen.generating && gen.streamingText.isEmpty()) {
                        item(key = "agent-thinking") {
                            AssistantBubble(
                                streamingText = "",
                                streaming = true,
                                onStop = { chatVm.stop() },
                            )
                        }
                    }
                    if (gen.generating && gen.streamingText.isNotEmpty()) {
                        item(key = "streaming") {
                            val streaming = TextGuard.trim(Prompting.cleanOutput(gen.streamingText)).trim()
                            AssistantBubble(
                                streamingText = streaming,
                                streaming = true,
                                onStop = { chatVm.stop() },
                            )
                        }
                    }
                    gen.error?.let { err ->
                        item(key = "error") {
                            SurfaceCard(
                                padding = PaddingValues(14.dp),
                                borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.5f),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(err, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                                    CircleIconButton(Icons.Rounded.Close, "Dismiss", { chatVm.dismissError() }, size = 32.dp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // ------------------------------------------------------------ composer
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BuddyTextField(
                value = draft,
                onValueChange = { draft = it.take(400) },
                modifier = Modifier.weight(1f),
                placeholder = "Ask anything or give a command\u2026",
                maxLines = 4,
                shape = RoundedCornerShape(22.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit(draft) }),
            )
            val active = draft.isNotBlank() && !gen.generating
            val busy = gen.generating
            Box(
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            busy -> MaterialTheme.colorScheme.error
                            active -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                    )
                    .clickable(enabled = active || busy) {
                        if (busy) chatVm.stop() else submit(draft)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (busy) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                    contentDescription = if (busy) "Stop" else "Send",
                    tint = when {
                        busy -> MaterialTheme.colorScheme.onError
                        active -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun AsyncQuestionCard(
    q: AsyncQuestionEntity,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val pending = q.status == "pending"
    SurfaceCard(
        padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        borderColor = if (pending) MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (pending) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(top = 2.dp).size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.secondary,
                )
            } else {
                Icon(
                    Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 2.dp).size(20.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    if (pending) "Answering in the background" else "Couldn't answer this yet",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "\u201c${q.question.take(130)}\u201d",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (pending) {
                        "I'll answer as soon as a connection or offline model is available and notify you. Keep using the app \u2014 the cited answer will appear here too."
                    } else {
                        q.error.ifBlank { "Something got in the way. Tap Retry to ask again." }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!pending) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GhostButton(text = "Retry", onClick = onRetry, icon = Icons.Rounded.Refresh)
                        GhostButton(text = "Dismiss", onClick = onDismiss, icon = Icons.Rounded.Close)
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionChip(text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun UserBubble(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.86f),
                        ),
                    ),
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun AssistantBubble(
    message: MessageEntity? = null,
    streamingText: String = "",
    streaming: Boolean = false,
    onStop: (() -> Unit)? = null,
    onCitation: (Int) -> Unit = {},
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        BuddyOrb(size = 34.dp, mode = if (streaming) OrbMode.THINKING else OrbMode.IDLE)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            SurfaceCard(
                padding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
                shape = RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                if (streaming) {
                    if (streamingText.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TypingDots()
                            Text("Reading your handbook…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        BuddyMarkdown(text = streamingText)
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TypingDots()
                            if (onStop != null) {
                                Text(
                                    "Stop",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.clip(CircleShape).clickable(onClick = onStop).padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                } else if (message != null) {
                    BuddyMarkdown(text = message.content)
                    val cites = message.citationList()
                    if (cites.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "SOURCES",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            cites.forEach { page ->
                                Pill(
                                    text = "p.$page",
                                    icon = Icons.Rounded.MenuBook,
                                    tint = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { onCitation(page) }
                                        .semantics { contentDescription = "Open source on page $page" },
                                )
                            }
                        }
                    }
                }
            }
            val clipboard = LocalClipboardManager.current
            val context = LocalContext.current
            AnimatedVisibility(visible = !streaming && message != null) {
                val label = when {
                    message == null -> ""
                    message.engine == "Buddy Agent" -> "Buddy Agent \u00b7 done on this phone"
                    message.content.startsWith("I couldn't find that") -> "Not in your handbook \u00b7 ask it as a general question"
                    message.citations.isBlank() && message.engine.isNotBlank() -> "General answer \u00b7 ${message.engine}"
                    message.engine.isNotBlank() -> "Answer by ${message.engine} \u00b7 citations verified"
                    else -> "On-device answer \u00b7 grounded in your document"
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 6.dp, top = 5.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.2.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (message != null) {
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .clickable {
                                    clipboard.setText(AnnotatedString(message.content))
                                    Toast.makeText(context, "Copied answer", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = "Copy answer",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                "Copy",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.2.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(18.dp))
    }
}
