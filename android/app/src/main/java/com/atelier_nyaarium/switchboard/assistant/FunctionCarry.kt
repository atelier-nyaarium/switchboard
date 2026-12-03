package com.atelier_nyaarium.switchboard.assistant

import com.atelier_nyaarium.switchboard.proto.AssistantHomeCarried
import com.atelier_nyaarium.switchboard.proto.AutomationCondition
import com.atelier_nyaarium.switchboard.proto.AutomationFunctionServes
import com.atelier_nyaarium.switchboard.proto.AutomationTrigger
import com.atelier_nyaarium.switchboard.proto.CarriedAutomation
import com.atelier_nyaarium.switchboard.proto.CarriedFunction
import com.atelier_nyaarium.switchboard.proto.ContentEnvelope
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.proto.FunctionStep

/** Run function id. */
private fun targetOf(entry: WalkEntry): String? = when (entry) {
	is UnfollowedFunction -> entry.runFunction.function
	is WalkAction, is WalkStep -> null
}

/** Reached functions, once, in listing order. */
internal fun carriedFunctionsOf(automations: List<CarriedAutomation>, listed: List<CarriedFunction>): List<CarriedFunction> {
	val byId = listed.associateBy { it.id }
	val runs = mutableSetOf<String>()
	fun take(id: String) {
		if (!runs.add(id)) return
		byId[id]?.let { functionsRunBy(it.function) }.orEmpty().forEach(::take)
	}
	automations.flatMap { carried -> reached(carried.automation).mapNotNull(::targetOf) }.forEach(::take)
	return listed.filter { it.id in runs }
}

/** Why a move cannot carry these functions yet, or at all. */
internal sealed interface CarryRefusal {
	data object NoFunctions : CarryRefusal

	/** Null when unknown. */
	data class StepNotServed(val kind: String, val label: String? = null) : CarryRefusal

	data object UnnamedNotServed : CarryRefusal

	/** Missing values or operators. */
	data object ConditionsNotServed : CarryRefusal

	data object QuietNotServed : CarryRefusal

	/** Its list has not arrived. */
	data object Reading : CarryRefusal

	data object Unreachable : CarryRefusal

	/** Past the Router's sealed bound. */
	data object TooLarge : CarryRefusal
}

/** The ciphertext's bytes, from its base64 length. */
private fun decodedBytes(base64: String): Long {
	val padding = base64.takeLastWhile { it == '=' }.length
	return base64.length.toLong() * 3 / 4 - padding
}

/** Refused before the Router would refuse it. */
internal fun sealedRefusal(envelope: ContentEnvelope): CarryRefusal? =
	CarryRefusal.TooLarge.takeIf { decodedBytes(envelope.ciphertext) > Protocol.Wire.ASSISTANT_HOME_SEALED_MAX_BYTES }

/** Functions, or a pointer. */
internal fun carriesFunctions(carried: AssistantHomeCarried?): Boolean =
	!carried?.functions.isNullOrEmpty() ||
		carried?.automations.orEmpty().any { held -> reached(held.automation).any { targetOf(it) != null } }

private fun carriedConditions(carried: AssistantHomeCarried?): List<AutomationCondition> =
	carried?.automations.orEmpty().flatMap { (it.automation.trigger as? AutomationTrigger.Event)?.conditions.orEmpty() }

private fun carriesQuiet(carried: AssistantHomeCarried?): Boolean =
	carried?.automations.orEmpty().any { ((it.automation.trigger as? AutomationTrigger.Event)?.quietSec ?: 0L) > 0L }

/** Its destination must be read. */
internal fun carryChecked(carried: AssistantHomeCarried?): Boolean =
	carriesFunctions(carried) || carriedConditions(carried).isNotEmpty() || carriesQuiet(carried)

internal fun carryRefusal(
	carried: AssistantHomeCarried?,
	served: FunctionsServed,
	/** Kind's label, when known. */
	labelOf: (String) -> String? = { null },
): CarryRefusal? {
	if (!carryChecked(carried)) return null
	val functions = carriesFunctions(carried)
	val conditions = carriedConditions(carried)
	val serves = when (served) {
		is FunctionsServed.Serves -> served
		FunctionsServed.None -> return when {
			functions -> CarryRefusal.NoFunctions
			carriesQuiet(carried) -> CarryRefusal.QuietNotServed
			else -> null
		}
		FunctionsServed.Reading -> return CarryRefusal.Reading
		FunctionsServed.Unreachable -> return CarryRefusal.Unreachable
	}
	if (!conditionsServed(conditions, serves.conditions)) return CarryRefusal.ConditionsNotServed
	if (carriesQuiet(carried) && serves.gate?.quiet != true) return CarryRefusal.QuietNotServed
	return if (functions) stepRefusal(carried, serves.served, labelOf) else null
}

private fun stepRefusal(carried: AssistantHomeCarried?, held: AutomationFunctionServes, labelOf: (String) -> String?): CarryRefusal? {
	val functions = carried?.functions.orEmpty()
	if (!held.unnamed && functions.any { it.function.name.isBlank() }) return CarryRefusal.UnnamedNotServed
	val statements = held.statements.map { it.kind }
	val missing = functions.flatMap { stepsOf(it.function) }.firstNotNullOfOrNull { step ->
		if (step is FunctionStep.Action) step.action.takeIf { it !in held.steps } else stepKindOf(step).takeIf { it !in statements }
	}
	return missing?.let { CarryRefusal.StepNotServed(it, labelOf(it)) }
}
