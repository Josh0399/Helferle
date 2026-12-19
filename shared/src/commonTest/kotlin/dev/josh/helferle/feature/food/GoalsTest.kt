package dev.josh.helferle.feature.food

import dev.josh.helferle.feature.food.domain.Goals
import dev.josh.helferle.feature.food.domain.kcalFromMacros
import dev.josh.helferle.feature.food.domain.macroKcal
import dev.josh.helferle.feature.food.domain.validated
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class GoalsTest {
    @Test
    fun macrosAddUpWithFourFourNine() {
        assertEquals(2030, macroKcal(protein = 150, carbs = 200, fat = 70))
    }

    @Test
    fun allThreeMacrosOverrideTheTypedCalories() {
        assertEquals(Goals(2030, 150, 200, 70), Goals(kcal = 2500, protein = 150, carbs = 200, fat = 70).validated())
    }

    @Test
    fun withAMacroMissingTheCaloriesStayAsTyped() {
        val goals = Goals(kcal = 2500, protein = 160)
        assertNull(goals.kcalFromMacros())
        assertEquals(goals, goals.validated())
    }

    @Test
    fun aGoalOfZeroOrAHugeSumIsRejected() {
        assertFailsWith<IllegalArgumentException> { Goals(kcal = 0).validated() }
        assertFailsWith<IllegalArgumentException> { Goals(protein = 20_000, carbs = 20_000, fat = 20_000).validated() }
    }
}
