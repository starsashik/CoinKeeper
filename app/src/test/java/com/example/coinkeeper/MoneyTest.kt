package com.example.coinkeeper
import com.example.coinkeeper.domain.money.*
import java.time.*
import org.junit.Test
import org.junit.Assert.*

class MoneyTest {
    @Test fun exactMoney() {
        assertEquals(3L, Money.parse("0,01") + Money.parse("0.02"))
        assertEquals(123456L, Money.parse("1 234,56"))
        assertEquals(0L, Money.parse("0", true))
        for (invalid in listOf("-1", "0", "1,234", "NaN", "1e3", "99999999999999999999999999")) {
            assertTrue(invalid, runCatching { Money.parse(invalid) }.isFailure)
        }
    }
    @Test fun balancesAndMonths() {
        val d = LocalDate.of(2026, 12, 10)
        val entries = listOf(MoneyEntry("OPENING", 3000000, null, "card", d), MoneyEntry("OPENING", 1000000, null, "cash", d), MoneyEntry("INCOME", 500000, null, "card", d), MoneyEntry("EXPENSE", 200000, "card", null, d), MoneyEntry("TRANSFER", 300000, "card", "cash", d), MoneyEntry("EXPENSE", 123, "card", null, d.plusDays(1)))
        val result = Totals.calculate(entries, listOf("card", "cash"), d, YearMonth.from(d))
        assertEquals(3000000L, result.balances["card"])
        assertEquals(1300000L, result.balances["cash"])
        assertEquals(4300000L, result.total)
        assertEquals(500000L, result.income)
        assertEquals(200000L, result.expense)
        assertEquals(0L, Totals.calculate(entries, listOf("card", "cash"), d, YearMonth.from(d).minusMonths(1)).income)
    }
    @Test fun lastDayOfMonth() {
        assertEquals(LocalDate.of(2026, 2, 28), Money.dueDate(YearMonth.of(2026, 2), 31))
        assertEquals(LocalDate.of(2028, 2, 29), Money.dueDate(YearMonth.of(2028, 2), 31))
    }
}
