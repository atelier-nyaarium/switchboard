package com.atelier_nyaarium.switchboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp

/** Keeps the chip off its text. */
private val PAD = Char(0x202F).toString()

private val ValueType.colour: Color get() = Color(token?.let { CodePalette.styleOf(it).argb } ?: CodePalette.TEXT)

internal fun valueAnnotated(line: ValueLine): AnnotatedString = buildAnnotatedString {
	append(line.prefix)
	line.value?.let { value ->
		withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = line.type.colour, background = Color(CodePalette.BACKGROUND))) {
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
	if (line.block) {
		Text(
			line.value.orEmpty(),
			modifier.fillMaxWidth().background(Color(CodePalette.BACKGROUND), RoundedCornerShape(8.dp)).padding(8.dp),
			style = style,
			fontFamily = FontFamily.Monospace,
			color = line.type.colour,
			maxLines = maxLines,
			overflow = TextOverflow.Ellipsis,
		)
		return
	}
	Text(valueAnnotated(line), modifier, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}
