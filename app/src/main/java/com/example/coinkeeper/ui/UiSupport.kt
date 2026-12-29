package com.example.coinkeeper.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import com.example.coinkeeper.MainActivity
import com.example.coinkeeper.R
import com.example.coinkeeper.data.local.Entry
import com.example.coinkeeper.data.local.Owners
import com.example.coinkeeper.data.repository.FinanceState
import com.example.coinkeeper.databinding.ItemEntryBinding
import com.example.coinkeeper.domain.money.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

val ru: Locale = Locale.forLanguageTag("ru-RU")
fun monthLabel(month: YearMonth): String = month.format(DateTimeFormatter.ofPattern("LLLL yyyy", ru)).replaceFirstChar { it.titlecase(ru) }
fun dateLabel(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy", ru))
fun FinanceState.money(value: Long) = Money.format(value, ledger?.currencyCode ?: "RUB")
fun ownerMatches(owner: String, filter: String): Boolean = when (filter) {
    "ALL" -> true
    Owners.SHARED -> owner == Owners.SHARED
    Owners.DASHA -> owner == Owners.DASHA
    Owners.SASHA -> owner == Owners.SASHA
    else -> false
}
fun FinanceState.summary(month: YearMonth, ownerFilter: String = "ALL"): Summary = Totals.calculate(
    entries.filter { !it.stamp.deleted && it.status == "POSTED" && ownerMatches(it.owner, ownerFilter) }
        .map { MoneyEntry(it.type, it.amountMinor, it.fromAccountId, it.toAccountId, LocalDate.parse(it.date)) },
    accounts.map { it.id }, today(), month
)
fun FinanceState.ownerName(owner: String) = Owners.label(owner)
fun FinanceState.accountName(id: String?) = accounts.firstOrNull { it.id == id }?.name ?: "Счёт"
fun FinanceState.categoryName(id: String?) = categories.firstOrNull { it.id == id }?.name ?: "Без категории"
fun Fragment.observeFinance(action: (FinanceState) -> Unit) {
    val finance = (requireActivity() as MainActivity).finance
    viewLifecycleOwner.lifecycleScope.launch {
        viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { finance.state.collect { action(it) } }
    }
}
class EntryAdapter(private val onClick: ((Entry) -> Unit)? = null) : RecyclerView.Adapter<EntryAdapter.Holder>() {
    private var rows = emptyList<Entry>()
    private var state = FinanceState()
    fun show(values: List<Entry>, snapshot: FinanceState) { rows = values; state = snapshot; notifyDataSetChanged() }
    class Holder(val b: ItemEntryBinding) : RecyclerView.ViewHolder(b.root)
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(ItemEntryBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    override fun getItemCount() = rows.size
    override fun onBindViewHolder(holder: Holder, position: Int) {
        val entry = rows[position]; val b = holder.b
        b.root.setOnClickListener { onClick?.invoke(entry) }
        val transfer = entry.type == "TRANSFER"
        b.title.text = when (entry.type) {
            "TRANSFER" -> "Перевод"
            "OPENING" -> "Начальный остаток"
            else -> if (entry.regularIncomeId != null) entry.note else state.categoryName(entry.categoryId)
        }
        val accounts = if (transfer) "${state.accountName(entry.fromAccountId)} → ${state.accountName(entry.toAccountId)}" else state.accountName(entry.toAccountId ?: entry.fromAccountId)
        b.subtitle.text = "${dateLabel(LocalDate.parse(entry.date))} · $accounts · ${Owners.label(entry.owner)}"
        b.note.text = entry.note
        b.note.isVisible = entry.note.isNotBlank() && entry.note != b.title.text.toString()
        val sign = when (entry.type) { "INCOME" -> "+"; "EXPENSE" -> "−"; else -> "" }
        b.amount.text = sign + state.money(entry.amountMinor)
        b.amount.setTextColor(ContextCompat.getColor(b.root.context, when (entry.type) { "INCOME" -> R.color.ck_income; "EXPENSE" -> R.color.ck_expense; else -> R.color.ck_text }))
    }
}

fun MainActivity.perform(action: suspend () -> Unit) {
    lifecycleScope.launch {
        try { action() } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { android.widget.Toast.makeText(this@perform, e.localizedMessage ?: "Ошибка", android.widget.Toast.LENGTH_LONG).show() }
    }
}
