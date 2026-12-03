package com.atelier_nyaarium.switchboard

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle

/** Keeps the chip off its text. */
private val PAD = Char(0x202F).toString()

internal fun valueAnnotated(line: ValueLine): AnnotatedString = buildAnnotatedString {
	append(line.prefix)
	line.value?.let { value ->
		val token = line.type.token
		val colour = token?.let { CodePalette.styleOf(it).argb } ?: CodePalette.TEXT
		withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = Color(colour), background = Color(CodePalette.BACKGROUND))) {
			append(PAD + value + PAD)
		}
	}
	append(line.suffix)
}

@Composable
internal fun ValueLineText(
	line: ValueLine,
	style: TextStyle,
	color: Color,
	modifier: Modifier = Modifier,
	maxLines: Int = Int.MAX_VALUE,
) {
	Text(valueAnnotated(line), modifier, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}
