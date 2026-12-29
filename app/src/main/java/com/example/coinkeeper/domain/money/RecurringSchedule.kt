package com.example.coinkeeper.domain.money

import com.example.coinkeeper.data.local.RegularIncome
import java.time.LocalDate
import java.time.YearMonth

object RecurringSchedule {
    fun datesInMonth(item: RegularIncome, month: YearMonth): List<LocalDate> {
        return when (item.frequency) {
            "BIWEEKLY" -> {
                val first = item.firstDueDate?.let(LocalDate::parse) ?: return emptyList()
                val count = item.totalPayments ?: return emptyList()
                (0 until count).asSequence()
                    .map { first.plusDays(item.intervalDays.toLong() * it) }
                    .filter { YearMonth.from(it) == month }
                    .toList()
            }
            else -> if (month < YearMonth.parse(item.startMonth)) emptyList()
                else listOf(Money.dueDate(month, item.dayOfMonth))
        }
    }

    fun occurrenceKey(item: RegularIncome, date: LocalDate, month: YearMonth): String =
        if (item.frequency == "BIWEEKLY") date.toString() else month.toString()

    fun ownerLabel(owner: String): String = when (owner) {
        "SASHA" -> "Саша"
        "DASHA" -> "Даша"
        else -> "Общие"
    }
}
