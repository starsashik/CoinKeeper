package com.example.coinkeeper.domain.money

import com.example.coinkeeper.data.local.RegularIncome
import com.example.coinkeeper.data.local.Stamp
import com.example.coinkeeper.data.local.Owners
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class RecurringScheduleTest {
    private fun splitPlan() = RegularIncome(
        id = "split-plan",
        ledgerId = "ledger",
        name = "Покупка в Сплит",
        amountMinor = 250000,
        dayOfMonth = 1,
        startMonth = "2026-12",
        accountId = "card",
        categoryId = "shopping",
        stamp = Stamp(1, 1, "{\"device\":1}"),
        kind = "EXPENSE",
        owner = Owners.DASHA,
        frequency = "BIWEEKLY",
        intervalDays = 14,
        totalPayments = 6,
        firstDueDate = "2026-12-01"
    )

    @Test fun biweeklyPlanCreatesExactlySixDates() {
        val plan = splitPlan()
        assertEquals(
            listOf(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-15"), LocalDate.parse("2026-12-29")),
            RecurringSchedule.datesInMonth(plan, YearMonth.of(2026, 12))
        )
        assertEquals(
            listOf(LocalDate.parse("2027-01-12"), LocalDate.parse("2027-01-26")),
            RecurringSchedule.datesInMonth(plan, YearMonth.of(2027, 1))
        )
        assertEquals(
            listOf(LocalDate.parse("2027-02-09")),
            RecurringSchedule.datesInMonth(plan, YearMonth.of(2027, 2))
        )
        assertEquals(emptyList<LocalDate>(), RecurringSchedule.datesInMonth(plan, YearMonth.of(2027, 3)))
    }

    @Test fun biweeklyOccurrenceKeyIsTheDueDate() {
        val plan = splitPlan()
        val date = LocalDate.parse("2027-01-12")
        assertEquals("2027-01-12", RecurringSchedule.occurrenceKey(plan, date, YearMonth.from(date)))
    }
}
