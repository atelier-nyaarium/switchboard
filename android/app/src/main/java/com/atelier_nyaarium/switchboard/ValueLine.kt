package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.liveconsole.quoteConsoleString
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.GivenType
import com.atelier_nyaarium.switchboard.proto.ShownValue
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** Painted as the Console paints it. */
internal enum class ValueType(val token: CodeToken?) {
	BOOLEAN(CodeToken.KEYWORD),
	NUMBER(CodeToken.NUMBER),
	TEXT(CodeToken.STRING),
	NOTHING(CodeToken.KEYWORD),

	/** Served without a type. */
	UNTYPED(null),
}

/** Words, then the value as code. */
internal data class ValueLine(
	val prefix: String,
	val value: String? = null,
	val type: ValueType = ValueType.UNTYPED,
	val suffix: String = "",
) {
	val text: String get() = prefix + value.orEmpty() + suffix

	/** Lone and multi-line; otherwise a span. */
	val block: Boolean get() = prefix.isEmpty() && suffix.isEmpty() && value?.contains('\n') == true
}

/** A type the Gateway names. */
internal fun valueTypeNamed(name: String?): ValueType = when (name) {
	"Boolean" -> ValueType.BOOLEAN
	"Number" -> ValueType.NUMBER
	"Text" -> ValueType.TEXT
	"Nothing" -> ValueType.NOTHING
	else -> ValueType.UNTYPED
}

/** Text quoted, as the Console writes it. */
internal fun valueLine(prefix: String, value: ShownValue, suffix: String = ""): ValueLine {
	val type = valueTypeNamed(value.type)
	return ValueLine(prefix, if (type == ValueType.TEXT) quoteConsoleString(value.shown) else value.shown, type, suffix)
}

internal fun valueTypeOf(given: GivenType?): ValueType = when (given) {
	GivenType.NUMBER -> ValueType.NUMBER
	GivenType.TEXT -> ValueType.TEXT
	GivenType.EVENT, GivenType.DEVICE, GivenType.TIME, null -> ValueType.UNTYPED
}

/** By the JSON's own kind. */
internal fun valueTypeOf(value: JsonElement): ValueType? {
	val primitive = value as? JsonPrimitive ?: return null
	return when {
		primitive is JsonNull -> ValueType.NOTHING
		primitive.isString -> ValueType.TEXT
		primitive.booleanOrNull != null -> ValueType.BOOLEAN
		else -> ValueType.NUMBER
	}
}
