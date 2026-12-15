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

import com.buzbuz.smartautoclicker.core.base.identifier.Identifier
import com.buzbuz.smartautoclicker.core.domain.model.action.Action
import com.buzbuz.smartautoclicker.core.domain.model.action.ToggleEvent
import com.buzbuz.smartautoclicker.core.domain.model.condition.Condition
import com.buzbuz.smartautoclicker.core.domain.model.condition.ConditionGroup
import com.buzbuz.smartautoclicker.core.domain.model.condition.collectGroupIds
import com.buzbuz.smartautoclicker.core.domain.model.event.Event
import com.buzbuz.smartautoclicker.core.domain.model.scenario.Scenario
import com.buzbuz.smartautoclicker.feature.smart.config.data.ActionsEditor
import com.buzbuz.smartautoclicker.feature.smart.config.data.base.ListEditor

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal abstract class EventsEditor<Item : Event, ChildCondition : Condition>(
    private val onDeleteEvent: (Item) -> Unit,
    canBeEmpty: Boolean,
    parentItem: StateFlow<Scenario?>,
): ListEditor<Item, Scenario>(canBeEmpty = canBeEmpty, parentItem = parentItem) {

    /**
     * Tells if the actions editor is currently editing the "if false" actions, rather than the "if true" ones.
     * The branch edited is the one of the event root, or of the condition group being edited, see [editingGroupId].
     */
    internal var isEditingFalseActions: Boolean = false
        private set

    /**
     * The identifier of the condition group currently edited, or null if the root of the event is edited.
     *
     * When set, the conditions and actions editors are retargeted to the lists of this group: all the edition
     * overlays opened afterwards edit its content, and the write backs are routed to it.
     */
    private val _editingGroupId = MutableStateFlow<Identifier?>(null)
    val editingGroupId: StateFlow<Identifier?> = _editingGroupId

    /**
     * Snapshot of the edited event, taken when the edition of one of its condition groups starts. It is restored
     * if the user dismisses the group edition, reverting all changes made to the group.
     */
    private var eventSnapshotAtGroupEditionStart: Item? = null

    val conditionsEditor: ListEditor<ChildCondition, Item> = ListEditor(
        onListUpdated = ::onEditedEventConditionsUpdated,
        canBeEmpty = false,
        parentItem = editedItem,
    )

    val actionsEditor = ActionsEditor(
        ::onEditedEventActionsUpdated,
        parentItem = editedItem
    )

    /** @return the condition group of the edited event with the provided identifier, if any. */
    fun getEditedConditionGroup(groupId: Identifier): ConditionGroup? =
        editedItem.value?.conditionGroups?.find { it.id == groupId }

    /** @return the condition group currently edited, or null if the root of the event is edited. */
    fun getEditedConditionGroup(): ConditionGroup? =
        _editingGroupId.value?.let { getEditedConditionGroup(it) }

    @Suppress("UNCHECKED_CAST")
    override fun startItemEdition(item: Item) {
        super.startItemEdition(item)
        isEditingFalseActions = false
        _editingGroupId.value = null
        eventSnapshotAtGroupEditionStart = null
        conditionsEditor.startEdition(item.conditions as? List<ChildCondition> ?: listOf())
        actionsEditor.startEdition(item.actions)
    }

    /** Start the edition of the "if true" actions of the edited target, root of the event or condition group. */
    fun startTrueActionsEdition() {
        isEditingFalseActions = false
        actionsEditor.startEdition(getEditedTargetActions(false))
    }

    /** Start the edition of the "if false" actions of the edited target, root of the event or condition group. */
    fun startFalseActionsEdition() {
        isEditingFalseActions = true
        actionsEditor.startEdition(getEditedTargetActions(true))
    }

    private fun getEditedTargetActions(falseBranch: Boolean): List<Action> {
        val editedGroup = getEditedConditionGroup()
        return when {
            editedGroup != null -> if (falseBranch) editedGroup.actionsFalse else editedGroup.actions
            else -> editedItem.value?.let { if (falseBranch) it.actionsFalse else it.actions } ?: emptyList()
        }
    }

    /**
     * Start the edition of the condition group with the provided identifier in the edited event.
     *
     * The conditions and actions editors are retargeted to its content, and a snapshot of the event is taken so
     * that the changes can be reverted if the user dismisses the group edition.
     */
    fun startGroupEdition(groupId: Identifier) {
        val event = editedItem.value ?: return
        val group = getEditedConditionGroup(groupId) ?: return

        eventSnapshotAtGroupEditionStart = event
        _editingGroupId.value = groupId
        isEditingFalseActions = false

        @Suppress("UNCHECKED_CAST")
        conditionsEditor.startEdition(group.conditions as? List<ChildCondition> ?: listOf())
        actionsEditor.startEdition(group.actions)
    }

    /** Add a condition group to the edited event and start its edition. */
    fun addConditionGroup(group: ConditionGroup) {
        val event = editedItem.value ?: return
        updateEditedItem(event.copyBase(conditionGroups = event.conditionGroups + group) as Item)
    }

    /** Validate the edition of the currently edited condition group: its changes are already applied to the event. */
    fun upsertEditedConditionGroup() {
        stopGroupEdition(discardChanges = false)
    }

    /** Dismiss the edition of the currently edited condition group: all changes made to it are reverted. */
    fun dismissEditedConditionGroup() {
        stopGroupEdition(discardChanges = true)
    }

    /** Delete the condition group being edited, and all the groups and actions nested in it. */
    fun deleteEditedConditionGroup() {
        val event = editedItem.value ?: return
        val groupId = _editingGroupId.value ?: return
        val group = getEditedConditionGroup(groupId) ?: return

        val removedGroupIds = group.collectGroupIds(event.conditionGroups)
        updateEditedItem(
            event.copyBase(conditionGroups = event.conditionGroups.filter { it.id !in removedGroupIds }) as Item
        )

        stopGroupEdition(discardChanges = false)
    }

    /** Tells if the currently edited condition group has changes compared to the snapshot taken at its opening. */
    fun hasGroupEditionModifications(): Boolean =
        _editingGroupId.value != null && editedItem.value != eventSnapshotAtGroupEditionStart

    /** Stop the edition of the currently edited condition group. */
    private fun stopGroupEdition(discardChanges: Boolean) {
        if (discardChanges) eventSnapshotAtGroupEditionStart?.let { updateEditedItem(it) }
        eventSnapshotAtGroupEditionStart = null
        _editingGroupId.value = null

        // Retarget the editors back to the root lists of the event
        val event = editedItem.value
        @Suppress("UNCHECKED_CAST")
        conditionsEditor.startEdition(event?.conditions as? List<ChildCondition> ?: listOf())
        actionsEditor.startEdition(event?.actions ?: emptyList())
        isEditingFalseActions = false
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
        _editingGroupId.value = null
        eventSnapshotAtGroupEditionStart = null
        super.stopItemEdition()
    }

    fun deleteAllEventToggleReferencing(event: Event) {
        val events = editedList.value ?: return

        val newEvents = events.mapNotNull { scenarioEvent ->
            if (scenarioEvent.id == event.id) return@mapNotNull null // Skip same item

            // The event toggles referencing the deleted event are removed from all the actions of the scenario event
            val newActions = scenarioEvent.actions.map { it.withoutToggleReferencesTo(event) }
            val newFalseActions = scenarioEvent.actionsFalse.map { it.withoutToggleReferencesTo(event) }
            val newGroups = scenarioEvent.conditionGroups.map { group ->
                group.copy(
                    actions = group.actions.map { it.withoutToggleReferencesTo(event) },
                    actionsFalse = group.actionsFalse.map { it.withoutToggleReferencesTo(event) },
                )
            }

            copyEventWithNewChildren(scenarioEvent, actions = newActions, falseActions = newFalseActions, conditionGroups = newGroups)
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
        val editedEvent = editedItem.value ?: return
        val groupId = _editingGroupId.value

        updateEditedItem(
            when {
                groupId != null -> editedEvent.withGroupActions(groupId, isEditingFalseActions, actions)
                isEditingFalseActions -> copyEventWithNewChildren(editedEvent, falseActions = actions)
                else -> copyEventWithNewChildren(editedEvent, actions = actions)
            }
        )
    }

    /** @return the event, with the branch actions of the group provided replaced by the new ones. */
    protected fun Item.withGroupActions(groupId: Identifier, falseBranch: Boolean, actions: List<Action>): Item {
        val newGroups = conditionGroups.map { group ->
            when {
                group.id != groupId -> group
                falseBranch -> group.copy(actionsFalse = actions)
                else -> group.copy(actions = actions)
            }
        }

        return copyBase(conditionGroups = newGroups) as Item
    }

    /** @return the event, with the conditions of the group provided replaced by the new ones. */
    protected fun Item.withGroupConditions(groupId: Identifier, conditions: List<Condition>): Item {
        val newGroups = conditionGroups.map { group ->
            if (group.id != groupId) group else group.copy(conditions = conditions)
        }

        return copyBase(conditionGroups = newGroups) as Item
    }

    protected abstract fun onEditedEventConditionsUpdated(conditions: List<ChildCondition>)

    @Suppress("UNCHECKED_CAST")
    protected abstract fun copyEventWithNewChildren(
        event: Item,
        conditions: List<ChildCondition> = event.conditions as? List<ChildCondition> ?: listOf(),
        actions: List<Action> = event.actions,
        falseActions: List<Action> = event.actionsFalse,
        conditionGroups: List<ConditionGroup> = event.conditionGroups,
    ): Item
}
