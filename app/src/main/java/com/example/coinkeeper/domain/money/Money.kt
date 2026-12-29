package com.example.coinkeeper.domain.money

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import java.time.YearMonth
import java.time.LocalDate

object Money {
    const val MAX_MINOR = 100_000_000_000_000L
    fun parse(text: String, allowZero: Boolean = false): Long {
        val clean = text.trim().replace(" ", "").replace("\u00a0", "").replace("\u202f", "").replace(',', '.')
        require(clean.matches(Regex("[0-9]+(\\.[0-9]{1,2})?"))) { "Укажи сумму (не более двух знаков после запятой)" }
        val amount = try { BigDecimal(clean).movePointRight(2).longValueExact() } catch (_: ArithmeticException) { throw IllegalArgumentException("Слишком большая сумма") }
        require(amount in (if (allowZero) 0L else 1L)..MAX_MINOR) { "Недопустимая сумма" }
        return amount
    }
    fun input(value: Long): String = BigDecimal.valueOf(value, 2).toPlainString()
    fun format(value: Long, currency: String): String = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("ru-RU")).apply {
        this.currency = Currency.getInstance(currency)
        minimumFractionDigits = if (value % 100 == 0L) 0 else 2
        maximumFractionDigits = 2
    }.format(BigDecimal.valueOf(value, 2))
    fun dueDate(month: YearMonth, day: Int): LocalDate = month.atDay(day.coerceIn(1, month.lengthOfMonth()))
}

data class MoneyEntry(val kind: String, val amount: Long, val from: String?, val to: String?, val date: LocalDate)
data class Summary(val balances: Map<String, Long>, val total: Long, val income: Long, val expense: Long)
object Totals {
    fun calculate(entries: List<MoneyEntry>, accounts: List<String>, today: LocalDate, month: YearMonth): Summary {
        val balances = accounts.associateWith { 0L }.toMutableMap()
        var income = 0L; var expense = 0L
        for (entry in entries) {
            if (entry.date > today) continue
            entry.from?.let { balances[it] = Math.subtractExact(balances[it] ?: 0L, entry.amount) }
            entry.to?.let { balances[it] = Math.addExact(balances[it] ?: 0L, entry.amount) }
            if (YearMonth.from(entry.date) == month) {
                if (entry.kind == "INCOME") income = Math.addExact(income, entry.amount)
                if (entry.kind == "EXPENSE") expense = Math.addExact(expense, entry.amount)
            }
        }
        return Summary(balances, balances.values.fold(0L, Math::addExact), income, expense)
    }
}
