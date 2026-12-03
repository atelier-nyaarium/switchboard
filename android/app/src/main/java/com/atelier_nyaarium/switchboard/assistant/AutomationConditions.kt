package com.atelier_nyaarium.switchboard.assistant

import com.atelier_nyaarium.switchboard.proto.AssistantFieldSpec
import com.atelier_nyaarium.switchboard.proto.AutomationCondition
import com.atelier_nyaarium.switchboard.proto.AutomationConditionServes
import com.atelier_nyaarium.switchboard.proto.FieldTypes
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.IssueCause
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal val MAX_CONDITIONS = Protocol.Wire.ASSISTANT_RULE_CONDITIONS_MAX
internal val MAX_VALUE_LEN = Protocol.Wire.ASSISTANT_RULE_VALUE_MAX
internal val MAX_VALUES = Protocol.Wire.CONDITION_VALUES_MAX
private val ASCII_EDGES = setOf(0x20, 0x09, 0x0A, 0x0B, 0x0C, 0x0D)

internal fun trimRuleValue(value: String): String = value.trim { it.code in ASCII_EDGES }

private fun sameValue(a: String, b: String): Boolean = a.lowercase() == b.lowercase()

internal fun valuesOf(condition: AutomationCondition): List<String> = when (val value = condition.value) {
	is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
	is JsonPrimitive -> listOfNotNull(value.contentOrNull)
	is JsonObject -> emptyList()
}.filter { trimRuleValue(it).isNotEmpty() }

internal fun conditionOf(field: String, operator: String, values: List<String>): AutomationCondition {
	val trimmed = values.map(::trimRuleValue).filter { it.isNotEmpty() }.distinct()
	val value = when (trimmed.size) {
		0 -> JsonPrimitive("")
		1 -> JsonPrimitive(trimmed.single())
		else -> JsonArray(trimmed.map(::JsonPrimitive))
	}
	return AutomationCondition(field, operator, value)
}

internal fun operatorLabel(operator: String, values: Int = 1): String =
	(if (values > 1) FieldTypes.LIST_OPERATOR_LABELS else FieldTypes.OPERATOR_LABELS)[operator] ?: operator

internal fun valuesMax(served: AutomationConditionServes): Int = served.values.toInt().coerceIn(1, MAX_VALUES)

internal fun conditionsServed(conditions: List<AutomationCondition>, served: AutomationConditionServes): Boolean =
	conditions.all { valuesOf(it).size <= valuesMax(served) && it.operator in served.operators }

internal fun addsValue(condition: AutomationCondition, served: AutomationConditionServes): Boolean =
	valuesOf(condition).size < valuesMax(served)

internal fun valueRefusal(condition: AutomationCondition, typed: String, served: AutomationConditionServes): String? {
	val value = trimRuleValue(typed)
	val held = valuesOf(condition)
	return when {
		value.isEmpty() -> null
		value.length > MAX_VALUE_LEN -> "At most $MAX_VALUE_LEN characters"
		held.any { sameValue(it, value) } -> "Already listed"
		!addsValue(condition, served) -> "At most ${valuesMax(served)} values"
		else -> null
	}
}

internal fun valueAddable(condition: AutomationCondition, typed: String, served: AutomationConditionServes): Boolean =
	trimRuleValue(typed).isNotEmpty() && valueRefusal(condition, typed, served) == null

internal sealed interface ValueAdd {
	data object Full : ValueAdd

	data class Pick(val choices: List<String>) : ValueAdd

	data object Type : ValueAdd
}

internal fun valueAddOf(condition: AutomationCondition, fields: SourceFields, served: AutomationConditionServes): ValueAdd {
	if (!addsValue(condition, served)) return ValueAdd.Full
	val choices = fields.choicesFor(condition) ?: return ValueAdd.Type
	return if (choices.isEmpty()) ValueAdd.Full else ValueAdd.Pick(choices)
}

internal fun fieldLabel(field: String): String = field.replaceFirstChar { it.uppercase() }

