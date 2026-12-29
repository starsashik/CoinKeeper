package com.example.coinkeeper.ui.dashboard

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.coinkeeper.MainActivity
import com.example.coinkeeper.R
import com.example.coinkeeper.data.local.Owners
import com.example.coinkeeper.data.local.RegularIncome
import com.example.coinkeeper.data.repository.FinanceState
import com.example.coinkeeper.databinding.FragmentDashboardBinding
import com.example.coinkeeper.databinding.ItemAccountBinding
import com.example.coinkeeper.domain.money.Money
import com.example.coinkeeper.domain.money.RecurringSchedule
import com.example.coinkeeper.ui.*
import com.example.coinkeeper.ui.extra.dp
import java.time.LocalDate
import java.time.YearMonth

class DashboardFragment : Fragment(R.layout.fragment_dashboard) {
    private var month: YearMonth? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentDashboardBinding.bind(view)
        val activity = requireActivity() as MainActivity
        val adapter = EntryAdapter()
        b.recent.layoutManager = LinearLayoutManager(requireContext())
        b.recent.adapter = adapter
        val dialogs = FinanceDialogs(activity)
        val filterCodes = listOf(
            "ALL",
            Owners.SHARED,
            Owners.DASHA,
            Owners.SASHA
        )
        b.ownerFilter.adapter = ArrayAdapter(
            requireContext(), android.R.layout.simple_spinner_dropdown_item,
            listOf("Все операции", "Общие", "Даша", "Саша")
        )

        fun addRegularRows(container: LinearLayout, items: List<RegularIncome>, kind: String, selected: YearMonth, state: FinanceState) {
            container.removeAllViews()
            if (items.isEmpty()) {
                val empty = TextView(requireContext()).apply {
                    text = if (kind == "INCOME") "Пока нет регулярных доходов" else "Пока нет подписок"
                    textSize = 13f
                    setTextColor(ContextCompat.getColor(requireContext(), R.color.ck_secondary))
                    setPadding(0, requireContext().dp(5), 0, requireContext().dp(5))
                }
                container.addView(empty)
                return
            }
            items.sortedBy { it.dayOfMonth }.forEachIndexed { index, item ->
                val monthEntries = state.entries.filter {
                    it.regularIncomeId == item.id && it.occurrenceMonth == selected.toString() &&
                        !it.stamp.deleted && it.status == "POSTED"
                }
                val dueDates = RecurringSchedule.datesInMonth(item, selected)
                val totalDone = state.entries.count { it.regularIncomeId == item.id && !it.stamp.deleted && it.status == "POSTED" }
                val status = if (item.frequency == "BIWEEKLY") {
                    "Платежей за месяц: ${monthEntries.size}/${dueDates.size} · всего ${totalDone}/${item.totalPayments ?: 0}"
                } else {
                    val occurrence = monthEntries.firstOrNull()
                    val due = Money.dueDate(selected, item.dayOfMonth)
                    when {
                        occurrence != null -> (if (kind == "INCOME") "Получено" else "Списано") + ": ${state.money(occurrence.amountMinor)} · ${dateLabel(LocalDate.parse(occurrence.date))}"
                        due <= state.today() && kind == "INCOME" -> "Ожидает подтверждения · срок ${dateLabel(due)}"
                        due <= state.today() -> "Ожидает автоматического учёта · ${dateLabel(due)}"
                        else -> "Следующая дата: ${dateLabel(due)}"
                    }
                }
                val schedule = if (item.frequency == "BIWEEKLY") "Раз в 2 недели · ${item.totalPayments} платежей" else "Ежемесячно · ${item.dayOfMonth} числа"
                val row = TextView(requireContext()).apply {
                    text = "${item.name} · ${state.money(item.amountMinor)}\n${Owners.label(item.owner)} · ${state.accountName(item.accountId)} · $schedule\n$status"
                    textSize = 13f
                    setTextColor(ContextCompat.getColor(requireContext(), R.color.ck_text))
                    setLineSpacing(requireContext().dp(2).toFloat(), 1f)
                    setPadding(0, requireContext().dp(7), 0, requireContext().dp(7))
                }
                container.addView(row)
                if (index < items.lastIndex) {
                    val divider = View(requireContext()).apply {
                        setBackgroundColor(ContextCompat.getColor(requireContext(), R.color.ck_secondary).let { color ->
                            android.graphics.Color.argb(45, android.graphics.Color.red(color), android.graphics.Color.green(color), android.graphics.Color.blue(color))
                        })
                    }
                    container.addView(divider, LinearLayout.LayoutParams(-1, requireContext().dp(1)))
                }
            }
        }

