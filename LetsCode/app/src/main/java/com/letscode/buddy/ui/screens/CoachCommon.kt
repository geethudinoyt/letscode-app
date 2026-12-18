package com.letscode.buddy.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.letscode.buddy.core.CoachLogic
import com.letscode.buddy.ui.components.BuddyMarkdown
import com.letscode.buddy.ui.components.CircleIconButton
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.theme.JetBrainsMono
import kotlinx.coroutines.delay

/** Shared scrollable shell for every coach tool / HQ overlay screen. */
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
            .padding(horizontal = 20.dp)
            .padding(top = 10.dp),
    ) {
        // Keep the Back arrow and title pinned; only the coach content below scrolls.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        ) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Overline(overline, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(1.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                )
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

/** Segmented pill tabs used to split long screens into digestible modes. */
@Composable
internal fun CoachSegmentedTabs(
    tabs: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    SurfaceCard(
        modifier = modifier.fillMaxWidth(),
        padding = PaddingValues(4.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            tabs.forEachIndexed { index, label ->
                val active = index == selected
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { onSelect(index) }
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 13.sp,
                        ),
                        color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Circular progress ring used by the progress mirror, panic mode and Home. */
@Composable
internal fun ProgressRing(
    percent: Int,
    size: Dp = 88.dp,
    stroke: Dp = 8.dp,
    trackColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surfaceVariant,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.tertiary,
    label: String? = null,
) {
    val clamped = percent.coerceIn(0, 100)
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val strokePx = stroke.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * clamped / 100f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "$clamped%",
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (label != null) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

/** Exact general-AI label required on every AI answer that is not from the handbook. */
@Composable
internal fun GeneralAiFooter(engine: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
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

/**
 * Renders a Markdown result card with a clear Built-in / AI badge, a copy action when provided,
 * and automatic scroll-into-view the first time a result appears.
 */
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
    if (text.isBlank() && !pending) return
    val reveal = remember { BringIntoViewRequester() }
    LaunchedEffect(text.isNotBlank()) {
        if (text.isNotBlank()) {
            delay(140)
            runCatching { reveal.bringIntoView() }
        }
    }
    SurfaceCard(
        modifier = Modifier.bringIntoViewRequester(reveal),
        padding = PaddingValues(18.dp),
        borderColor = (if (isAi) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline).copy(alpha = if (isAi) 0.45f else 0.35f),
    ) {
        if (pending) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(pendingLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
            if (text.isNotBlank()) Spacer(Modifier.height(10.dp))
        }
        if (text.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(
                    text = if (isAi) "AI GENERATED" else "BUILT-IN",
                    tint = if (isAi) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    container = (if (isAi) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary).copy(alpha = 0.14f),
                )
                Spacer(Modifier.weight(1f))
                if (onCopy != null && !pending) {
                    Text(
                        "Copy",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onCopy)
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            BuddyMarkdown(
                text = text,
                color = MaterialTheme.colorScheme.onSurface,
                textStyle = MaterialTheme.typography.bodyMedium,
            )
        }
        if (!pending && text.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            if (isAi) GeneralAiFooter(engine) else FallbackFooter(footerLabel)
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
                shape = RoundedCornerShape(14.dp),
                borderColor = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                color = if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer,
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