internal val AssistantFieldSpec.field: String
	get() = when (this) {
		is AssistantFieldSpec.Enumeration -> field
		is AssistantFieldSpec.Text -> field
		is AssistantFieldSpec.Number -> field
		is AssistantFieldSpec.Bytes -> field
		is AssistantFieldSpec.Unknown -> (raw["field"] as? JsonPrimitive)?.contentOrNull ?: kind
	}

internal val AssistantFieldSpec.label: String
	get() = when (this) {
		is AssistantFieldSpec.Enumeration -> label
		is AssistantFieldSpec.Text -> label
		is AssistantFieldSpec.Number -> label
		is AssistantFieldSpec.Bytes -> label
		is AssistantFieldSpec.Unknown -> (raw["label"] as? JsonPrimitive)?.contentOrNull ?: fieldLabel(field)
	}

internal fun operatorsOf(spec: AssistantFieldSpec?): List<String> =
	when (spec) {
		is AssistantFieldSpec.Enumeration -> FieldTypes.ROWS.getValue("enumeration").operators
		is AssistantFieldSpec.Text, null -> FieldTypes.ROWS.getValue("text").operators
		is AssistantFieldSpec.Number -> FieldTypes.ROWS.getValue("number").operators
		is AssistantFieldSpec.Bytes -> FieldTypes.ROWS.getValue("bytes").operators
		is AssistantFieldSpec.Unknown -> emptyList()
	}

internal data class SourceFields(val specs: List<AssistantFieldSpec>) {
	val fields: List<String> get() = specs.map { it.field }
	val ruleFields: List<String> get() = specs.filter { operatorsOf(it).isNotEmpty() }.map { it.field }

	fun specOf(field: String): AssistantFieldSpec? = specs.find { it.field == field }

	fun fieldLabelOf(field: String): String = specOf(field)?.label ?: fieldLabel(field)

	fun valueLabelOf(field: String, value: String): String =
		(specOf(field) as? AssistantFieldSpec.Enumeration)?.options?.find { it.value == value }?.label ?: value

	fun choicesFor(condition: AutomationCondition): List<String>? {
		val offered = (specOf(condition.field) as? AssistantFieldSpec.Enumeration)?.options?.map { it.value } ?: return null
		val held = valuesOf(condition)
		return offered.filter { it !in held }
	}

	fun operatorsFor(condition: AutomationCondition, served: AutomationConditionServes): List<String> {
		val offered = operatorsOf(specOf(condition.field)).filter { it in served.operators }
		return if (condition.operator in offered) offered else listOf(condition.operator) + offered
	}

	fun issueOf(condition: AutomationCondition): CardIssue? {
		val spec = specOf(condition.field)
			?: return CardIssue(IssueCause.UNKNOWN_FIELD.level, "${fieldLabel(condition.field)} is not a field here")
		val values = valuesOf(condition).map(::trimRuleValue)
		if (values.isEmpty()) return null
		if (values.any { it.length > MAX_VALUE_LEN }) return CardIssue(IssueCause.TOO_LONG.level, "At most $MAX_VALUE_LEN characters")
		if (values.size > MAX_VALUES) return CardIssue(IssueCause.TOO_MANY.level, "At most $MAX_VALUES values")
		if (condition.operator !in operatorsOf(spec)) {
			return CardIssue(IssueCause.UNTAKEN_OPERATOR.level, "${spec.label} takes no \"${operatorLabel(condition.operator, values.size)}\" operator")
		}
		val gone = (spec as? AssistantFieldSpec.Enumeration)?.let { held -> values.firstOrNull { value -> held.options.none { it.value == value } } }
		return gone?.let { CardIssue(IssueCause.VANISHED.level, "no longer one of its options, so it never matches", it) }
	}

	/** Vanished choices remain valid. */
	fun fits(condition: AutomationCondition): Boolean =
		valuesOf(condition).isNotEmpty() && issueOf(condition)?.let { !drawsAsError(it.level) } != false
}
