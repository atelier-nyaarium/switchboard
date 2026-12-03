package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.assistant.ExpressionStart
import com.atelier_nyaarium.switchboard.assistant.ExpressionType
import com.atelier_nyaarium.switchboard.liveconsole.isMemberName
import com.atelier_nyaarium.switchboard.liveconsole.quoteConsoleString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

internal sealed interface TreeStep {
	data class Key(val name: String) : TreeStep

	data class At(val index: Int) : TreeStep
}

internal sealed interface TreeRow {
	val path: List<TreeStep>

	/** Scalar: `open` is null. */
	data class Value(
		override val path: List<TreeStep>,
		val label: String?,
		val text: String,
		val open: Boolean?,
		/** Null for a list or a record. */
		val type: ValueType? = null,
	) : TreeRow {
		val line: ValueLine get() = type?.let { ValueLine("", text, it) } ?: ValueLine(text)
	}

	data class More(override val path: List<TreeStep>, val left: Int) : TreeRow
}

/** Shown children by path. */
internal typealias TreeOpen = Map<List<TreeStep>, Int>

internal const val TREE_PAGE = 50
internal val TREE_ROOT: TreeOpen = mapOf(emptyList<TreeStep>() to TREE_PAGE)

internal fun toggledTree(open: TreeOpen, path: List<TreeStep>): TreeOpen =
	if (path in open) open.filterKeys { it != path } else open + (path to TREE_PAGE)

internal fun moreOfTree(open: TreeOpen, path: List<TreeStep>): TreeOpen = open + (path to (open[path] ?: 0) + TREE_PAGE)

private fun childrenOf(value: JsonElement): List<Pair<TreeStep, JsonElement>> = when (value) {
	is JsonObject -> value.entries.map { (key, held) -> TreeStep.Key(key) to held }
	is JsonArray -> value.mapIndexed { at, held -> TreeStep.At(at) to held }
	is JsonPrimitive -> emptyList()
}

private fun labelOf(step: TreeStep): String = when (step) {
	is TreeStep.Key -> step.name
	is TreeStep.At -> "[${step.index}]"
}

private fun textOf(value: JsonElement, naming: String?): String = when (value) {
	is JsonArray -> "[${value.size}]"
	is JsonObject -> listOfNotNull("{${value.size}}", naming?.let { value[it] }?.toString()).joinToString(" ")
	is JsonPrimitive -> value.toString()
}

internal fun treeRows(root: JsonElement, open: TreeOpen): List<TreeRow> = buildList {
	fun visit(path: List<TreeStep>, value: JsonElement, naming: String?) {
		val shown = open[path]
		val children = childrenOf(value)
		val open = (shown != null).takeIf { children.isNotEmpty() }
		add(TreeRow.Value(path, path.lastOrNull()?.let(::labelOf), textOf(value, naming), open, valueTypeOf(value)))
		if (shown == null) return
		val inner = (value as? JsonArray)?.let(::namingField)
		for ((step, held) in children.take(shown)) visit(path + step, held, inner)
		if (children.size > shown) add(TreeRow.More(path, children.size - shown))
	}
	visit(emptyList(), root, null)
}

private val NAMING_KEYS = listOf("name", "id", "key", "title", "label")
private val PLAIN_NUMBER = Regex("^-?[0-9]+(\\.[0-9]+)?$")

private fun names(value: JsonElement?): Boolean =
	value is JsonPrimitive && value !is JsonNull && (value.isString || PLAIN_NUMBER.matches(value.content))

/** Numbers compare by value. */
private fun identity(value: JsonPrimitive): Any = if (value.isString) value.content else value.content.toDouble()

/** Names, then text, then numbers. */
internal fun namingField(list: JsonArray): String? {
	val records = list.map { it as? JsonObject ?: return null }
	val keys = records.firstOrNull()?.keys.orEmpty().filter { key ->
		val values = records.map { it[key] }
		values.all(::names) && values.map { identity(it as JsonPrimitive) }.distinct().size == values.size
	}
	return NAMING_KEYS.firstOrNull { it in keys }
		?: keys.firstOrNull { key -> records.all { (it[key] as JsonPrimitive).isString } }
		?: keys.firstOrNull()
}

private fun literalOf(value: JsonPrimitive): String = if (value.isString) quoteConsoleString(value.content) else value.content

internal fun valueAt(root: JsonElement, path: List<TreeStep>): JsonElement? = path.fold(root as JsonElement?) { held, step ->
	when (step) {
		is TreeStep.Key -> (held as? JsonObject)?.get(step.name)
		is TreeStep.At -> (held as? JsonArray)?.getOrNull(step.index)
	}
}

private fun stepText(held: JsonElement?, step: TreeStep): String = when (step) {
	is TreeStep.Key -> if (isMemberName(step.name)) ".${step.name}" else "[${quoteConsoleString(step.name)}]"
	is TreeStep.At -> {
		val list = held as? JsonArray
		val field = list?.let(::namingField)
		val named = field?.let { (list.getOrNull(step.index) as? JsonObject)?.get(it) as? JsonPrimitive }
		if (named == null) "[${step.index}]" else ".where(${quoteConsoleString(field)}, ${literalOf(named)}).first()"
	}
}

internal fun watchExpression(watch: String, root: JsonElement, path: List<TreeStep>): String =
	path.foldIndexed("watches.result(${quoteConsoleString(watch)})") { at, text, step ->
		text + stepText(valueAt(root, path.take(at)), step)
	}

/** Numbers and booleans only. */
internal fun triggerStart(source: String, root: JsonElement, path: List<TreeStep>): ExpressionStart? {
	val scalar = (valueAt(root, path) as? JsonPrimitive)?.takeUnless { it.isString || it is JsonNull } ?: return null
	return when {
		scalar.booleanOrNull != null -> ExpressionStart(source, ExpressionType.BOOLEAN)
		scalar.doubleOrNull != null -> ExpressionStart(source, ExpressionType.NUMBER)
		else -> null
	}
}