        fun render(s: FinanceState) {
            if (s.ledger == null) return
            val current = YearMonth.from(s.today())
            val selected = month ?: current
            val ownerFilter = filterCodes.getOrElse(b.ownerFilter.selectedItemPosition) { "ALL" }
            b.monthLabel.text = monthLabel(selected)
            b.nextMonth.isEnabled = selected < current
            val total = s.summary(selected)
            val ownerTotals = s.summary(selected, ownerFilter)
            b.total.text = s.money(total.total)
            b.income.text = s.money(ownerTotals.income)
            b.expense.text = s.money(ownerTotals.expense)

            b.accounts.removeAllViews()
            for (account in s.accounts) {
                val row = ItemAccountBinding.inflate(layoutInflater, b.accounts, false)
                val balance = total.balances[account.id] ?: 0L
                row.accountName.text = "${account.name} · ${Owners.label(account.owner)}"
                row.accountBalance.text = s.money(balance)
                row.warning.isVisible = balance < 0
                row.warning.text = "Отрицательный остаток"
                b.accounts.addView(row.root)
            }

            val templates = s.regular.filter {
                !it.archived && it.startMonth <= selected.toString() && ownerMatches(it.owner, ownerFilter)
            }
            val incomes = templates.filter { it.kind == "INCOME" }
            val subscriptions = templates.filter { it.kind == "EXPENSE" }
            val received = s.entries.filter {
                !it.stamp.deleted && it.status == "POSTED" && it.type == "INCOME" &&
                    it.occurrenceMonth == selected.toString() && ownerMatches(it.owner, ownerFilter)
            }.sumOf { it.amountMinor }
            val spentBySubscriptions = s.entries.filter {
                !it.stamp.deleted && it.status == "POSTED" && it.type == "EXPENSE" &&
                    it.occurrenceMonth == selected.toString() && it.regularIncomeId != null && ownerMatches(it.owner, ownerFilter)
            }.sumOf { it.amountMinor }
            val incomePlan = incomes.sumOf { it.amountMinor }
            val expensePlan = subscriptions.sumOf { item -> item.amountMinor * RecurringSchedule.datesInMonth(item, selected).size }
            b.regularIncomeTotal.text = "План: ${s.money(incomePlan)} · Получено: ${s.money(received)}"
            b.regularExpenseTotal.text = "План списаний: ${s.money(expensePlan)} · Списано: ${s.money(spentBySubscriptions)}"
            addRegularRows(b.regularIncomeItems, incomes, "INCOME", selected, s)
            addRegularRows(b.regularExpenseItems, subscriptions, "EXPENSE", selected, s)

            val entries = s.entries.filter {
                it.status == "POSTED" && !it.stamp.deleted && ownerMatches(it.owner, ownerFilter)
            }.take(5)
            b.empty.isVisible = entries.isEmpty()
            adapter.show(entries, s)
        }

        b.ownerFilter.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = render(activity.finance.state.value)
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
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
        b.addIncome.setOnClickListener { dialogs.entry("INCOME") }
        b.addExpense.setOnClickListener { dialogs.entry("EXPENSE") }
        b.addTransfer.setOnClickListener { dialogs.entry("TRANSFER") }
        b.openRegularIncome.setOnClickListener { activity.openRegular() }
        b.openRegularExpenses.setOnClickListener { activity.openRegular() }
        observeFinance(::render)
    }
}
