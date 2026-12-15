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
package com.buzbuz.smartautoclicker.feature.smart.config.ui.event

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope

import com.buzbuz.smartautoclicker.core.base.identifier.Identifier
import com.buzbuz.smartautoclicker.core.domain.model.ConditionOperator
import com.buzbuz.smartautoclicker.core.domain.model.condition.ConditionGroup
import com.buzbuz.smartautoclicker.core.domain.model.condition.ScreenCondition
import com.buzbuz.smartautoclicker.core.domain.model.condition.TriggerCondition
import com.buzbuz.smartautoclicker.core.domain.model.condition.getDepth
import com.buzbuz.smartautoclicker.core.domain.model.condition.getFalseChildGroups
import com.buzbuz.smartautoclicker.core.domain.model.condition.getTrueChildGroups
import com.buzbuz.smartautoclicker.core.domain.model.action.Action
import com.buzbuz.smartautoclicker.core.domain.model.event.Event
import com.buzbuz.smartautoclicker.core.domain.model.event.ScreenEvent
import com.buzbuz.smartautoclicker.core.domain.model.event.TriggerEvent
import com.buzbuz.smartautoclicker.core.domain.model.event.getFalseBranchConditionGroups
import com.buzbuz.smartautoclicker.core.domain.model.event.getTrueBranchConditionGroups
import com.buzbuz.smartautoclicker.core.domain.model.scenario.Scenario
import com.buzbuz.smartautoclicker.core.settings.domain.SettingsRepository
import com.buzbuz.smartautoclicker.core.ui.bindings.dropdown.TimeUnitDropDownItem
import com.buzbuz.smartautoclicker.core.common.tutorial.domain.MonitoredViewsManager
import com.buzbuz.smartautoclicker.core.common.tutorial.domain.TutorialRepository
import com.buzbuz.smartautoclicker.core.common.tutorial.domain.model.monitoring.MonitoredViewType
import com.buzbuz.smartautoclicker.feature.smart.config.domain.EditionRepository
import com.buzbuz.smartautoclicker.feature.smart.config.domain.usecase.condition.GetImageConditionBitmapJobUseCase
import com.buzbuz.smartautoclicker.feature.smart.config.ui.common.uistate.action.getIconRes
import com.buzbuz.smartautoclicker.feature.smart.config.ui.common.uistate.condition.getIconRes
import com.buzbuz.smartautoclicker.feature.smart.config.ui.common.uistate.condition.toUiScreenCondition

import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

/** The maximum number of nested condition groups, counted from the branches of the event. */
private const val MAX_CONDITION_GROUPS_DEPTH = 3

