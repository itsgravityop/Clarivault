package app.clarivault.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Calm Markdown renderer supporting headings, blockquotes, bullets, inline bold/italic/code,
 * `[[wikilinks]]`, `#hashtags`, and **clickable checkboxes directly in Read mode**.
 */
@Composable
fun MarkdownView(
    markdown: String,
    fontSizeSp: Float = 15f,
    lineHeightMult: Float = 1.72f,
    onCheckboxToggle: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val lineHeight = (fontSizeSp * lineHeightMult).sp
    val checkboxRegex = Regex("^[-*]\\s+\\[([ xX])\\]\\s+(.*)$")
    var checkboxIndex = 0

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for (raw in markdown.lines()) {
            val line = raw.trimEnd()
            val checkMatch = checkboxRegex.matchEntire(line)
            when {
                line.isBlank() -> Spacer(Modifier.height(4.dp))
                line.startsWith("### ") -> Text(
                    text = line.removePrefix("### "),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = (fontSizeSp + 1f).sp),
                    color = colors.onBackground
                )
                line.startsWith("## ") -> Text(
                    text = line.removePrefix("## "),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = (fontSizeSp + 3f).sp),
                    color = colors.onBackground,
                    modifier = Modifier.padding(top = 6.dp)
                )
                line.startsWith("# ") -> Text(
                    text = line.removePrefix("# "),
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = (fontSizeSp + 6f).sp),
                    color = colors.onBackground,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                line.startsWith("> ") -> Surface(
                    color = colors.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(0.dp, colors.surfaceVariant),
                    shape = RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(36.dp)
                                .background(colors.primary)
                        )
                        Text(
                            text = line.removePrefix("> "),
                            fontSize = fontSizeSp.sp,
                            lineHeight = lineHeight,
                            fontStyle = FontStyle.Italic,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                checkMatch != null -> {
                    val idx = checkboxIndex++
                    val checked = checkMatch.groupValues[1].equals("x", ignoreCase = true)
                    val bodyText = checkMatch.groupValues[2]
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = onCheckboxToggle != null) {
                                onCheckboxToggle?.invoke(idx)
                            }
                            .padding(vertical = 3.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .padding(top = 3.dp)
                                .size(20.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (checked) colors.primary else colors.surface)
                                .border(
                                    width = 1.4.dp,
                                    color = if (checked) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(6.dp)
                                )
                        ) {
                            if (checked) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Checked",
                                    tint = colors.onPrimary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = styledInline(bodyText, colors.primary, colors.onSurfaceVariant),
                            fontSize = fontSizeSp.sp,
                            lineHeight = lineHeight,
                            textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None,
                            color = if (checked) colors.onSurfaceVariant.copy(alpha = 0.65f) else colors.onBackground
                        )
                    }
                }
                line.startsWith("- ") || line.startsWith("* ") -> Row(
                    modifier = Modifier.padding(start = 6.dp)
                ) {
                    Text("•  ", color = colors.primary, fontSize = fontSizeSp.sp, lineHeight = lineHeight)
                    Text(
                        text = styledInline(line.drop(2), colors.primary, colors.onSurfaceVariant),
                        fontSize = fontSizeSp.sp,
                        lineHeight = lineHeight,
                        color = colors.onBackground
                    )
                }
                else -> Text(
                    text = styledInline(line, colors.primary, colors.onSurfaceVariant),
                    fontSize = fontSizeSp.sp,
                    lineHeight = lineHeight,
                    color = colors.onBackground
                )
            }
        }
    }
}

private fun styledInline(
    text: String,
    accent: androidx.compose.ui.graphics.Color,
    muted: androidx.compose.ui.graphics.Color
) = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end != -1) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text.substring(i + 2, end)) }
                    i = end + 2
                } else { append(text[i++]) }
            }
            text.startsWith("[[", i) -> {
                val end = text.indexOf("]]", i + 2)
                if (end != -1) {
                    withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Medium)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                } else { append(text[i++]) }
            }
            text[i] == '#' && (i == 0 || text[i - 1].isWhitespace()) && i + 1 < text.length && text[i + 1].isLetter() -> {
                var j = i + 1
                while (j < text.length && (text[j].isLetterOrDigit() || text[j] == '-' || text[j] == '_')) j++
                withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Medium)) { append(text.substring(i, j)) }
                i = j
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end != -1) {
                    withStyle(SpanStyle(color = muted, fontSize = 13.sp)) { append(text.substring(i + 1, end)) }
                    i = end + 1
                } else { append(text[i++]) }
            }
            else -> append(text[i++])
        }
    }
}
