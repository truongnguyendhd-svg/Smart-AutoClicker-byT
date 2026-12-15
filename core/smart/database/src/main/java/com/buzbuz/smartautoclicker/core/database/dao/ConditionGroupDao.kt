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
package com.buzbuz.smartautoclicker.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

import com.buzbuz.smartautoclicker.core.database.CONDITION_GROUP_TABLE
import com.buzbuz.smartautoclicker.core.database.entity.ConditionGroupEntity

/** Allows to access and edit the condition groups in the database. */
@Dao
abstract class ConditionGroupDao {

    /**
     * Get the list of condition groups for a given event.
     *
     * @param eventId the identifier of the event to get the condition groups from.
     * @return the list of condition groups for the event.
     */
    @Query("SELECT * FROM $CONDITION_GROUP_TABLE WHERE eventId=:eventId ORDER BY priority")
    abstract suspend fun getConditionGroups(eventId: Long): List<ConditionGroupEntity>

    /**
     * Add condition groups to the database.
     * @param groups the condition groups to be added.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun addConditionGroups(groups: List<ConditionGroupEntity>): List<Long>

    /**
     * Update condition groups in the database.
     * @param groups the condition groups to be updated.
     */
    @Update
    abstract suspend fun updateConditionGroups(groups: List<ConditionGroupEntity>)

    /**
     * Delete a list of condition groups in the database.
     * @param groups the condition groups to be removed.
     */
    @Delete
    abstract suspend fun deleteConditionGroups(groups: List<ConditionGroupEntity>)
}
