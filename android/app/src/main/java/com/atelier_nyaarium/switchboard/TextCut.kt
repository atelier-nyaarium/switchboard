package com.atelier_nyaarium.switchboard

/** Never split surrogate pairs. */
internal fun takeText(text: String, max: Int): String {
	if (text.length <= max) return text
	val cut = text.take(max)
	return if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut
}
