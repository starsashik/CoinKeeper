package com.example.coinkeeper.ui.transactions

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.coinkeeper.MainActivity
import com.example.coinkeeper.R
import com.example.coinkeeper.data.local.Owners
import com.example.coinkeeper.data.repository.FinanceState
import com.example.coinkeeper.databinding.FragmentHistoryBinding
import com.example.coinkeeper.ui.*
import java.time.YearMonth

class HistoryFragment : Fragment(R.layout.fragment_history) {
    private var month: YearMonth? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentHistoryBinding.bind(view)
        val vm = (requireActivity() as MainActivity).finance
        val activity = requireActivity() as MainActivity
        val adapter = EntryAdapter { entry ->
            if (entry.type != "OPENING") com.google.android.material.dialog.MaterialAlertDialogBuilder(activity)
                .setTitle("Операция").setItems(arrayOf("Редактировать", "Удалить")) { _, which ->
                    if (which == 0) FinanceDialogs(activity).entry(entry.type, entry)
                    else com.google.android.material.dialog.MaterialAlertDialogBuilder(activity)
                        .setTitle("Удалить операцию?")
                        .setMessage("Баланс пересчитается. Регулярная операция не будет создана повторно за этот платёжный период.")
                        .setNegativeButton("Отмена", null)
                        .setPositiveButton("Удалить") { _, _ -> activity.perform { vm.repository.deleteEntry(entry.id) } }
                        .show()
                }.show()
        }
        b.entries.layoutManager = LinearLayoutManager(requireContext())
        b.entries.adapter = adapter
        val kinds = listOf("Все операции", "Доходы", "Расходы", "Переводы", "Начальные остатки")
        b.typeFilter.adapter = android.widget.ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, kinds)
        val ownerCodes = listOf(
            Owners.SHARED,
            Owners.DASHA,
            Owners.SASHA
        )
        b.ownerFilter.adapter = android.widget.ArrayAdapter(
            activity,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("Общие", "Даша", "Саша")
        )

        fun render(s: FinanceState) {
            if (s.ledger == null) return
            val current = YearMonth.from(s.today())
            val selected = month ?: current
            val ownerFilter = ownerCodes.getOrElse(
                b.ownerFilter.selectedItemPosition
            ) { Owners.SHARED }
            b.monthLabel.text = monthLabel(selected)
            b.nextMonth.isEnabled = selected < current
            val total = s.summary(selected, ownerFilter)
            b.summary.text = "Доходы: ${s.money(total.income)}\nРасходы: ${s.money(total.expense)}"
            val type = listOf("", "INCOME", "EXPENSE", "TRANSFER", "OPENING").getOrElse(b.typeFilter.selectedItemPosition) { "" }
            val rows = s.entries.filter {
                it.date.startsWith(selected.toString()) && it.status == "POSTED" &&
                    (type.isBlank() || it.type == type) && ownerMatches(it.owner, ownerFilter)
            }
            b.empty.isVisible = rows.isEmpty()
            adapter.show(rows, s)
        }

        b.prevMonth.setOnClickListener { val s = vm.state.value; month = (month ?: YearMonth.from(s.today())).minusMonths(1); render(s) }
        b.nextMonth.setOnClickListener { val s = vm.state.value; val m = (month ?: YearMonth.from(s.today())).plusMonths(1); if (m <= YearMonth.from(s.today())) month = m; render(s) }
        val listener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) = render(vm.state.value)
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        b.typeFilter.onItemSelectedListener = listener
        b.ownerFilter.onItemSelectedListener = listener
        observeFinance(::render)
    }
}
