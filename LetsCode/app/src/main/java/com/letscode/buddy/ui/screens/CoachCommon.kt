package com.letscode.buddy.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.letscode.buddy.core.CoachLogic
import com.letscode.buddy.ui.components.BuddyMarkdown
import com.letscode.buddy.ui.components.CircleIconButton
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.theme.JetBrainsMono

/** Shared scrollable shell for every coach tool screen. */
@Composable
internal fun CoachScaffold(
    title: String,
    overline: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = onBack)
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircleIconButton(Icons.Rounded.Close, "Close $title", onBack)
            Column(Modifier.weight(1f)) {
                Overline(overline, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            }
        }
        content()
    }
}

/** Exact general-AI label required on every AI answer that is not from the handbook. */
@Composable
internal fun GeneralAiFooter(engine: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (!engine.isNullOrBlank()) {
            Text(
                "General AI \u00b7 $engine",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = "Not from your handbook \u2014 this is a general AI answer.",
            style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun FallbackFooter(label: String = "Built-in plan \u00b7 works offline, no AI or handbook needed.") {
    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Renders a Markdown result card, with the right AI/fallback label underneath. */
@Composable
internal fun CoachResultCard(
    text: String,
    engine: String? = null,
    isAi: Boolean = false,
    pending: Boolean = false,
    pendingLabel: String = "Buddy is thinking\u2026",
    onCopy: (() -> Unit)? = null,
    footerLabel: String = "Built-in plan \u00b7 works offline, no AI or handbook needed.",
) {
    if (text.isNotBlank() || pending) {
        SurfaceCard(
            padding = PaddingValues(16.dp),
            borderColor = (if (isAi) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline).copy(alpha = if (isAi) 0.4f else 0.4f),
        ) {
            if (pending) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(pendingLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }
                if (text.isNotBlank()) Spacer(Modifier.height(10.dp))
            }
            if (text.isNotBlank()) {
                BuddyMarkdown(
                    text = text,
                    color = MaterialTheme.colorScheme.onSurface,
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
            }
            if (!pending && text.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                if (isAi) GeneralAiFooter(engine) else FallbackFooter(footerLabel)
            }
        }
    }
}

@Composable
internal fun CoachErrorCard(message: String) {
    SurfaceCard(
        padding = PaddingValues(12.dp),
        borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
    ) {
        Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun CoachHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun CoachChipRow(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        options.forEach { option ->
            val isSel = option == selected
            val label = when (option) {
                CoachLogic.SKILL_SOME -> "Some exp."
                CoachLogic.SKILL_EXPERIENCED -> "Pro"
                else -> option
            }
            SurfaceCard(
                onClick = { onSelect(option) },
                padding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                borderColor = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                color = if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium, fontSize = 12.sp),
                    color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
        }
    }
}
