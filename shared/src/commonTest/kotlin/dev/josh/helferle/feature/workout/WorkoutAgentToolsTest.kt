package dev.josh.helferle.feature.workout

import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.feature.workout.ai.WorkoutAgentTools
import dev.josh.helferle.feature.workout.domain.WorkoutRepository
import dev.josh.helferle.feature.workout.domain.WorkoutRows
import dev.josh.helferle.feature.workout.domain.WorkoutUseCases
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertIs

private object SampleRepository : WorkoutRepository {
    override suspend fun loadAll() = sampleRows

    override suspend fun loadActive() = sampleRows

    override suspend fun hasImportedRows() = false

    override suspend fun save(
        inserts: WorkoutRows,
        updates: WorkoutRows,
        now: Long,
    ) = error("The AI tools never write")
}

class WorkoutAgentToolsTest {
    private val tools = WorkoutAgentTools(WorkoutUseCases(SampleRepository) { TimeZone.UTC }).tools

    private suspend fun call(
        name: String,
        vararg input: Pair<String, String>,
    ): ToolOutcome =
        tools
            .first { it.spec.name == name }
            .run(JsonObject(input.associate { it.first to JsonPrimitive(it.second) }))

    private suspend fun text(
        name: String,
        vararg input: Pair<String, String>,
    ): String = assertIs<ToolOutcome.Data>(call(name, *input)).json.toString()

    @Test
    fun overviewAndListAreCompact() =
        runTest {
            assertContains(text("workout_overview"), """"per_month":{"2026-12":2}""")
            assertContains(text("workout_sessions", "to" to "2026-12-01"), """"total":1""")
        }

    @Test
    fun aSessionShowsSetsWithWarmupsAndNotes() =
        runTest {
            val session = text("workout_session", "id" to "b")

            assertContains(session, """"sets":"5x80 w3x120"""")
            assertContains(session, "Elbows in")
            assertIs<ToolOutcome.Error>(call("workout_session", "id" to "nope"))
        }

    @Test
    fun historyFindsByPartOfTheNameAndOtherwiseListsTheNames() =
        runTest {
            assertContains(text("workout_exercise_history", "exercise" to "bank"), """"best_kg":"80"""")

            val error = assertIs<ToolOutcome.Error>(call("workout_exercise_history", "exercise" to "squat"))
            assertContains(error.message, "Bankdrücken")
        }

    @Test
    fun notesCanBeSearched() =
        runTest {
            val found = text("workout_notes", "query" to "guard")

            assertContains(found, """"total":1""")
            assertContains(found, "Closed guard")
        }
}
