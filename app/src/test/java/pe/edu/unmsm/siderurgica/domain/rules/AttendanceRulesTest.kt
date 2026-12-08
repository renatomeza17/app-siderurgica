package pe.edu.unmsm.siderurgica.domain.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

class AttendanceRulesTest {
    private fun lima(hour: Int, minute: Int, second: Int = 0) =
        ZonedDateTime.of(2026, 12, 8, hour, minute, second, 0, AttendanceRules.zone).toInstant().toEpochMilli()

    @Test fun `check-in until 08 15 is on time and later is late`() {
        assertEquals(AttendanceRules.ON_TIME, AttendanceRules.status(lima(7, 50)))
        assertEquals(AttendanceRules.ON_TIME, AttendanceRules.status(lima(8, 15, 59)))
        assertEquals(AttendanceRules.LATE, AttendanceRules.status(lima(8, 16)))
        assertEquals(1L, AttendanceRules.lateMinutes(lima(8, 16)))
        assertEquals(45L, AttendanceRules.lateMinutes(lima(9, 0)))
        assertEquals(0L, AttendanceRules.lateMinutes(lima(8, 0)))
    }

    @Test fun `the day is taken in Peru time and identifies one record per person`() {
        assertEquals("2026-12-08", AttendanceRules.date(lima(23, 30)))
        assertEquals("2026-12-08", AttendanceRules.date(lima(0, 5)))
        assertEquals("abc_2026-12-08", AttendanceRules.recordId("abc", "2026-12-08"))
    }

    @Test fun `marking time cannot come from the future or be too old`() {
        val now = lima(10, 0)
        AttendanceRules.time(now, now)
        AttendanceRules.time(now - 3L * 24 * 60 * 60 * 1000, now)
        assertThrows(IllegalArgumentException::class.java) { AttendanceRules.time(now + 60 * 60 * 1000, now) }
        assertThrows(IllegalArgumentException::class.java) { AttendanceRules.time(now - 8L * 24 * 60 * 60 * 1000, now) }
    }

    @Test fun `check-in once, then check-out once and never before check-in`() {
        AttendanceRules.checkIn(false)
        assertThrows(IllegalArgumentException::class.java) { AttendanceRules.checkIn(true) }
        AttendanceRules.checkOut(lima(8, 0), 0, lima(17, 0))
        assertThrows(IllegalArgumentException::class.java) { AttendanceRules.checkOut(0, 0, lima(17, 0)) }
        assertThrows(IllegalArgumentException::class.java) { AttendanceRules.checkOut(lima(8, 0), lima(17, 0), lima(18, 0)) }
        assertThrows(IllegalArgumentException::class.java) { AttendanceRules.checkOut(lima(8, 0), 0, lima(7, 0)) }
    }

    @Test fun `incident needs person, valid type, past date and description and evidence is optional`() {
        val today = LocalDate.of(2026, 12, 8)
        assertEquals("2026-12-07", AttendanceRules.day(" 2026-12-07 ", today))
        assertThrows(IllegalArgumentException::class.java) { AttendanceRules.day("2026-12-09", today) }
        assertThrows(IllegalArgumentException::class.java) { AttendanceRules.day("08/12/2026", today) }
        assertThrows(IllegalArgumentException::class.java) { AttendanceRules.day("2026-02-30", today) }
        AttendanceRules.incidentType("FALTA")
        assertThrows(IllegalArgumentException::class.java) { AttendanceRules.incidentType("VACACIONES") }
        assertThrows(IllegalArgumentException::class.java) { AttendanceRules.employee("") }
        assertEquals("Llegó tarde por tráfico", AttendanceRules.description("  Llegó tarde por tráfico "))
        assertThrows(IllegalArgumentException::class.java) { AttendanceRules.description("ok") }
        assertEquals("", AttendanceRules.evidence("   "))
        assertThrows(IllegalArgumentException::class.java) { AttendanceRules.evidence("x".repeat(301)) }
    }
}
