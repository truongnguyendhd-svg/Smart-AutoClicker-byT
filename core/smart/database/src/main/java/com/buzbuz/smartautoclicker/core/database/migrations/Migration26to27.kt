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
package com.buzbuz.smartautoclicker.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migration from database v26 to v27.
 *
 * Introduces the nested condition groups: a new condition_group_table defines the groups of conditions nested in
 * the "if true" and "if false" branches of an event, and the condition and action tables gain a groupId column
 * referencing the group owning them. Null for the conditions and actions of the event itself.
 */
object Migration26to27 : Migration(26, 27) {

    override fun migrate(db: SupportSQLiteDatabase) {
        // Conditions and actions can now belong to a condition group of their event
        db.execSQL("ALTER TABLE condition_table ADD COLUMN groupId INTEGER DEFAULT NULL")
        db.execSQL("ALTER TABLE action_table ADD COLUMN groupId INTEGER DEFAULT NULL")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS condition_group_table (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                eventId INTEGER NOT NULL,
                parentGroupId INTEGER,
                is_if_false INTEGER NOT NULL,
                priority INTEGER NOT NULL,
                condition_operator INTEGER NOT NULL DEFAULT 1,
                FOREIGN KEY(eventId) REFERENCES event_table(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(parentGroupId) REFERENCES condition_group_table(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_condition_group_table_eventId ON condition_group_table (eventId)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_condition_group_table_parentGroupId ON condition_group_table (parentGroupId)"
        )
    }
}
