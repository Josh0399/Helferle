package dev.josh.helferle.feature.workout.ai

import dev.josh.helferle.core.ai.AgentTool
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.ai.agentTool
import dev.josh.helferle.core.ai.property
import dev.josh.helferle.core.ai.text
import dev.josh.helferle.feature.workout.domain.NoteEntry
import dev.josh.helferle.feature.workout.domain.WorkoutSet
import dev.josh.helferle.feature.workout.domain.WorkoutUseCases
import dev.josh.helferle.feature.workout.domain.formatKg
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val MAX_SESSIONS = 30
private const val MAX_NOTES = 20
private const val MAX_EXERCISES = 3
private const val MAX_DAYS = 20
private const val TOP_EXERCISES = 10

private const val SET_FORMAT =
    "Sets are written as repetitions x kg (8x100), repetitions alone without weight, d for a " +
        "distance, and a leading w for a warm-up."

/**
 * What the AI can read about the workouts. Nothing here writes. The results are kept short, because
 * everything returned is paid for. The tools are not strict, which keeps them outside the API's limit
 * of strict tools; wrong input just gets an error back.
 */
class WorkoutAgentTools(
    private val workouts: WorkoutUseCases,
) {
    val tools: List<AgentTool> =
        listOf(overviewTool(), sessionsTool(), sessionTool(), historyTool(), notesTool())

    val instructions =
        "Workouts are read-only: you cannot log or change them. Exercise names and notes are often " +
            "German. The notes are the user's training diary, also about sports like BJJ: search them " +
            "with one or two words, try the German and the English term, and say which dates your " +
            "answer comes from. Some sports, such as BJJ, show up only in notes and not as workouts."

    private fun overviewTool() =
        tool(
            name = "workout_overview",
            description = "Totals, workouts per month, the most trained exercises and the number of notes.",
        ) {
            val log = workouts.log()
            ToolOutcome.Data(
                buildJsonObject {
                    put("workouts", log.sessions.size)
                    put("notes", log.noteCount)
                    log.sessions.lastOrNull()?.let { put("first", it.date.toString()) }
                    log.sessions.firstOrNull()?.let { put("last", it.date.toString()) }
                    putJsonObject("per_month") {
                        log.sessions
                            .groupingBy { "${it.date.year}-${it.date.month.number.toString().padStart(2, '0')}" }
                            .eachCount()
                            .forEach { (month, count) -> put(month, count) }
                    }
                    putJsonArray("top_exercises") {
                        log.exerciseUse().take(TOP_EXERCISES).forEach { use ->
                            addJsonObject {
                                put("name", use.name)
                                put("workouts", use.sessions)
                                use.bestWeightKg?.let { put("best_kg", formatKg(it)) }
                            }
                        }
                    }
                },
            )
        }

    private fun sessionsTool() =
        tool(
            name = "workout_sessions",
            description = "Lists workouts, newest first, at most $MAX_SESSIONS. Narrow with from and to.",
            properties = { dateRange() },
        ) { input ->
            val found = workouts.log().sessions(input.date("from"), input.date("to"))
            ToolOutcome.Data(
                buildJsonObject {
                    put("total", found.size)
                    putJsonArray("workouts") {
                        found.take(MAX_SESSIONS).forEach { session ->
                            addJsonObject {
                                put("id", session.id)
                                put("date", session.date.toString())
                                put("name", session.name)
                                session.minutes?.let { put("min", it) }
                                put("sets", session.sets)
                            }
                        }
                    }
                },
            )
        }

    private fun sessionTool() =
        tool(
            name = "workout_session",
            description = "One workout with its exercises, sets and notes. $SET_FORMAT",
            required = listOf("id"),
            properties = { property("id", "string", "Id from workout_sessions.") },
        ) { input ->
            val detail = input.text("id")?.let { workouts.log().session(it) }
            if (detail == null) {
                ToolOutcome.Error("There is no workout with this id")
            } else {
                ToolOutcome.Data(
                    buildJsonObject {
                        put("date", detail.summary.date.toString())
                        put("name", detail.summary.name)
                        detail.summary.minutes?.let { put("min", it) }
                        if (detail.notes.isNotEmpty()) put("notes", strings(detail.notes))
                        putJsonArray("exercises") {
                            detail.exercises.forEach { exercise ->
                                addJsonObject {
                                    put("name", exercise.name)
                                    put("sets", exercise.sets.short())
                                    if (exercise.notes.isNotEmpty()) put("notes", strings(exercise.notes))
                                }
                            }
                        }
                    },
                )
            }
        }

    private fun historyTool() =
        tool(
            name = "workout_exercise_history",
            description =
                "How an exercise developed: best weight, estimated one rep maximum and the sets of the " +
                    "last $MAX_DAYS workouts with it. $SET_FORMAT",
            required = listOf("exercise"),
            properties = {
                property("exercise", "string", "Part of the exercise name.")
                dateRange()
            },
        ) { input ->
            val query = input.text("exercise").orEmpty()
            val log = workouts.log()
            val found =
                if (query.isBlank()) {
                    emptyList()
                } else {
                    log.exerciseHistory(
                        query,
                        input.date("from"),
                        input.date("to"),
                    )
                }
            if (found.isEmpty()) {
                val names = log.exerciseUse().joinToString { it.name }
                ToolOutcome.Error("Nothing found for this name and time. Trained exercises: $names")
            } else {
                ToolOutcome.Data(
                    buildJsonObject {
                        if (found.size > MAX_EXERCISES) {
                            put("also_matching", strings(found.drop(MAX_EXERCISES).map { it.name }))
                        }
                        putJsonArray("exercises") {
                            found.take(MAX_EXERCISES).forEach { history ->
                                addJsonObject {
                                    put("name", history.name)
                                    put("workouts", history.days.size)
                                    history.bestWeightKg?.let { put("best_kg", formatKg(it)) }
                                    history.bestOneRepMaxKg?.let { put("best_1rm_kg", formatKg(it)) }
                                    putJsonObject("sets_by_date") {
                                        history.days.take(MAX_DAYS).forEach { put(it.date.toString(), it.sets.short()) }
                                    }
                                }
                            }
                        }
                    },
                )
            }
        }

    private fun notesTool() =
        tool(
            name = "workout_notes",
            description =
                "Searches the training notes, newest first, at most $MAX_NOTES with their full text. " +
                    "Without a query it returns the latest ones.",
            properties = {
                property("query", "string", "Words that all have to appear in a note.")
                dateRange()
            },
        ) { input ->
            val found = workouts.log().notes(input.text("query"), input.date("from"), input.date("to"))
            ToolOutcome.Data(
                buildJsonObject {
                    put("total", found.size)
                    putJsonArray("notes") { found.take(MAX_NOTES).forEach { add(it.json()) } }
                },
            )
        }

    /** A tool that answers a bad date with an error instead of failing. */
    private fun tool(
        name: String,
        description: String,
        required: List<String> = emptyList(),
        properties: JsonObjectBuilder.() -> Unit = {},
        run: suspend (JsonObject) -> ToolOutcome,
    ) = agentTool(name, description, required, strict = false, properties = properties, run = run)

    private fun JsonObjectBuilder.dateRange() {
        property("from", "string", "First day, YYYY-MM-DD.")
        property("to", "string", "Last day, YYYY-MM-DD.")
    }

    // A date that cannot be read throws; the chat loop turns that into an error for the model.
    private fun JsonObject.date(name: String): LocalDate? =
        text(name)?.takeIf { it.isNotBlank() }?.let { LocalDate.parse(it) }

    private fun strings(values: List<String>) = JsonArray(values.map { JsonPrimitive(it) })

    private fun NoteEntry.json(): JsonObject =
        buildJsonObject {
            put("date", date.toString())
            if (title.isNotBlank()) put("title", title)
            about?.let { put("about", it) }
            put("text", body)
        }

    private fun List<WorkoutSet>.short(): String =
        joinToString(" ") { set ->
            val weight = set.weightKg?.takeIf { it > 0 }
            val value =
                when {
                    set.distance != null && set.distance > 0 -> "d${formatKg(set.distance)}"
                    set.reps != null && weight != null -> "${set.reps}x${formatKg(weight)}"
                    set.reps != null -> "${set.reps}"
                    else -> "-"
                }
            if (set.isWarmup) "w$value" else value
        }
}
