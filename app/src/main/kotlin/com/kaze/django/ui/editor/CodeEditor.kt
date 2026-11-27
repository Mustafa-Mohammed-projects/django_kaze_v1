package com.kaze.django.ui.editor

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kaze.django.ui.components.Ltr
import com.kaze.django.ui.theme.CodeColors
import com.kaze.django.ui.theme.CodeTextStyle
import com.kaze.django.ui.theme.LocalCodeColors

/** Above this size highlighting is skipped to keep typing responsive. */
private const val HIGHLIGHT_LIMIT = 40_000

private class SyntaxTransformation(
    private val fileName: String,
    private val colors: CodeColors,
    private val match: IntRange?,
    private val matchColor: Color,
) : VisualTransformation {
    private var cachedText: String? = null
    private var cached: AnnotatedString? = null

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val styled = cached?.takeIf { cachedText == raw } ?: style(raw).also {
            cachedText = raw
            cached = it
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }

    private fun style(text: String): AnnotatedString {
        val builder = AnnotatedString.Builder(text)
        if (text.length <= HIGHLIGHT_LIMIT) {
            Highlighter.highlight(fileName, text).forEach {
                val color = when (it.kind) {
                    Highlighter.Kind.KEYWORD -> colors.keyword
                    Highlighter.Kind.STRING -> colors.string
                    Highlighter.Kind.COMMENT -> colors.comment
                    Highlighter.Kind.NUMBER -> colors.number
                    Highlighter.Kind.DECORATOR -> colors.decorator
                    Highlighter.Kind.TAG -> colors.tag
                    Highlighter.Kind.TEMPLATE -> colors.template
                    Highlighter.Kind.KEY -> colors.key
                }
                builder.addStyle(SpanStyle(color = color), it.start, it.end)
            }
        }
        if (match != null && match.last < text.length) {
            builder.addStyle(SpanStyle(background = matchColor), match.first, match.last + 1)
        }
        return builder.toAnnotatedString()
    }
}

/** Line-numbered editor without soft wrapping; always left-to-right. */
@Composable
fun CodeEditor(
    fileName: String,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    vertical: ScrollState,
    match: IntRange?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCodeColors.current
    val scheme = MaterialTheme.colorScheme
    val horizontal = rememberScrollState()
    val transformation = remember(fileName, colors, match, scheme.primaryContainer) {
        SyntaxTransformation(fileName, colors, match, scheme.primaryContainer)
    }
    val lineCount = remember(value.text) { value.text.count { it == '\n' } + 1 }
    val numbers = remember(lineCount) { (1..lineCount).joinToString("\n") }

    Ltr {
        BoxWithConstraints(modifier) {
            val height = maxHeight
            Row(Modifier.fillMaxSize().verticalScroll(vertical)) {
                Text(
                    numbers,
                    Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    style = CodeTextStyle.copy(color = scheme.outline, textAlign = TextAlign.End),
                    softWrap = false,
                )
                BoxWithConstraints(Modifier.weight(1f)) {
                    val width = maxWidth
                    Box(Modifier.horizontalScroll(horizontal)) {
                        BasicTextField(
                            value = value,
                            onValueChange = onValueChange,
                            modifier = Modifier
                                .defaultMinSize(minWidth = width, minHeight = height)
                                .padding(top = 8.dp, bottom = 8.dp, end = 32.dp),
                            textStyle = CodeTextStyle.copy(color = scheme.onSurface),
                            cursorBrush = SolidColor(scheme.primary),
                            visualTransformation = transformation,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Ascii,
                            ),
                        )
                    }
                }
            }
        }
    }
}
