/*
 * Copyright (C) 2024 Kevin Buzeau
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package com.buzbuz.smartautoclicker.core.domain.model.event

import androidx.annotation.CallSuper
import com.buzbuz.smartautoclicker.core.base.identifier.Identifier
import com.buzbuz.smartautoclicker.core.base.interfaces.Completable
import com.buzbuz.smartautoclicker.core.base.interfaces.Identifiable
import com.buzbuz.smartautoclicker.core.base.interfaces.Prioritizable
import com.buzbuz.smartautoclicker.core.base.interfaces.areComplete
import com.buzbuz.smartautoclicker.core.domain.model.AND
import com.buzbuz.smartautoclicker.core.domain.model.action.Action
import com.buzbuz.smartautoclicker.core.domain.model.condition.ScreenCondition
import com.buzbuz.smartautoclicker.core.domain.model.condition.Condition
import com.buzbuz.smartautoclicker.core.domain.model.condition.ConditionGroup
import com.buzbuz.smartautoclicker.core.domain.model.ConditionOperator
import com.buzbuz.smartautoclicker.core.domain.model.action.Click
import com.buzbuz.smartautoclicker.core.domain.model.action.position.Position
import com.buzbuz.smartautoclicker.core.domain.model.condition.TriggerCondition

sealed class Event: Identifiable, Completable {

    /** The unique identifier of the scenario for this event. */
    abstract val scenarioId: Identifier
    /** The name of the event. */
    abstract val name: String
    /** The operator to apply between the conditions in the [conditions] list. */
    @ConditionOperator abstract val conditionOperator: Int
    /** Tells if the event should be evaluated with the scenario, or if it should be enabled by an action. */
    abstract val enabledOnStart: Boolean
    /** The list of action to execute when the [conditions] have been fulfilled. */
    abstract val actions: List<Action>
    /**
     * The list of actions to execute when the [conditions] are not fulfilled on a detection frame.
     * If empty, nothing is executed when the conditions are not fulfilled.
     *
     * Only [ScreenEvent] supports it: the event detection cooldown, shared by both branches, only exists for them.
     */
    abstract val actionsFalse: List<Action>
    /** The list of conditions to fulfill to execute the [actions].  */
    abstract val conditions: List<Condition>
    /**
     * All the condition groups nested in the branches of this event, as a flat list. The tree is defined by the
     * parent identifier of each group; see [ConditionGroup] for the details of the evaluation.
     *
     * Only [ScreenEvent] supports it.
     */
    abstract val conditionGroups: List<ConditionGroup>

    @Suppress("UNCHECKED_CAST")
    fun copyBase(
        id: Identifier = this.id,
        scenarioId: Identifier = this.scenarioId,
        name: String = this.name,
        conditionOperator: Int = this.conditionOperator,
        enabledOnStart: Boolean = this.enabledOnStart,
        actions: List<Action> = this.actions,
        actionsFalse: List<Action> = this.actionsFalse,
        conditions: List<Condition> = this.conditions,
        conditionGroups: List<ConditionGroup> = this.conditionGroups,
    ): Event =
        when (this) {
            is ScreenEvent -> copy(id = id, scenarioId = scenarioId, name = name, conditionOperator = conditionOperator,
                enabledOnStart = enabledOnStart, actions = actions, actionsFalse = actionsFalse,
                conditions = conditions as List<ScreenCondition.Image>, conditionGroups = conditionGroups)
            is TriggerEvent -> copy(id = id, scenarioId = scenarioId, name = name, conditionOperator = conditionOperator,
                enabledOnStart = enabledOnStart, actions = actions, conditions = conditions as List<TriggerCondition>,
                conditionGroups = conditionGroups)
        }

    @CallSuper
    override fun isComplete(): Boolean =
        name.isNotEmpty() && conditions.isNotEmpty() && conditions.areComplete() &&
                actions.areComplete() && actionsFalse.areComplete() &&
                conditionGroups.areComplete() &&
                // The "if true" branch must have a content: either actions of its own, or nested condition groups
                (actions.isNotEmpty() || getTrueBranchConditionGroups().isNotEmpty())
}

/**
 * Collect all the actions of this event, whichever branch or condition group they belong to.
 * Order is not relevant; use it for validation and reference cleaning only.
 */
fun Event.getAllActions(): List<Action> =
    actions + actionsFalse + conditionGroups.flatMap { it.actions + it.actionsFalse }

/** @return the condition groups directly nested in the "if true" branch of this event, in evaluation order. */
fun Event.getTrueBranchConditionGroups(): List<ConditionGroup> =
    conditionGroups.filter { it.parentGroupId == null && !it.isFalseBranch }

/** @return the condition groups directly nested in the "if false" branch of this event, in evaluation order. */
fun Event.getFalseBranchConditionGroups(): List<ConditionGroup> =
    conditionGroups.filter { it.parentGroupId == null && it.isFalseBranch }

/**
 * Event of a scenario.
 *
 * @param priority the execution priority of the event in the scenario.
 */
data class ScreenEvent(
    override val id: Identifier,
    override val scenarioId: Identifier,
    override val name: String,
    @param:ConditionOperator override val conditionOperator: Int,
    override val actions: List<Action> = emptyList(),
    override val conditions: List<ScreenCondition> =  emptyList(),
    override val actionsFalse: List<Action> = emptyList(),
    override val conditionGroups: List<ConditionGroup> = emptyList(),
    override val enabledOnStart: Boolean = true,
    override var priority: Int,
    val keepDetecting: Boolean,
    val cooldownMs: Long,
): Event(), Prioritizable {

    /** Tells if this event is complete and valid for save. */
    override fun isComplete(): Boolean {
        if (!super.isComplete()) return false

        getAllActions().forEach { action ->
            if (conditionOperator == AND && action is Click && !action.isClickOnConditionValid()) return false
        }

        return true
    }
}


data class TriggerEvent(
    override val id: Identifier,
    override val scenarioId: Identifier,
    override val name: String,
    @param:ConditionOperator override val conditionOperator: Int,
    override val actions: List<Action> = emptyList(),
    override val conditions: List<TriggerCondition> =  emptyList(),
    override val actionsFalse: List<Action> = emptyList(),
    override val conditionGroups: List<ConditionGroup> = emptyList(),
    override val enabledOnStart: Boolean = true,
) : Event() {

    override fun isComplete(): Boolean {
        if (!super.isComplete()) return false

        actions.forEach { action ->
            if (!action.isValidForTrigger()) return false
        }

        return true
    }

    private fun Action.isValidForTrigger(): Boolean {
        if (!isComplete()) return false

        return when (this) {
            is Click -> position is Position.Coordinates

            else -> true
        }
    }
}
