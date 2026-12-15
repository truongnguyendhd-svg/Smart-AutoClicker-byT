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
package com.buzbuz.smartautoclicker.feature.smart.config.data.events

import com.buzbuz.smartautoclicker.core.domain.model.action.Action
import com.buzbuz.smartautoclicker.core.domain.model.action.ToggleEvent
import com.buzbuz.smartautoclicker.core.domain.model.condition.Condition
import com.buzbuz.smartautoclicker.core.domain.model.event.Event
import com.buzbuz.smartautoclicker.core.domain.model.scenario.Scenario
import com.buzbuz.smartautoclicker.feature.smart.config.data.ActionsEditor
import com.buzbuz.smartautoclicker.feature.smart.config.data.base.ListEditor

import kotlinx.coroutines.flow.StateFlow

internal abstract class EventsEditor<Item : Event, ChildCondition : Condition>(
    private val onDeleteEvent: (Item) -> Unit,
    canBeEmpty: Boolean,
    parentItem: StateFlow<Scenario?>,
): ListEditor<Item, Scenario>(canBeEmpty = canBeEmpty, parentItem = parentItem) {

    /**
     * Tells if the actions editor is currently editing the "if false" actions of the event, rather than the
     * regular "if true" ones. The very same editor is used for both: it is retargeted when the user opens the
     * actions of one branch or the other in the event dialog.
     */
    internal var isEditingFalseActions: Boolean = false
        private set

    val conditionsEditor: ListEditor<ChildCondition, Item> = ListEditor(
        onListUpdated = ::onEditedEventConditionsUpdated,
        canBeEmpty = false,
        parentItem = editedItem,
    )

    val actionsEditor = ActionsEditor(
        ::onEditedEventActionsUpdated,
        parentItem = editedItem
    )

    @Suppress("UNCHECKED_CAST")
    override fun startItemEdition(item: Item) {
        super.startItemEdition(item)
        isEditingFalseActions = false
        conditionsEditor.startEdition(item.conditions as? List<ChildCondition> ?: listOf())
        actionsEditor.startEdition(item.actions)
    }

    /** Start the edition of the "if true" actions of the currently edited event. */
    fun startTrueActionsEdition() {
        isEditingFalseActions = false
        actionsEditor.startEdition(editedItem.value?.actions ?: emptyList())
    }

    /** Start the edition of the "if false" actions of the currently edited event. */
    fun startFalseActionsEdition() {
        isEditingFalseActions = true
        actionsEditor.startEdition(editedItem.value?.actionsFalse ?: emptyList())
    }

    override fun deleteEditedItem() {
        val editedItem = editedItem.value ?: return
        onDeleteEvent(editedItem)
        super.deleteEditedItem()
    }

    override fun stopItemEdition() {
        actionsEditor.stopEdition()
        conditionsEditor.stopEdition()
        isEditingFalseActions = false
        super.stopItemEdition()
    }

    fun deleteAllEventToggleReferencing(event: Event) {
        val events = editedList.value ?: return

        val newEvents = events.mapNotNull { scenarioEvent ->
            if (scenarioEvent.id == event.id) return@mapNotNull null // Skip same item

            // The event toggles referencing the deleted event are removed from both actions branches
            val newActions = scenarioEvent.actions.map { it.withoutToggleReferencesTo(event) }
            val newFalseActions = scenarioEvent.actionsFalse.map { it.withoutToggleReferencesTo(event) }

            copyEventWithNewChildren(scenarioEvent, actions = newActions, falseActions = newFalseActions)
        }

        updateList(newEvents)
    }

    /** @return this action, without any event toggle referencing the provided event. */
    private fun Action.withoutToggleReferencesTo(event: Event): Action =
        if (this is ToggleEvent) {
            copy(
                eventToggles = eventToggles.mapNotNull { eventToggle ->
                    if (eventToggle.targetEventId == event.id) null else eventToggle
                }
            )
        } else this

    private fun onEditedEventActionsUpdated(actions: List<Action>) {
        editedItem.value?.let { event ->
            updateEditedItem(
                if (isEditingFalseActions) copyEventWithNewChildren(event, falseActions = actions)
                else copyEventWithNewChildren(event, actions = actions)
            )
        }
    }

    protected abstract fun onEditedEventConditionsUpdated(conditions: List<ChildCondition>)

    @Suppress("UNCHECKED_CAST")
    protected abstract fun copyEventWithNewChildren(
        event: Item,
        conditions: List<ChildCondition> = event.conditions as? List<ChildCondition> ?: listOf(),
        actions: List<Action> = event.actions,
        falseActions: List<Action> = event.actionsFalse,
    ): Item
}


