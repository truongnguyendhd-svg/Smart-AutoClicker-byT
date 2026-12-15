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

import com.buzbuz.smartautoclicker.core.database.entity.CompleteEventEntity
import com.buzbuz.smartautoclicker.core.database.entity.EventEntity
import com.buzbuz.smartautoclicker.core.base.identifier.Identifier
import com.buzbuz.smartautoclicker.core.base.interfaces.Prioritizable
import com.buzbuz.smartautoclicker.core.base.interfaces.sortedByPriority
import com.buzbuz.smartautoclicker.core.database.entity.EventType
import com.buzbuz.smartautoclicker.core.domain.model.action.mapper.toDomain
import com.buzbuz.smartautoclicker.core.domain.model.condition.ScreenCondition
import com.buzbuz.smartautoclicker.core.domain.model.condition.TriggerCondition
import com.buzbuz.smartautoclicker.core.domain.model.condition.toDomain
import com.buzbuz.smartautoclicker.core.database.entity.ConditionGroupEntity
import com.buzbuz.smartautoclicker.core.domain.model.action.Action
import com.buzbuz.smartautoclicker.core.domain.model.condition.Condition
import com.buzbuz.smartautoclicker.core.domain.model.condition.ConditionGroup

internal fun Event.toEntity(): EventEntity =
    when (this) {
        is ScreenEvent -> toEntity()
        is TriggerEvent -> toEntity()
    }

/** @return the entity equivalent of this event. */
private fun ScreenEvent.toEntity() = EventEntity(
    id = id.databaseId,
    scenarioId = scenarioId.databaseId,
    name = name,
    conditionOperator = conditionOperator,
    priority = priority,
    keepDetecting = keepDetecting,
    enabledOnStart = enabledOnStart,
    type = EventType.IMAGE_EVENT,
    detectionCooldownMs = cooldownMs,
)

private fun TriggerEvent.toEntity() : EventEntity =
    EventEntity(
        id = id.databaseId,
        scenarioId = scenarioId.databaseId,
        name = name,
        conditionOperator = conditionOperator,
        enabledOnStart = enabledOnStart,
        priority = -1,
        type = EventType.TRIGGER_EVENT,
    )


/** @return the complete event for this entity. */
internal fun CompleteEventEntity.toDomain(cleanIds: Boolean = false): Event =
    when (event.type) {
        EventType.IMAGE_EVENT -> toDomainScreenEvent(cleanIds)
        EventType.TRIGGER_EVENT -> toDomainTriggerEvent(cleanIds)
    }

/** @return the complete event for this entity. */
internal fun CompleteEventEntity.toDomainScreenEvent(cleanIds: Boolean = false): ScreenEvent {
    val conditionGroups = buildList { addAll(buildConditionGroups(cleanIds)) }

    return ScreenEvent(
        id = Identifier(id = event.id, asTemporary = cleanIds),
        scenarioId = Identifier(id = event.scenarioId, asTemporary = cleanIds),
        name= event.name,
        conditionOperator = event.conditionOperator,
        priority = event.priority,
        enabledOnStart = event.enabledOnStart,
        keepDetecting = event.keepDetecting == true,
        actions = actions.filter { !it.action.isIfFalse && it.action.groupId == null }
            .map { it.toDomain(cleanIds) }.sortedByPriority().toMutableList(),
        actionsFalse = actions.filter { it.action.isIfFalse && it.action.groupId == null }
            .map { it.toDomain(cleanIds) }.sortedByPriority().toMutableList(),
        conditions = conditions.filter { it.groupId == null }
            .mapNotNull { it.toDomain(cleanIds) as? ScreenCondition }.sortedByPriority().toMutableList(),
        conditionGroups = conditionGroups,
        cooldownMs = event.detectionCooldownMs ?: 0L,
    )
}

/** @return the complete trigger event for this entity. */
internal fun CompleteEventEntity.toDomainTriggerEvent(cleanIds: Boolean = false): TriggerEvent =
    TriggerEvent(
        id = Identifier(id = event.id, asTemporary = cleanIds),
        scenarioId = Identifier(id = event.scenarioId, asTemporary = cleanIds),
        name= event.name,
        conditionOperator = event.conditionOperator,
        enabledOnStart = event.enabledOnStart,
        actions = actions.filter { !it.action.isIfFalse && it.action.groupId == null }
            .map { it.toDomain(cleanIds) }.sortedByPriority().toMutableList(),
        conditions = conditions.filter { it.groupId == null }
            .mapNotNull { it.toDomain(cleanIds) as? TriggerCondition }.toMutableList(),
    )

/**
 * Build the condition groups of this event from their entities, and attach them their conditions and actions.
 *
 * @return the flat list of all the groups of this event, the tree being defined by the parent identifiers.
 */
private fun CompleteEventEntity.buildConditionGroups(cleanIds: Boolean): List<ConditionGroup> {
    if (conditionGroups.isEmpty()) return emptyList()

    // Create a group builder for each group entity, and index it by its database id
    data class GroupBuilder(
        val entity: ConditionGroupEntity,
        val conditions: MutableList<Condition> = mutableListOf(),
        val actions: MutableList<Action> = mutableListOf(),
        val falseActions: MutableList<Action> = mutableListOf(),
    )
    val builders = conditionGroups.associate { it.id to GroupBuilder(it) }

    // Attach the conditions to their group; the ones without group are the ones of the event itself
    conditions.forEach { conditionEntity ->
        conditionEntity.groupId?.let { groupId ->
            builders[groupId]?.conditions?.add(conditionEntity.toDomain(cleanIds))
        }
    }

    // Attach the actions to their group and branch; the ones without group are the ones of the event itself
    actions.forEach { completeAction ->
        completeAction.action.groupId?.let { groupId ->
            val builder = builders[groupId] ?: return@let
            if (completeAction.action.isIfFalse) builder.falseActions.add(completeAction.toDomain(cleanIds))
            else builder.actions.add(completeAction.toDomain(cleanIds))
        }
    }

    return builders.values.map { builder ->
        val groupEntity = builder.entity
        ConditionGroup(
            id = Identifier(id = groupEntity.id, asTemporary = cleanIds),
            eventId = Identifier(id = groupEntity.eventId, asTemporary = cleanIds),
            parentGroupId = groupEntity.parentGroupId?.let { Identifier(id = it, asTemporary = cleanIds) },
            conditionOperator = groupEntity.conditionOperator,
            isFalseBranch = groupEntity.isIfFalse,
            priority = groupEntity.priority,
            conditions = builder.conditions.sortedBy { (it as? Prioritizable)?.priority ?: 0 },
            actions = builder.actions.sortedByPriority().toList(),
            actionsFalse = builder.falseActions.sortedByPriority().toList(),
        )
    }
}

/** @return the entity equivalent of this condition group. */
internal fun ConditionGroup.toEntity(eventDbId: Long, parentGroupDbId: Long?) = ConditionGroupEntity(
    id = id.databaseId,
    eventId = eventDbId,
    parentGroupId = parentGroupDbId,
    isIfFalse = isFalseBranch,
    priority = priority,
    conditionOperator = conditionOperator,
)
