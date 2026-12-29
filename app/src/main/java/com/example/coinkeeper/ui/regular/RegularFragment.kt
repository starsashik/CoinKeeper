package com.example.coinkeeper.ui.regular

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.example.coinkeeper.MainActivity
import com.example.coinkeeper.R
import com.example.coinkeeper.data.local.RegularIncome
import com.example.coinkeeper.data.local.Owners
import com.example.coinkeeper.data.repository.FinanceState
import com.example.coinkeeper.databinding.FragmentRegularBinding
import com.example.coinkeeper.databinding.ItemRegularBinding
import com.example.coinkeeper.domain.money.Money
import com.example.coinkeeper.domain.money.RecurringSchedule
import com.example.coinkeeper.ui.*
import java.time.LocalDate
import java.time.YearMonth

class RegularFragment : Fragment(R.layout.fragment_regular) {
    private var month: YearMonth? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentRegularBinding.bind(view)
        val activity = requireActivity() as MainActivity
        val dialogs = FinanceDialogs(activity)

        fun render(s: FinanceState) {
            if (s.ledger == null) return
            val current = YearMonth.from(s.today())
            val selected = month ?: current
            val key = selected.toString()
            b.monthLabel.text = monthLabel(selected)
            b.nextMonth.isEnabled = selected < current

            val monthEntries = s.entries.filter {
                it.regularIncomeId != null && it.occurrenceMonth == key && !it.stamp.deleted && it.status == "POSTED"
            }
            val entriesByTemplate = monthEntries.groupBy { it.regularIncomeId }
            val allPostedByTemplate = s.entries.filter {
                it.regularIncomeId != null && !it.stamp.deleted && it.status == "POSTED"
            }.groupBy { it.regularIncomeId }
            val templates = s.regular.filter {
                it.startMonth <= key && (!it.archived || entriesByTemplate.containsKey(it.id))
            }
            val incomes = templates.filter { it.kind == "INCOME" }
            val subscriptions = templates.filter { it.kind == "EXPENSE" }
            val received = monthEntries.filter { it.type == "INCOME" }.sumOf { it.amountMinor }
            val spent = monthEntries.filter { it.type == "EXPENSE" }.sumOf { it.amountMinor }
            val incomePlan = incomes.sumOf { it.amountMinor }
            val expensePlan = subscriptions.sumOf { item -> item.amountMinor * RecurringSchedule.datesInMonth(item, selected).size }
            b.incomePlan.text = "План на месяц: ${s.money(incomePlan)}"
            b.incomeReceived.text = "Получено: ${s.money(received)}"
            b.expensePlan.text = "План списаний: ${s.money(expensePlan)}"
            b.expenseSpent.text = "Списано: ${s.money(spent)}"

            fun populate(items: List<RegularIncome>, container: android.widget.LinearLayout, empty: android.widget.TextView) {
                container.removeAllViews()
                empty.isVisible = items.isEmpty()
                for (item in items.sortedWith(compareBy<RegularIncome> { it.dayOfMonth }.thenBy { it.name })) {
                    val row = ItemRegularBinding.inflate(layoutInflater, container, false)
                    val posted = entriesByTemplate[item.id].orEmpty()
                    val hasCancelledOccurrence = s.entries.any { it.regularIncomeId == item.id && it.occurrenceMonth == key && it.stamp.deleted }
                    val dueDates = RecurringSchedule.datesInMonth(item, selected)
                    val totalDone = allPostedByTemplate[item.id].orEmpty().size
                    row.regularName.text = item.name
                    row.regularAmount.text = s.money(item.amountMinor)
                    val scheduleText = if (item.frequency == "BIWEEKLY") {
                        val dates = dueDates.joinToString { dateLabel(it) }.ifBlank { "нет платежей в этом месяце" }
                        "Каждые 14 дней · $dates"
                    } else {
                        "Ежемесячно · ${dateLabel(Money.dueDate(selected, item.dayOfMonth))}"
                    }
                    row.details.text = "$scheduleText · ${s.accountName(item.accountId)} · ${s.categoryName(item.categoryId)} · ${Owners.label(item.owner)}"
                    row.status.text = if (item.frequency == "BIWEEKLY") {
                        val total = item.totalPayments ?: 0
                        when {
                            totalDone >= total -> "План завершён · $total/$total платежей"
                            else -> "За месяц: ${posted.size}/${dueDates.size} · всего оплачено $totalDone/$total"
                        }
                    } else {
                        val occurrence = posted.firstOrNull()
                        val due = Money.dueDate(selected, item.dayOfMonth)
                        when {
                            occurrence != null -> (if (item.kind == "INCOME") "Получено: " else "Списано: ") + "${s.money(occurrence.amountMinor)} · ${dateLabel(LocalDate.parse(occurrence.date))}"
                            hasCancelledOccurrence -> "Операция отменена за этот месяц"
                            due <= s.today() && item.kind == "INCOME" -> "Ожидает подтверждения"
                            due <= s.today() -> "Ожидает автоматического учёта"
                            else -> "Запланировано"
                        }
                    }
                    row.confirm.isVisible = item.kind == "INCOME" && posted.isEmpty() && !hasCancelledOccurrence && !item.archived
                    row.archive.isVisible = !item.archived
                    row.editRegular.isVisible = !item.archived && !(item.frequency == "BIWEEKLY" && totalDone >= (item.totalPayments ?: Int.MAX_VALUE))
                    row.confirm.setOnClickListener { dialogs.confirm(item, selected) }
                    row.editRegular.setOnClickListener { dialogs.regular(item.kind, item) }
                    row.archive.setOnClickListener { dialogs.archive(item) }
                    container.addView(row.root)
                }
            }

            populate(incomes, b.incomeItems, b.incomeEmpty)
            populate(subscriptions, b.expenseItems, b.expenseEmpty)
        }

        b.addRegular.setOnClickListener { dialogs.regular("INCOME") }
        b.addSubscription.setOnClickListener { dialogs.regular("EXPENSE") }
        b.prevMonth.setOnClickListener {
            val s = activity.finance.state.value
            month = (month ?: YearMonth.from(s.today())).minusMonths(1)
            render(s)
        }
        b.nextMonth.setOnClickListener {
            val s = activity.finance.state.value
            val next = (month ?: YearMonth.from(s.today())).plusMonths(1)
            if (next <= YearMonth.from(s.today())) month = next
            render(s)
        }
        observeFinance(::render)
    }
}
