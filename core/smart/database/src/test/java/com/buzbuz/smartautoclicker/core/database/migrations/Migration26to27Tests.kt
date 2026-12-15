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

import android.content.Context
import android.os.Build

import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry

import com.buzbuz.smartautoclicker.core.database.ClickDatabase
import com.buzbuz.smartautoclicker.core.database.utils.assertColumnEquals
import com.buzbuz.smartautoclicker.core.database.utils.assertColumnNull
import com.buzbuz.smartautoclicker.core.database.utils.assertCountEquals
import com.buzbuz.smartautoclicker.core.database.utils.getInsertV23EmptyAction
import com.buzbuz.smartautoclicker.core.database.utils.getV26Actions

import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

import org.robolectric.annotation.Config

/** Tests the [Migration26to27]. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [Build.VERSION_CODES.Q])
class Migration26to27Tests {

    private companion object {
        private const val OLD_DB_VERSION = 26
        private const val NEW_DB_VERSION = 27

        private const val GROUP_ID_COLUMN = "id"
        private const val GROUP_EVENT_ID_COLUMN = "eventId"
        private const val GROUP_PARENT_ID_COLUMN = "parentGroupId"
        private const val GROUP_IS_IF_FALSE_COLUMN = "is_if_false"
        private const val GROUP_PRIORITY_COLUMN = "priority"
        private const val GROUP_OPERATOR_COLUMN = "condition_operator"

        private const val GROUPS_QUERY = "SELECT * FROM condition_group_table ORDER BY id"
        private const val CONDITIONS_QUERY = "SELECT * FROM condition_table ORDER BY id"
    }

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        ClickDatabase::class.java,
    )

    private lateinit var dbPath: String

    @Before
    fun setUp() {
        dbPath = ApplicationProvider
            .getApplicationContext<Context>()
            .getDatabasePath("migration-test").path
    }

    @Test
    fun migrate_addsGroupIdColumnsWithNullValue() {
        helper.createDatabase(dbPath, OLD_DB_VERSION).apply {
            execSQL(getInsertV23EmptyAction(1L, 1L, "pause", "PAUSE", 0))
            close()
        }

        val dbV27 = helper.runMigrationsAndValidate(dbPath, NEW_DB_VERSION, true, Migration26to27)

        dbV27.query(getV26Actions()).use { cursor ->
            cursor.assertCountEquals(1)
            cursor.moveToFirst()
            cursor.assertColumnNull("groupId")
        }
    }

    @Test
    fun migrate_createsEmptyConditionGroupTable() {
        helper.createDatabase(dbPath, OLD_DB_VERSION).close()

        val dbV27 = helper.runMigrationsAndValidate(dbPath, NEW_DB_VERSION, true, Migration26to27)

        dbV27.query(GROUPS_QUERY).use { cursor ->
            cursor.assertCountEquals(0)
        }
    }

    @Test
    fun insertConditionGroups_afterMigration_canBeReadBack() {
        helper.createDatabase(dbPath, OLD_DB_VERSION).close()

        val dbV27 = helper.runMigrationsAndValidate(dbPath, NEW_DB_VERSION, true, Migration26to27)

        dbV27.execSQL(
            """
            INSERT INTO condition_group_table (eventId, parentGroupId, is_if_false, priority, condition_operator)
            VALUES (1, NULL, 0, 0, 0)
            """.trimIndent()
        )
        dbV27.execSQL(
            """
            INSERT INTO condition_group_table (eventId, parentGroupId, is_if_false, priority, condition_operator)
            VALUES (1, 1, 1, 1, 1)
            """.trimIndent()
        )

        dbV27.query(GROUPS_QUERY).use { cursor ->
            cursor.assertCountEquals(2)
            cursor.moveToFirst()
            cursor.assertColumnEquals(1L, GROUP_ID_COLUMN)
            cursor.assertColumnEquals(1L, GROUP_EVENT_ID_COLUMN)
            cursor.assertColumnNull(GROUP_PARENT_ID_COLUMN)
            cursor.assertColumnEquals(false, GROUP_IS_IF_FALSE_COLUMN)
            cursor.assertColumnEquals(0, GROUP_PRIORITY_COLUMN)
            cursor.assertColumnEquals(0, GROUP_OPERATOR_COLUMN)

            cursor.moveToNext()
            cursor.assertColumnEquals(2L, GROUP_ID_COLUMN)
            cursor.assertColumnEquals(1L, GROUP_EVENT_ID_COLUMN)
            cursor.assertColumnEquals(1L, GROUP_PARENT_ID_COLUMN)
            cursor.assertColumnEquals(true, GROUP_IS_IF_FALSE_COLUMN)
            cursor.assertColumnEquals(1, GROUP_PRIORITY_COLUMN)
            cursor.assertColumnEquals(1, GROUP_OPERATOR_COLUMN)
        }
    }

    @Test
    fun migrate_existingConditions_keptWithNullGroup() {
        helper.createDatabase(dbPath, OLD_DB_VERSION).apply {
            execSQL(
                """
                INSERT INTO condition_table (id, eventId, name, type, priority)
                VALUES (1, 1, 'condition', 'ON_IMAGE_DETECTED', 0)
                """.trimIndent()
            )
            close()
        }

        val dbV27 = helper.runMigrationsAndValidate(dbPath, NEW_DB_VERSION, true, Migration26to27)

        dbV27.query(CONDITIONS_QUERY).use { cursor ->
            cursor.assertCountEquals(1)
            cursor.moveToFirst()
            cursor.assertColumnEquals(1L, "id")
            cursor.assertColumnNull("groupId")
        }
    }
}
