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
package com.buzbuz.smartautoclicker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

import com.buzbuz.smartautoclicker.core.base.interfaces.EntityWithId
import com.buzbuz.smartautoclicker.core.database.CONDITION_GROUP_TABLE

import kotlinx.serialization.Serializable

/**
 * Entity defining a condition group nested in the "if true" or "if false" branch of an event.
 *
 * A condition group is a set of conditions evaluated when the branch of its parent is executed. When its conditions
 * are fulfilled, the "if true" actions of the group are executed; when they are not, its "if false" actions are.
 * A group can itself contain groups in either branch, allowing nested conditions.
 *
 * The conditions of a group are the [ConditionEntity] having their [ConditionEntity.groupId] set to this group id.
 * The actions of a group are the [ActionEntity] having their [ActionEntity.groupId] set to this group id; their
 * [ActionEntity.isIfFalse] value selects the branch of the group they belong to.
 *
 * A group with a null [parentGroupId] is a direct child of its event; it is evaluated at the end of the branch of
 * its [isIfFalse] value. A group with a parent is evaluated at the end of the matching branch of its parent group.
 *
 * @param id unique identifier for a condition group. Also the primary key in the table.
 * @param eventId identifier of this group's event. Reference the key [EventEntity.id] in event_table.
 * @param parentGroupId identifier of the parent group, or null if this group is a direct child of the event.
 * @param isIfFalse true if this group is nested in the "if false" branch of its parent, false for the "if true" one.
 * @param priority the evaluation order of this group within the branch of its parent. Lowest first.
 * @param conditionOperator the operator applied between the conditions of this group. 1 for AND, 0 for OR, as
 * defined in [com.buzbuz.smartautoclicker.core.domain.model.ConditionOperator].
 */
@Entity(
    tableName = CONDITION_GROUP_TABLE,
    indices = [Index("eventId"), Index("parentGroupId")],
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["id"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ConditionGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["parentGroupId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ]
)
@Serializable
data class ConditionGroupEntity(
    @PrimaryKey(autoGenerate = true) override var id: Long,
    @ColumnInfo(name = "eventId") var eventId: Long,
    @ColumnInfo(name = "parentGroupId") var parentGroupId: Long? = null,
    @ColumnInfo(name = "is_if_false") val isIfFalse: Boolean = false,
    @ColumnInfo(name = "priority") val priority: Int = 0,
    @ColumnInfo(name = "condition_operator", defaultValue = "1") val conditionOperator: Int = 1,
) : EntityWithId
