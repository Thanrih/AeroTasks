package app.casinha

import app.casinha.feature.tasks.TaskRow
import app.casinha.feature.tasks.TasksState
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class TaskScheduleTest {
    private val today = LocalDate.of(2026, 12, 15) // terça
    private fun row(due: String?, rec: String = "none") = TaskRow("1", "h", "x", dueOn = due, recurrence = rec)

    @Test fun labelsFromTheDatabaseRow() {
        assertEquals("Hoje", TasksState.schedule(row("2026-12-15"), today))
        assertEquals("Amanhã", TasksState.schedule(row("2026-12-16"), today))
        assertEquals("Ontem", TasksState.schedule(row("2026-12-14"), today))
        assertEquals("20/12", TasksState.schedule(row("2026-12-20"), today))
        assertEquals("Sem data", TasksState.schedule(row(null), today))
        assertEquals("Todo dia", TasksState.schedule(row("2026-12-15", "daily"), today))
        assertEquals("Toda terça", TasksState.schedule(row("2026-12-15", "weekly"), today))
        assertEquals("Todo sábado", TasksState.schedule(row("2026-12-19", "weekly"), today))
    }
}
