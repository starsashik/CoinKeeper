package com.example.coinkeeper.ui

import android.app.DatePickerDialog
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.coinkeeper.MainActivity
import com.example.coinkeeper.data.local.Owners
import com.example.coinkeeper.data.local.RegularIncome
import com.example.coinkeeper.databinding.*
import com.example.coinkeeper.domain.money.Money
import com.example.coinkeeper.profile.ProfileStore
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.*

class FinanceDialogs(private val activity: MainActivity) {
    private val vm get() = activity.finance
    private val repo get() = vm.repository

    private fun Spinner.fill(values: List<String>, selected: Int = 0) {
        adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_item, values)
            .also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        if (values.isNotEmpty()) setSelection(selected.coerceIn(0, values.lastIndex))
    }

    private fun ownerIndex(owner: String) = Owners.values.indexOf(owner).coerceAtLeast(0)

    private fun dateButton(button: Button, initial: LocalDate, latest: LocalDate, onChange: (LocalDate) -> Unit) {
        var selected = initial
        button.text = dateLabel(selected)
        button.setOnClickListener {
            val picker = DatePickerDialog(activity, { _, y, m, d ->
                selected = LocalDate.of(y, m + 1, d)
                button.text = dateLabel(selected)
                onChange(selected)
            }, selected.year, selected.monthValue - 1, selected.dayOfMonth)
            picker.datePicker.maxDate = latest.atTime(23, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            picker.show()
        }
    }

    private fun dateButtonAny(button: Button, initial: LocalDate, onChange: (LocalDate) -> Unit) {
        var selected = initial
        button.text = dateLabel(selected)
        button.setOnClickListener {
            DatePickerDialog(activity, { _, y, m, d ->
                selected = LocalDate.of(y, m + 1, d)
                button.text = dateLabel(selected)
                onChange(selected)
            }, selected.year, selected.monthValue - 1, selected.dayOfMonth).show()
        }
    }

    private fun form(
        title: String,
        root: View,
        error: TextView,
        positive: String = "Сохранить",
        cancelable: Boolean = true,
        onDismiss: () -> Unit = {},
        action: suspend () -> Unit
    ) {
        val builder = MaterialAlertDialogBuilder(activity).setTitle(title).setView(root).setPositiveButton(positive, null).setCancelable(cancelable)
        if (cancelable) builder.setNegativeButton("Отмена", null)
        val dialog = builder.create()
        dialog.setOnDismissListener { onDismiss() }
        dialog.setOnShowListener {
            val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            button.setOnClickListener {
                error.text = ""
                button.isEnabled = false
                activity.lifecycleScope.launch {
                    try {
                        action()
                        dialog.dismiss()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error.text = e.localizedMessage ?: "Не удалось сохранить"
                    } finally {
                        button.isEnabled = true
                    }
                }
            }
        }
        dialog.show()
    }

    fun setup(onDismiss: () -> Unit) {
        val b = DialogSetupBinding.inflate(activity.layoutInflater)
        val currencies = listOf("RUB", "EUR", "USD")
        b.currency.fill(listOf("₽ — Рубли", "€ — Евро", "\$ — Доллары"))
        b.sashaCardAmount.setText("0")
        b.dashaCardAmount.setText("0")
        b.cashAmount.setText("0")
        form("Настройка семейного бюджета", b.root, b.error, "Начать", false, onDismiss) {
            repo.setup(
                currencies[b.currency.selectedItemPosition],
                Money.parse(b.sashaCardAmount.text.toString().ifBlank { "0" }, true),
                Money.parse(b.dashaCardAmount.text.toString().ifBlank { "0" }, true),
                Money.parse(b.cashAmount.text.toString().ifBlank { "0" }, true)
            )
        }
    }

    fun entry(kind: String, old: com.example.coinkeeper.data.local.Entry? = null) {
        val state = vm.state.value
        if (state.ledger == null) return
        val accounts = state.accounts.filter { !it.archived && !it.stamp.deleted }
        val categories = state.categories.filter { it.kind == kind && !it.archived && !it.stamp.deleted }
        if (accounts.isEmpty()) return
        val b = DialogEntryBinding.inflate(activity.layoutInflater)
        b.account.fill(accounts.map { it.name })
        b.destination.fill(accounts.map { it.name })
        b.category.fill(categories.map { it.name })
        b.owner.fill(Owners.labels, ownerIndex(old?.owner ?: ProfileStore.currentOwner(activity)))

        val transfer = kind == "TRANSFER"
        b.destinationGroup.isVisible = transfer
        b.categoryGroup.isVisible = !transfer
        b.accountLabel.text = when (kind) {
            "TRANSFER" -> "Откуда"
            "INCOME" -> "Счёт зачисления"
            else -> "Счёт списания"
        }
        val preferredAccount = accounts.indexOfFirst { it.owner == ProfileStore.currentOwner(activity) && it.type == "CARD" }
            .takeIf { it >= 0 } ?: 0
        b.account.setSelection(preferredAccount)
        if (accounts.size > 1) b.destination.setSelection((preferredAccount + 1).coerceAtMost(accounts.lastIndex))
        if (old != null) {
            b.amount.setText(Money.input(old.amountMinor))
            b.note.setText(old.note)
            accounts.indexOfFirst { it.id == (old.fromAccountId ?: old.toAccountId) }.takeIf { it >= 0 }?.let { b.account.setSelection(it) }
            accounts.indexOfFirst { it.id == old.toAccountId }.takeIf { it >= 0 }?.let { b.destination.setSelection(it) }
            categories.indexOfFirst { it.id == old.categoryId }.takeIf { it >= 0 }?.let { b.category.setSelection(it) }
        }
        var date = old?.let { LocalDate.parse(it.date) } ?: state.today()
        dateButton(b.date, date, state.today()) { date = it }
        val title = when (kind) { "INCOME" -> "Новый доход"; "EXPENSE" -> "Новый расход"; else -> "Перевод" }
        form(if (old == null) title else "Редактировать операцию", b.root, b.error) {
            repo.addEntry(
                kind,
                Money.parse(b.amount.text.toString()),
                date,
                accounts[b.account.selectedItemPosition].id,
                if (transfer) accounts[b.destination.selectedItemPosition].id else null,
                if (transfer) null else categories.getOrNull(b.category.selectedItemPosition)?.id,
                b.note.text.toString(),
                old?.id,
                Owners.values[b.owner.selectedItemPosition]
            )
        }
    }

    fun regular(kind: String = "INCOME", old: RegularIncome? = null) {
        val state = vm.state.value
        if (state.ledger == null) return
        val accounts = state.accounts.filter { !it.archived && !it.stamp.deleted }
        val categories = state.categories.filter { it.kind == kind && !it.archived && !it.stamp.deleted }
        if (accounts.isEmpty() || categories.isEmpty()) return
        val b = DialogRegularBinding.inflate(activity.layoutInflater)
        b.account.fill(accounts.map { it.name })
        b.category.fill(categories.map { it.name })
        b.owner.fill(Owners.labels, ownerIndex(old?.owner ?: ProfileStore.currentOwner(activity)))
        b.regularAccountLabel.text = if (kind == "INCOME") "Счёт зачисления" else "Счёт списания"
        val salary = categories.indexOfFirst { it.name == "Зарплата" }
        if (salary >= 0) b.category.setSelection(salary)

        b.frequency.fill(listOf("Каждый месяц", "Раз в 2 недели"), if (old?.frequency == "BIWEEKLY") 1 else 0)
        b.frequencyGroup.isVisible = kind == "EXPENSE"
        b.day.setText(old?.dayOfMonth?.toString() ?: "10")
        b.paymentCount.setText(old?.totalPayments?.toString() ?: "6")
        var firstDate = old?.firstDueDate?.let(LocalDate::parse) ?: state.today().plusDays(14)
        dateButtonAny(b.firstDate, firstDate) { firstDate = it }
        if (old != null) {
            b.name.setText(old.name)
            b.amount.setText(Money.input(old.amountMinor))
            accounts.indexOfFirst { it.id == old.accountId }.takeIf { it >= 0 }?.let { b.account.setSelection(it) }
            categories.indexOfFirst { it.id == old.categoryId }.takeIf { it >= 0 }?.let { b.category.setSelection(it) }
        }

        fun updateScheduleVisibility() {
            val biweekly = kind == "EXPENSE" && b.frequency.selectedItemPosition == 1
            b.dayGroup.isVisible = !biweekly
            b.firstDateGroup.isVisible = biweekly
            b.paymentCountGroup.isVisible = biweekly
            b.scheduleHint.text = if (biweekly) "Платежи будут автоматически списываться каждые 14 дней до указанного количества." else "Если числа нет в месяце, используется последний день."
        }
        b.frequency.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) = updateScheduleVisibility()
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        updateScheduleVisibility()

        form(
            if (old != null) "Изменить регулярный шаблон" else if (kind == "INCOME") "Регулярный доход" else "Подписка / регулярный расход"
            , b.root, b.error
        ) {
            val frequency = if (kind == "EXPENSE" && b.frequency.selectedItemPosition == 1) "BIWEEKLY" else "MONTHLY"
            val day = if (frequency == "BIWEEKLY") firstDate.dayOfMonth else b.day.text.toString().toIntOrNull() ?: 0
            val owner = Owners.values[b.owner.selectedItemPosition]
            val accountId = accounts[b.account.selectedItemPosition].id
            val categoryId = categories[b.category.selectedItemPosition].id
            if (old == null) {
                repo.addRegular(
                    b.name.text.toString().trim(), Money.parse(b.amount.text.toString()), day,
                    accountId, categoryId, kind, owner, frequency,
                    if (frequency == "BIWEEKLY") firstDate else null,
                    if (frequency == "BIWEEKLY") b.paymentCount.text.toString().toIntOrNull() else null
                )
            } else {
                repo.editRegular(
                    old.id, b.name.text.toString(), Money.parse(b.amount.text.toString()), day,
                    accountId, categoryId, owner, frequency,
                    if (frequency == "BIWEEKLY") firstDate else null,
                    if (frequency == "BIWEEKLY") b.paymentCount.text.toString().toIntOrNull() else null
                )
            }
            repo.processSubscriptions()
        }
    }

    fun confirm(item: RegularIncome, month: YearMonth) {
        val state = vm.state.value
        val b = DialogConfirmBinding.inflate(activity.layoutInflater)
        b.info.text = "${item.name} · ${monthLabel(month)}\nПлан: ${state.money(item.amountMinor)} · ${state.accountName(item.accountId)} · ${Owners.label(item.owner)}"
        b.amount.setText(Money.input(item.amountMinor))
        var date = minOf(Money.dueDate(month, item.dayOfMonth), state.today())
        if (month == YearMonth.from(state.today())) date = state.today()
        dateButton(b.date, date, state.today()) { date = it }
        form("Подтвердить доход", b.root, b.error, "Зачислить") {
            repo.confirmRegular(item.id, month, date, Money.parse(b.amount.text.toString()))
        }
    }

    fun archive(item: RegularIncome) {
        MaterialAlertDialogBuilder(activity).setTitle("Отключить шаблон?")
            .setMessage("Шаблон «${item.name}» перестанет предлагаться. Уже учтённые операции сохранятся.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Архивировать") { _, _ -> activity.lifecycleScope.launch {
                try {
                    repo.archiveRegular(item.id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.widget.Toast.makeText(activity, e.localizedMessage ?: "Ошибка", android.widget.Toast.LENGTH_LONG).show()
                }
            } }.show()
    }
}
