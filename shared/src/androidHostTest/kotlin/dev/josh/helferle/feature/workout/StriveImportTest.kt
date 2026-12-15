package dev.josh.helferle.feature.workout

import androidx.compose.runtime.Composable
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.workout.data.SqlDelightWorkoutRepository
import dev.josh.helferle.feature.workout.domain.NoteKind
import dev.josh.helferle.feature.workout.domain.Session
import dev.josh.helferle.feature.workout.domain.WorkoutRows
import dev.josh.helferle.feature.workout.strive.NotAStriveBackupException
import dev.josh.helferle.feature.workout.strive.SourceDatabase
import dev.josh.helferle.feature.workout.strive.SourceRow
import dev.josh.helferle.feature.workout.strive.StriveFiles
import dev.josh.helferle.feature.workout.strive.StriveImport
import dev.josh.helferle.feature.workout.ui.ImportState
import dev.josh.helferle.feature.workout.ui.WorkoutImportViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A made-up backup with the table layout of Strive, reduced to the columns that are read. */
private class FakeBackup : StriveFiles {
    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)

    fun execute(sql: String) {
        driver.execute(null, sql, 0)
    }

    fun createTables() {
        listOf(
            "exercises (id TEXT, name_de TEXT, name_en TEXT, name_es TEXT, name_fr TEXT, name_it TEXT, " +
                "name_pl TEXT, category TEXT, body_parts TEXT)",
            "routines (id TEXT, name TEXT)",
            "routine_logs (id TEXT, name TEXT, created_at INTEGER, started_at INTEGER, ended_at INTEGER)",
            "routine_exercise_logs (id TEXT, routine_log_id TEXT, exercise_id TEXT, \"order\" INTEGER)",
            "routine_exercise_set_logs (id TEXT, routine_exercise_log_id TEXT, \"order\" INTEGER, reps INTEGER, " +
                "weight REAL, is_weight_unit_metric INTEGER, distance REAL, is_distance_unit_metric INTEGER, " +
                "kcal REAL, rpe REAL, type TEXT)",
            "notes (id TEXT, title TEXT, note_text TEXT, created_at INTEGER)",
            "routine_exercise_notes (id TEXT, type TEXT, owner_id TEXT, note TEXT, created_at INTEGER)",
            "routine_notes (id TEXT, owner_id TEXT, note TEXT, created_at INTEGER)",
        ).forEach { execute("CREATE TABLE $it") }
    }

    fun fill() {
        createTables()
        execute("INSERT INTO exercises (id, name_de, name_en, category) VALUES ('1', 'Klimmzug', 'Pull-up', 'reps')")
        execute("INSERT INTO exercises (id, name_de, name_en) VALUES ('2', '', 'Row')")
        execute("INSERT INTO routines VALUES ('r', 'Back day')")
        execute("INSERT INTO routine_logs VALUES ('s', 'Monday', 100, 100, 200)")
        execute("INSERT INTO routine_exercise_logs VALUES ('e', 's', '1', 0)")
        execute("INSERT INTO routine_exercise_set_logs VALUES ('a', 'e', 0, 8, 100, 1, NULL, 1, NULL, NULL, 'warmup')")
        execute("INSERT INTO routine_exercise_set_logs VALUES ('b', 'e', 1, 5, 100, 0, NULL, 1, NULL, 8.5, 'none')")
        execute("INSERT INTO notes VALUES ('n1', 'BJJ', 'Hüfte hoch', 300)")
        execute("INSERT INTO routine_exercise_notes VALUES ('n2', 'log', 'e', 'Wide grip', 301)")
        execute("INSERT INTO routine_exercise_notes VALUES ('n3', 'exercise', '1', 'Full range', 302)")
        execute("INSERT INTO routine_notes VALUES ('n4', 's', 'No energy', 303)")
        execute("INSERT INTO routine_notes VALUES ('n5', 'r', 'Stretch after', 304)")
        execute("INSERT INTO routine_exercise_notes VALUES ('n6', 'log', 'gone', 'Orphan', 305)")
    }

    @Composable
    override fun rememberPicker(onPicked: (String?) -> Unit): () -> Unit = {}

    override suspend fun <T> read(
        file: String,
        block: (SourceDatabase) -> T,
    ): T =
        block(
            object : SourceDatabase {
                override fun <R> query(
                    sql: String,
                    map: (SourceRow) -> R,
                ): List<R> =
                    driver
                        .executeQuery(
                            identifier = null,
                            sql = sql,
                            mapper = { cursor ->
                                val row =
                                    object : SourceRow {
                                        override fun string(column: Int) = cursor.getString(column)

                                        override fun long(column: Int) = cursor.getLong(column)

                                        override fun double(column: Int) = cursor.getDouble(column)
                                    }
                                QueryResult.Value(buildList { while (cursor.next().value) add(map(row)) })
                            },
                            parameters = 0,
                        ).value
            },
        )
}

