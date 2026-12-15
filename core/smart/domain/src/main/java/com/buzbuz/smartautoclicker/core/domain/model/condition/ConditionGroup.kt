/*
 * Copyright (C) 2026 Kevin Buzeau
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
package com.buzbuz.smartautoclicker.core.domain.model.condition

import com.buzbuz.smartautoclicker.core.base.identifier.Identifier
import com.buzbuz.smartautoclicker.core.base.interfaces.Completable
import com.buzbuz.smartautoclicker.core.base.interfaces.Identifiable
import com.buzbuz.smartautoclicker.core.base.interfaces.areComplete
import com.buzbuz.smartautoclicker.core.domain.model.ConditionOperator
import com.buzbuz.smartautoclicker.core.domain.model.action.Action

/**
 * A group of conditions nested in a branch of an event, or in a branch of another condition group.
 *
 * When the branch holding this group is executed, the [conditions] of the group are verified with the
 * [conditionOperator]. If they are fulfilled, the [actions] of the group are executed; if they are not, the
 * [actionsFalse] are. The groups nested in the selected branch are then evaluated the same way, allowing to define
 * a tree of conditions executed on a single detection frame.
 *
 * The cooldown of the event is the only one applied: it is verified before the event conditions and started after
 * the execution of the selected branch, including the nested groups.
 *
 * @param id the unique identifier of this group.
 * @param eventId the identifier of the event owning this group.
 * @param parentGroupId the identifier of the group this one is nested in, or null if it is a direct child of the
 * event, executed at the end of the branch of [isFalseBranch].
 * @param conditionOperator the operator to apply between the [conditions].
 * @param isFalseBranch true if this group is nested in the "if false" branch of its parent, false for the "if true".
 * @param priority the evaluation order of this group within the branch of its parent. Lowest priority is evaluated
 * first.
 * @param conditions the conditions to fulfill to execute the [actions].
 * @param actions the actions to execute when the [conditions] are fulfilled.
 * @param actionsFalse the actions to execute when the [conditions] are not fulfilled.
 */
data class ConditionGroup(
    override val id: Identifier,
    val eventId: Identifier,
    val parentGroupId: Identifier? = null,
    @param:ConditionOperator val conditionOperator: Int,
    val isFalseBranch: Boolean = false,
    val priority: Int = 0,
    val conditions: List<Condition> = emptyList(),
    val actions: List<Action> = emptyList(),
    val actionsFalse: List<Action> = emptyList(),
) : Identifiable, Completable {

    override fun isComplete(): Boolean =
        conditions.isNotEmpty() && conditions.areComplete() &&
                actions.areComplete() && actionsFalse.areComplete()
}

/** @return the groups nested in the "if true" branch of this group, in evaluation order. */
fun ConditionGroup.getTrueChildGroups(allGroups: List<ConditionGroup>): List<ConditionGroup> =
    allGroups.filter { it.parentGroupId == id && !it.isFalseBranch }

/** @return the groups nested in the "if false" branch of this group, in evaluation order. */
fun ConditionGroup.getFalseChildGroups(allGroups: List<ConditionGroup>): List<ConditionGroup> =
    allGroups.filter { it.parentGroupId == id && it.isFalseBranch }

/**
 * Collect the identifiers of this group and of all the groups nested in it.
 *
 * @param allGroups all the groups of the event owning this group.
 * @return the set of identifiers of this group and its descendants.
 */
fun ConditionGroup.collectGroupIds(allGroups: List<ConditionGroup>): Set<Identifier> {
    val ids = mutableSetOf(id)
    val children = allGroups.filter { it.parentGroupId == id }

    children.forEach { child ->
        ids.addAll(child.collectGroupIds(allGroups))
    }

    return ids
}

/**
 * @return the depth of this group in the tree of the groups of its event. 1 for a direct child of the event.
 */
fun ConditionGroup.getDepth(allGroups: List<ConditionGroup>): Int {
    val parentId = parentGroupId ?: return 1
    val parent = allGroups.find { it.id == parentId } ?: return 1
    return parent.getDepth(allGroups) + 1
}
