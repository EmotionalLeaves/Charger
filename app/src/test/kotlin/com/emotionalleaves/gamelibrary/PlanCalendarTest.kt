package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.domain.Plan
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class PlanCalendarTest {
    private val day = LocalDate.of(2026, 12, 17)

    @Test fun timesOfDayMapToUsualStarts() {
        assertEquals(LocalDateTime.of(2026, 12, 17, 10, 0), Plan.calendarSlot(Plan.Item(day, 1, 45, "morning")).first)
        assertEquals(LocalDateTime.of(2026, 12, 17, 15, 0), Plan.calendarSlot(Plan.Item(day, 1, 45, "afternoon")).first)
        assertEquals(LocalDateTime.of(2026, 12, 17, 19, 30), Plan.calendarSlot(Plan.Item(day, 1, 45, "evening")).first)
        assertEquals(LocalDateTime.of(2026, 12, 17, 19, 30), Plan.calendarSlot(Plan.Item(day, 1, 45, null)).first)
    }

    @Test fun lengthFollowsThePlanWithAFloor() {
        val (from, to) = Plan.calendarSlot(Plan.Item(day, 1, 90, "evening"))
        assertEquals(from.plusMinutes(90), to)
        val (a, b) = Plan.calendarSlot(Plan.Item(day, 1, 5, "evening"))
        assertEquals(a.plusMinutes(15), b)
    }
}
