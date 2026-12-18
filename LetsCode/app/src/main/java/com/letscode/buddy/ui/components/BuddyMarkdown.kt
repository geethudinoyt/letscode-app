package com.letscode.buddy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.letscode.buddy.ui.theme.JetBrainsMono

/** Tiny markdown renderer built for Buddy's short, model-generated answers. */
private sealed interface MdBlock {
    data class Heading(val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val marker: String, val text: String) : MdBlock
    data class Code(val text: String) : MdBlock
}

private object MdParser {
    private val bulletRe = Regex("^\\s*[-*•]\\s+(.*)$")
    private val numberedRe = Regex("^\\s*(\\d+)[.)]\\s+(.*)$")
    private val headingRe = Regex("^\\s*#{1,6}\\s+(.*)$")

    fun blocks(src: String): List<MdBlock> {
        val out = mutableListOf<MdBlock>()
        val para = StringBuilder()
        val code = StringBuilder()
        var inCode = false
        fun flush() {
            if (para.isNotBlank()) {
                out += MdBlock.Paragraph(para.toString().trim())
                para.clear()
            }
        }
        fun flushCode() {
            if (code.isNotBlank()) out += MdBlock.Code(code.toString().trimEnd())
            code.clear()
        }
        for (raw in src.replace("\r\n", "\n").lines()) {
            val line = raw.trimEnd()
            if (line.trimStart().startsWith("```")) {
                if (inCode) {
                    flushCode()
                    inCode = false
                } else {
                    flush()
                    inCode = true
                }
                continue
            }
            if (inCode) {
                if (code.isNotEmpty()) code.append('\n')
                code.append(line)
                continue
            }
            val heading = headingRe.matchEntire(line)
            val bullet = bulletRe.matchEntire(line)
            val numbered = numberedRe.matchEntire(line)
            when {
                line.isBlank() -> flush()
                heading != null -> {
                    flush()
                    out += MdBlock.Heading(heading.groupValues[1].trim('*', ' '))
                }
                bullet != null -> {
                    flush()
                    out += MdBlock.Bullet("•", bullet.groupValues[1])
                }
                numbered != null -> {
                    flush()
                    out += MdBlock.Bullet(numbered.groupValues[1] + ".", numbered.groupValues[2])
                }
                else -> {
                    if (para.isNotEmpty()) para.append('\n')
                    para.append(line.trim())
                }
            }
        }
        if (inCode) flushCode() else flush()
        return out
    }
}

@Composable
fun BuddyMarkdown(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    accent: Color = MaterialTheme.colorScheme.primary,
) {
    val blocks = remember(text) { MdParser.blocks(text) }
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> Text(
                    text = remember(block.text, color, accent, codeBg) { inlineMd(block.text, color, accent, codeBg) },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                is MdBlock.Paragraph -> Text(
                    text = remember(block.text, color, accent, codeBg) { inlineMd(block.text, color, accent, codeBg) },
                    style = textStyle.copy(color = color),
                )
                is MdBlock.Bullet -> Row {
                    Text(
                        text = block.marker,
                        style = textStyle.copy(fontFamily = JetBrainsMono, color = accent, fontWeight = FontWeight.Bold),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = remember(block.text, color, accent, codeBg) { inlineMd(block.text, color, accent, codeBg) },
                        style = textStyle.copy(color = color),
                        modifier = Modifier.weight(1f),
                    )
                }
                is MdBlock.Code -> Text(
                    text = block.text,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMono,
                        color = color,
                        lineHeight = 18.sp,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(codeBg.copy(alpha = 0.85f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
    }
}

private val CITATION_LABEL = Regex("(?i)^(p\\.?|page|pg\\.?)\\s*\\d+$")

private fun inlineMd(src: String, color: Color, accent: Color, codeBg: Color): AnnotatedString = buildAnnotatedString {
    val plain = StringBuilder()
    fun flush() {
        if (plain.isNotEmpty()) {
            append(plain.toString())
            plain.clear()
        }
    }
    var i = 0
    while (i < src.length) {
        val c = src[i]
        if ((src.startsWith("**", i) || src.startsWith("__", i))) {
            val marker = src.substring(i, i + 2)
            val close = src.indexOf(marker, i + 2)
            if (close > i + 2) {
                flush()
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = color)) { append(src.substring(i + 2, close)) }
                i = close + 2
                continue
            }
        }
        if (c == '`') {
            val close = src.indexOf('`', i + 1)
            if (close > i + 1) {
                flush()
                withStyle(SpanStyle(fontFamily = JetBrainsMono, background = codeBg, color = accent)) {
                    append(" " + src.substring(i + 1, close) + " ")
                }
                i = close + 1
                continue
            }
        }
        if (c == '[') {
            val close = src.indexOf(']', i + 1)
            if (close > i + 1) {
                val inner = src.substring(i + 1, close)
                if (CITATION_LABEL.matches(inner.trim())) {
                    flush()
                    withStyle(
                        SpanStyle(
                            color = accent,
                            fontWeight = FontWeight.Bold,
                            background = accent.copy(alpha = 0.15f),
                            fontFamily = JetBrainsMono,
                        ),
                    ) { append(" ${inner.trim()} ") }
                    i = close + 1
                    continue
                }
                if (close + 1 < src.length && src[close + 1] == '(') {
                    val urlEnd = src.indexOf(')', close + 2)
                    if (urlEnd > 0) {
                        flush()
                        withStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline)) {
                            append(inner)
                        }
                        i = urlEnd + 1
                        continue
                    }
                }
            }
        }
        if ((c == '*' || c == '_') && i + 1 < src.length && !src[i + 1].isWhitespace() && src[i + 1] != c) {
            val close = src.indexOf(c, i + 1)
            val valid = close > i + 1 && !src[close - 1].isWhitespace() && (close + 1 >= src.length || src[close + 1] != c)
            if (valid) {
                flush()
                withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = color)) { append(src.substring(i + 1, close)) }
                i = close + 1
                continue
            }
        }
        plain.append(c)
        i++
    }
    flush()
}
