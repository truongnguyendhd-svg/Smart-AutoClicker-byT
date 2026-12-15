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
import com.buzbuz.smartautoclicker.core.database.entity.ActionType
import com.buzbuz.smartautoclicker.core.database.utils.assertColumnEquals
import com.buzbuz.smartautoclicker.core.database.utils.assertCountEquals
import com.buzbuz.smartautoclicker.core.database.utils.getInsertV23EmptyAction
import com.buzbuz.smartautoclicker.core.database.utils.getV26Actions

import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

import org.robolectric.annotation.Config

/** Tests the [Migration25to26]. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [Build.VERSION_CODES.Q])
class Migration25to26Tests {

    private companion object {
        private const val OLD_DB_VERSION = 25
        private const val NEW_DB_VERSION = 26

        private const val ACTION_TYPE_COLUMN = "type"
        private const val IS_IF_FALSE_COLUMN = "is_if_false"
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
    fun migrate_existingActions_keptAsIfTrue() {
        helper.createDatabase(dbPath, OLD_DB_VERSION).apply {
            execSQL(getInsertV23EmptyAction(1L, 1L, "pause", ActionType.PAUSE.name, 0))
            execSQL(getInsertV23EmptyAction(2L, 1L, "pause2", ActionType.PAUSE.name, 1))
            close()
        }

        val dbV26 = helper.runMigrationsAndValidate(dbPath, NEW_DB_VERSION, true, Migration25to26)

        dbV26.query(getV26Actions()).use { cursor ->
            cursor.assertCountEquals(2)

            cursor.moveToFirst()
            cursor.assertColumnEquals(ActionType.PAUSE.name, ACTION_TYPE_COLUMN)
            cursor.assertColumnEquals(false, IS_IF_FALSE_COLUMN)

            cursor.moveToNext()
            cursor.assertColumnEquals(false, IS_IF_FALSE_COLUMN)
        }

        dbV26.close()
    }
}