@OptIn(FlowPreview::class)
class EventDialogViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val getImageConditionBitmapJobUseCase: GetImageConditionBitmapJobUseCase,
    private val editionRepository: EditionRepository,
    private val monitoredViewsManager: MonitoredViewsManager,
    private val settingsRepository: SettingsRepository,
    private val tutorialRepository: TutorialRepository,
) : ViewModel() {

    private val userEventCooldownTimeUnit: MutableStateFlow<TimeUnitDropDownItem?> =
        MutableStateFlow(editionRepository.editionState.getEditedEvent()?.getInitialCooldownTimeUnit())

    private var cachedCooldownMs: Long = (editionRepository.editionState.getEditedEvent() as? ScreenEvent)
        ?.cooldownMs?.takeIf { it > 0 }
        ?: 100L

    /** Tells if the user is currently editing an event. If that's not the case, dialog should be closed. */
    val isEditingEvent: Flow<Boolean> = editionRepository.isEditingEvent
        .distinctUntilChanged()
        .debounce(1000.milliseconds)

    val uiState: StateFlow<EventDialogUiState?> = combine(
        editionRepository.editionState.editedEventState,
        editionRepository.editedConditionGroupId,
        userEventCooldownTimeUnit,
    ) { eventsState, editedGroupId, cooldownTimeUnit ->
        val event = eventsState.value ?: return@combine null

        when (event) {
            is ScreenEvent -> event.toScreenEventUiState(
                hasUnsavedModifications = eventsState.hasChanged,
                canBeSaved = if (editedGroupId == null) eventsState.canBeSaved else isEditedConditionGroupComplete(),
                cooldownTimeUnit = cooldownTimeUnit ?: TimeUnitDropDownItem.Seconds,
                editedGroupId = editedGroupId,
            )
            is TriggerEvent -> event.toTriggerEventUiState(eventsState.hasChanged, eventsState.canBeSaved)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(3_000), null)

    /** Tells if a condition group of the edited event is currently edited, rather than the root of the event. */
    fun isEditingConditionGroup(): Boolean =
        editionRepository.getEditedConditionGroup() != null

    /** @return the identifier of the condition group currently edited, or null if the root of the event is edited. */
    fun getEditedConditionGroupId(): Identifier? =
        editionRepository.getEditedConditionGroup()?.id

    fun isConfiguringScreenEvent(): Boolean =
        editionRepository.editionState.getEditedEvent() is ScreenEvent

    fun hasUnsavedModifications(): Boolean =
        if (isEditingConditionGroup()) editionRepository.hasGroupEditionModifications()
        else uiState.value?.hasUnsavedModifications == true

    fun isEventHaveRelatedActions(): Boolean =
        editionRepository.editionState.isEditedEventReferencedByAction()

    fun isLegacyActionUiEnabled(): Boolean =
        settingsRepository.isLegacyActionUiEnabled() && !tutorialRepository.isTutorialStarted()

    fun getTryInfo(): Pair<Scenario, ScreenEvent>? {
        val scenario = editionRepository.editionState.getScenario() ?: return null
        val event = (editionRepository.editionState.getEditedEvent() as? ScreenEvent) ?: return null

        return scenario to event
    }

    fun getConditionBitmap(condition: ScreenCondition.Image, onBitmapLoaded: (Bitmap?) -> Unit): Job =
        getImageConditionBitmapJobUseCase(viewModelScope, condition, onBitmapLoaded)

    fun setEventName(newName: String) {
        updateEditedEvent { oldValue -> oldValue.copyBase(name = newName) }
    }

    fun setConditionOperator(@ConditionOperator operator: Int) {
        val editedGroupId = getEditedConditionGroupId()

        if (editedGroupId == null) {
            updateEditedEvent { oldValue -> oldValue.copyBase(conditionOperator = operator) }
        } else {
            updateEditedEvent { oldValue ->
                oldValue.copyBase(
                    conditionGroups = oldValue.conditionGroups.map { group ->
                        if (group.id != editedGroupId) group else group.copy(conditionOperator = operator)
                    }
                )
            }
        }
    }

    /** Start the edition of the condition group with the provided identifier of the edited event. */
    fun startGroupEdition(groupId: Identifier) {
        editionRepository.startGroupEdition(groupId)
    }

    /**
     * Create a new condition group nested in the provided branch of the edited target, and start its edition.
     *
     * @param isFalseBranch true to nest the group in the "if false" branch, false for the "if true" one.
     * @return the identifier of the created group, or null if it could not be created.
     */
    fun addConditionGroup(isFalseBranch: Boolean): Identifier? {
        val event = editionRepository.editionState.getEditedEvent() ?: return null
        val parentGroupId = getEditedConditionGroupId()

        if (parentGroupId == null && event !is ScreenEvent) return null

        val siblingsCount = event.conditionGroups.count { group ->
            group.parentGroupId == parentGroupId && group.isFalseBranch == isFalseBranch
        }
        val newGroup = editionRepository.editedItemsBuilder.createNewConditionGroup(
            parentGroupId = parentGroupId,
            isFalseBranch = isFalseBranch,
            priority = siblingsCount,
        )

        editionRepository.addConditionGroup(newGroup)
        editionRepository.startGroupEdition(newGroup.id)
        return newGroup.id
    }

    /** Validate the edition of the currently edited condition group. */
    fun upsertEditedConditionGroup() {
        editionRepository.upsertEditedConditionGroup()
    }

    /** Dismiss the edition of the currently edited condition group: all changes made to it are reverted. */
    fun dismissEditedConditionGroup() {
        editionRepository.dismissEditedConditionGroup()
    }

    /** Delete the condition group currently edited, and all the groups and actions nested in it. */
    fun deleteEditedConditionGroup() {
        editionRepository.deleteEditedConditionGroup()
    }

    private fun isEditedConditionGroupComplete(): Boolean =
        editionRepository.getEditedConditionGroup()?.isComplete() ?: false

    fun toggleEventState() {
        updateEditedEvent { oldValue ->
            oldValue.copyBase(enabledOnStart = !oldValue.enabledOnStart)
        }
    }

    /** Start the edition of the "if true" actions of the edited target, before opening the actions overlay. */
    fun startTrueActionsEdition() {
        editionRepository.startTrueActionsEdition()
    }

    /** Start the edition of the "if false" actions of the edited target, before opening the actions overlay. */
    fun startFalseActionsEdition() {
        editionRepository.startFalseActionsEdition()
    }

    fun toggleKeepDetectingState() {
        updateEditedEvent { oldValue ->
            if (oldValue is ScreenEvent) oldValue.copy(keepDetecting = !oldValue.keepDetecting)
            else oldValue
        }
    }

    fun toggleCooldownState() {
        updateEditedEvent { oldValue ->
            if (oldValue is ScreenEvent) {
                if (oldValue.cooldownMs == 0L) {
                    val unit = if (cachedCooldownMs == 100L) TimeUnitDropDownItem.Milliseconds else userEventCooldownTimeUnit.value ?: TimeUnitDropDownItem.Milliseconds
                    userEventCooldownTimeUnit.update { unit }
                    oldValue.copy(cooldownMs = cachedCooldownMs)
                } else {
                    oldValue.copy(cooldownMs = 0L)
                }
            } else oldValue
        }
    }

    fun setCooldownTimeUnit(timeUnit: TimeUnitDropDownItem) {
        userEventCooldownTimeUnit.update { timeUnit }
    }

    fun setCooldownValue(value: Long?) {
        if (value == null || value <= 0L) return
        val timeUnit = userEventCooldownTimeUnit.value ?: return

        val newCooldownMs = when (timeUnit) {
            TimeUnitDropDownItem.Minutes -> value * 60000
            TimeUnitDropDownItem.Seconds -> value * 1000
            else -> value
        }
        cachedCooldownMs = newCooldownMs

        updateEditedEvent { oldValue ->
            if (oldValue is ScreenEvent) oldValue.copy(cooldownMs = newCooldownMs)
            else oldValue
        }
    }

    fun monitorViews(conditionsField: View, conditionOperatorAndView: View, conditionOperatorOrView: View, actionsField: View, initialStateField: View, saveButton: View) {
        monitoredViewsManager.apply {
            attach(MonitoredViewType.EVENT_DIALOG_FIELD_CONDITIONS, conditionsField)
            attach(MonitoredViewType.EVENT_DIALOG_FIELD_OPERATOR_ITEM_AND, conditionOperatorAndView)
            attach(MonitoredViewType.EVENT_DIALOG_FIELD_OPERATOR_ITEM_OR, conditionOperatorOrView)
            attach(MonitoredViewType.EVENT_DIALOG_FIELD_ACTIONS, actionsField)
            attach(MonitoredViewType.EVENT_DIALOG_FIELD_INITIAL_STATE, initialStateField)
            attach(MonitoredViewType.EVENT_DIALOG_BUTTON_SAVE, saveButton)
        }
    }

    fun stopViewMonitoring() {
        monitoredViewsManager.apply {
            detach(MonitoredViewType.EVENT_DIALOG_BUTTON_SAVE)
            detach(MonitoredViewType.EVENT_DIALOG_FIELD_INITIAL_STATE)
            detach(MonitoredViewType.EVENT_DIALOG_FIELD_OPERATOR_ITEM_OR)
            detach(MonitoredViewType.EVENT_DIALOG_FIELD_OPERATOR_ITEM_AND)
            detach(MonitoredViewType.EVENT_DIALOG_FIELD_ACTIONS)
            detach(MonitoredViewType.EVENT_DIALOG_FIELD_CONDITIONS)
        }
    }

    private fun updateEditedEvent(closure: (oldValue: Event) -> Event?) {
        editionRepository.editionState.getEditedEvent()?.let { oldValue ->
            viewModelScope.launch {
                closure(oldValue)?.let { newValue ->
                    editionRepository.updateEditedEvent(newValue)
                }
            }
        }
    }

    private fun ScreenEvent.toScreenEventUiState(
        hasUnsavedModifications: Boolean,
        canBeSaved: Boolean,
        cooldownTimeUnit: TimeUnitDropDownItem,
        editedGroupId: Identifier?,
    ): EventDialogUiState.ScreenEvent {
        val editedGroup = editedGroupId?.let { findConditionGroup(it) }

        return EventDialogUiState.ScreenEvent(
            canBeSaved = canBeSaved,
            hasUnsavedModifications = if (editedGroup == null) hasUnsavedModifications
                else editionRepository.hasGroupEditionModifications(),
            name = name,
            nameError = name.isEmpty(),
            enabledOnStart = enabledOnStart,
            conditionOperator = editedGroup?.conditionOperator ?: conditionOperator,
            keepDetecting = keepDetecting,
            canTryEvent = isComplete(),
            cooldownEnabled = cooldownMs > 0L,
            cooldownUnit = cooldownTimeUnit,
            cooldownValue = when (cooldownTimeUnit) {
                TimeUnitDropDownItem.Minutes -> cooldownMs / 60000L
                TimeUnitDropDownItem.Seconds -> cooldownMs / 1000L
                else -> cooldownMs
            }.toString(),
            actionsItems = (editedGroup?.actions ?: actions).toActionsChildrenItem(),
            actionsFalseItems = (editedGroup?.actionsFalse ?: actionsFalse).toActionsChildrenItem(),
            imageConditionsItems = ((editedGroup?.conditions as? List<ScreenCondition>) ?: conditions).map { condition ->
                condition.toUiScreenCondition(
                    context = appContext,
                    shortThreshold = true,
                    inError = !condition.isComplete(),
                )
            },
            conditionGroupsItems = (editedGroup?.getTrueChildGroups(conditionGroups) ?: getTrueBranchConditionGroups())
                .toConditionGroupsChildrenItem(),
            conditionGroupsFalseItems = (editedGroup?.getFalseChildGroups(conditionGroups) ?: getFalseBranchConditionGroups())
                .toConditionGroupsChildrenItem(),
            editedGroup = editedGroup?.toUiState(conditionGroups),
        )
    }

    private fun ScreenEvent.findConditionGroup(groupId: Identifier): ConditionGroup? =
        conditionGroups.find { it.id == groupId }

    private fun ConditionGroup.toUiState(allGroups: List<ConditionGroup>): ConditionGroupUiState = ConditionGroupUiState(
        groupId = id,
        depth = getDepth(allGroups),
        canAddNestedGroups = getDepth(allGroups) < MAX_CONDITION_GROUPS_DEPTH,
        conditionsItems = (conditions as? List<ScreenCondition> ?: emptyList()).map { condition ->
            condition.toUiScreenCondition(
                context = appContext,
                shortThreshold = true,
                inError = !condition.isComplete(),
            )
        },
        actionsItems = actions.toActionsChildrenItem(),
        actionsFalseItems = actionsFalse.toActionsChildrenItem(),
        conditionGroupsItems = getTrueChildGroups(allGroups).toConditionGroupsChildrenItem(),
        conditionGroupsFalseItems = getFalseChildGroups(allGroups).toConditionGroupsChildrenItem(),
    )

    private fun TriggerEvent.toTriggerEventUiState(
        hasUnsavedModifications: Boolean,
        canBeSaved: Boolean,
    ) = EventDialogUiState.TriggerEvent(
        canBeSaved = canBeSaved,
        hasUnsavedModifications = hasUnsavedModifications,
        name = name,
        nameError = name.isEmpty(),
        enabledOnStart = enabledOnStart,
        conditionOperator = conditionOperator,
        actionsItems = actions.toActionsChildrenItem(),
        triggerConditionsItems = conditions.toTriggerConditionsChildrenItem(),
        conditionGroupsItems = emptyList(),
        conditionGroupsFalseItems = emptyList(),
    )

    private fun List<ConditionGroup>.toConditionGroupsChildrenItem(): List<EventChildrenItem> = map { group ->
        EventChildrenItem(
            id = group.id,
            iconRes = group.getGroupIconRes(),
            isInError = !group.isComplete(),
        )
    }

    private fun ConditionGroup.getGroupIconRes(): Int =
        com.buzbuz.smartautoclicker.feature.smart.config.R.drawable.ic_condition_group

    private fun List<TriggerCondition>.toTriggerConditionsChildrenItem(): List<EventChildrenItem> = map { condition ->
        EventChildrenItem(
            iconRes = condition.getIconRes(),
            isInError = !condition.isComplete(),
        )
    }

    private fun List<Action>.toActionsChildrenItem(): List<EventChildrenItem> = map { action ->
        EventChildrenItem(
            iconRes = action.getIconRes(),
            isInError = !action.isComplete(),
        )
    }

    private fun Event.getInitialCooldownTimeUnit(): TimeUnitDropDownItem? =
        if (this is ScreenEvent) {
            when {
                cooldownMs > 60000 && cooldownMs % 60000 == 0L -> TimeUnitDropDownItem.Minutes
                cooldownMs > 1000 && cooldownMs % 1000 == 0L -> TimeUnitDropDownItem.Seconds
                else -> TimeUnitDropDownItem.Milliseconds
            }
        } else null
}
