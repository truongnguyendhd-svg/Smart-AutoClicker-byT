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
package com.buzbuz.smartautoclicker.feature.smart.config.domain.usecase.copy.references

import android.util.Log

import com.buzbuz.smartautoclicker.core.domain.model.action.Action
import com.buzbuz.smartautoclicker.core.domain.model.event.Event

/**
 * Replaces the provided action in this event, wherever it belongs: the "if true" or "if false" branch of the root
 * of the event, or of any of its condition groups.
 *
 * @param actionToEdit the action to be replaced.
 * @param newAction the action replacing it.
 * @return the event with the action replaced, or this event if the action was not found.
 */
internal fun Event.replaceAction(actionToEdit: Action, newAction: Action): Event {
    val rootIndex = actions.indexOf(actionToEdit)
    if (rootIndex in actions.indices) {
        return copyBase(
            actions = actions.toMutableList().apply {
                removeAt(rootIndex)
                add(rootIndex, newAction)
            }
        )
    }

    val falseIndex = actionsFalse.indexOf(actionToEdit)
    if (falseIndex in actionsFalse.indices) {
        return copyBase(
            actionsFalse = actionsFalse.toMutableList().apply {
                removeAt(falseIndex)
                add(falseIndex, newAction)
            }
        )
    }

    conditionGroups.forEach { group ->
        val groupIndex = group.actions.indexOf(actionToEdit)
        if (groupIndex in group.actions.indices) {
            return copyBase(
                conditionGroups = conditionGroups.map { editedGroup ->
                    if (editedGroup.id != group.id) editedGroup
                    else editedGroup.copy(
                        actions = editedGroup.actions.toMutableList().apply {
                            removeAt(groupIndex)
                            add(groupIndex, newAction)
                        }
                    )
                }
            )
        }

        val groupFalseIndex = group.actionsFalse.indexOf(actionToEdit)
        if (groupFalseIndex in group.actionsFalse.indices) {
            return copyBase(
                conditionGroups = conditionGroups.map { editedGroup ->
                    if (editedGroup.id != group.id) editedGroup
                    else editedGroup.copy(
                        actionsFalse = editedGroup.actionsFalse.toMutableList().apply {
                            removeAt(groupFalseIndex)
                            add(groupFalseIndex, newAction)
                        }
                    )
                }
            )
        }
    }

    Log.e(TAG, "Can't find action to edit in provided event.")
    return this
}

/** Tag for logs. */
private const val TAG = "ReplaceActionInEvent"