class StriveImportTest {
    private val backup = FakeBackup()
    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { HelferleDatabase.Schema.create(it) }
    private val repository = SqlDelightWorkoutRepository(HelferleDatabase(driver))
    private var nextId = 0
    private val import =
        StriveImport(backup, repository, IdGenerator { "id-${nextId++}" }, TimeProvider { 1 })

    @Test
    fun importsWorkoutsWithMillisKilogramsAndNameFallback() =
        runTest {
            backup.fill()

            val summary = import.import("file")

            val rows = repository.loadAll()
            assertEquals(1, summary.workouts)
            assertEquals(2, summary.sets)
            assertEquals(6, summary.notes)
            assertEquals(0, summary.skipped)
            assertEquals(listOf("Klimmzug", "Row"), rows.exercises.map { it.name })
            assertEquals(100_000, rows.sessions.single().startedAt)
            assertEquals(200_000, rows.sessions.single().endedAt)
            assertEquals(listOf(true, false), rows.sets.map { it.isWarmup })
            assertEquals(100.0, rows.sets[0].weightKg)
            assertEquals(45.359237, rows.sets[1].weightKg!!, absoluteTolerance = 0.000001)
        }

    @Test
    fun notesKeepTheirOwnerAndOrphansGoToTheJournal() =
        runTest {
            backup.fill()

            import.import("file")

            val rows = repository.loadAll()
            val notes = rows.notes.associateBy { it.sourceId }
            assertEquals("Hüfte hoch", notes.getValue("n1").body)
            assertEquals(NoteKind.SESSION_EXERCISE, notes.getValue("n2").kind)
            assertEquals(rows.sessionExercises.single().id, notes.getValue("n2").ownerId)
            assertEquals(NoteKind.EXERCISE, notes.getValue("n3").kind)
            assertEquals(NoteKind.SESSION, notes.getValue("n4").kind)
            assertEquals(rows.sessions.single().id, notes.getValue("n4").ownerId)
            assertEquals(NoteKind.JOURNAL, notes.getValue("n5").kind)
            assertEquals("Back day", notes.getValue("n5").title)
            assertEquals(NoteKind.JOURNAL, notes.getValue("n6").kind)
        }

    @Test
    fun importingTheSameFileAgainChangesNothing() =
        runTest {
            backup.fill()
            assertFalse(import.wouldOverwrite())
            import.import("file")
            val before = repository.loadAll()

            assertTrue(import.wouldOverwrite())
            val summary = import.import("file")

            assertEquals(0, summary.added)
            assertEquals(0, summary.updated)
            assertEquals(before, repository.loadAll())
        }

    @Test
    fun aNewerFileWinsButTrashedRowsStayTrashed() =
        runTest {
            backup.fill()
            import.import("file")
            driver.execute(null, "UPDATE workout_session SET name = 'Edited here', deleted_at = 5", 0)
            backup.execute("UPDATE routine_logs SET name = 'Tuesday'")
            backup.execute("INSERT INTO notes VALUES ('n7', 'BJJ', 'New', 400)")

            val summary = import.import("file")

            assertEquals(1, summary.added)
            assertEquals(1, summary.updated)
            assertEquals(
                "Tuesday",
                repository
                    .loadAll()
                    .sessions
                    .single()
                    .name,
            )
            assertEquals(5, deletedAtOfSession())
        }

    @Test
    fun rowsMadeHereAreNotTouched() =
        runTest {
            backup.fill()
            val own = Session("own", null, "Made here", 1, null)
            repository.save(WorkoutRows(sessions = listOf(own)), WorkoutRows(), now = 1)

            import.import("file")

            assertEquals(own, repository.loadAll().sessions.single { it.sourceId == null })
        }

    @Test
    fun otherDatabasesAreRejectedAndNothingIsStored() =
        runTest {
            backup.execute("CREATE TABLE something (id TEXT)")

            assertFailsWith<NotAStriveBackupException> { import.import("file") }

            assertEquals(WorkoutRows(), repository.loadAll())
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aWrongFileIsRejectedWithoutAskingToOverwrite() =
        runTest {
            val dispatcher = UnconfinedTestDispatcher(testScheduler)
            Dispatchers.setMain(dispatcher)
            try {
                val repository = SqlDelightWorkoutRepository(HelferleDatabase(driver), dispatcher)
                val own = Session("old", "strive-id", "Imported before", 1, null)
                repository.save(WorkoutRows(sessions = listOf(own)), WorkoutRows(), now = 1)
                backup.execute("CREATE TABLE something (id TEXT)")
                val viewModel =
                    WorkoutImportViewModel(StriveImport(backup, repository, IdGenerator { "x" }, TimeProvider { 1 }))

                viewModel.filePicked("photo.jpg")

                assertIs<ImportState.Failed>(viewModel.state.value)
            } finally {
                Dispatchers.resetMain()
            }
        }

    private fun deletedAtOfSession(): Long? =
        driver
            .executeQuery(
                identifier = null,
                sql = "SELECT deleted_at FROM workout_session",
                mapper = { cursor ->
                    cursor.next()
                    QueryResult.Value(cursor.getLong(0))
                },
                parameters = 0,
            ).value
}
