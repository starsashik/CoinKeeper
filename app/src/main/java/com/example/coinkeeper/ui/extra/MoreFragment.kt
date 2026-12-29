package com.example.coinkeeper.ui.extra

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.coinkeeper.MainActivity
import com.example.coinkeeper.R
import com.example.coinkeeper.data.local.*
import com.example.coinkeeper.profile.ProfileStore
import com.example.coinkeeper.data.repository.FinanceState
import com.example.coinkeeper.databinding.FragmentExtraBinding
import com.example.coinkeeper.domain.money.Money
import com.example.coinkeeper.ui.*
import kotlinx.coroutines.launch
import java.time.YearMonth

class MoreFragment : Fragment(R.layout.fragment_extra) {
    private val requestNotifications = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && isAdded) com.example.coinkeeper.worker.IncomeReminder.update(requireContext(), (requireActivity() as MainActivity).finance.state.value)
    }
    private var page = "menu"
    private var month: YearMonth? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentExtraBinding.bind(view)
        val a = requireActivity() as MainActivity
        val repo = a.finance.repository

        fun render(s: FinanceState) {
            val ledger = s.ledger ?: return
            val content = b.content
            content.removeAllViews()
            val current = YearMonth.from(s.today())
            val selectedMonth = month ?: current
            val summary = s.summary(current)

            fun accountForm(old: Account? = null) {
                val f = ExtraForm(a)
                val name = f.text("Название", old?.name ?: "")
                val kind = f.choice("Тип", listOf("Карта", "Наличные"), if (old?.type == "CASH") 1 else 0)
                val saving = f.check("Накопительный счёт", old?.isSavings ?: false)
                val owner = f.choice("Владелец счёта", Owners.labels, Owners.values.indexOf(old?.owner ?: ProfileStore.currentOwner(a)).coerceAtLeast(0))
                val initial = if (old == null) f.text("Начальный остаток", "0", true) else null
                f.show(if (old == null) "Новый счёт" else "Редактировать счёт") {
                    repo.saveAccount(
                        name.text.toString(),
                        if (kind.selectedItemPosition == 0) "CARD" else "CASH",
                        saving.isChecked,
                        initial?.let { Money.parse(it.text.toString(), true) } ?: 0,
                        old?.id,
                        Owners.values[owner.selectedItemPosition]
                    )
                }
            }

            fun categoryForm(old: Category? = null) {
                val f = ExtraForm(a)
                val name = f.text("Название", old?.name ?: "")
                val kind = f.choice("Тип", listOf("Расходы", "Доходы"), if (old?.kind == "INCOME") 1 else 0)
                kind.isEnabled = old == null
                val owner = f.choice("Для кого", Owners.labels, Owners.values.indexOf(old?.owner ?: ProfileStore.currentOwner(a)).coerceAtLeast(0))
                f.show("Категория") {
                    repo.saveCategory(name.text.toString(), if (kind.selectedItemPosition == 0) "EXPENSE" else "INCOME", old?.id, Owners.values[owner.selectedItemPosition])
                }
            }

            fun budgetForm(old: Budget? = null) {
                val categories = s.categories.filter { it.kind == "EXPENSE" && !it.archived && !it.stamp.deleted }
                if (categories.isEmpty()) return
                val f = ExtraForm(a)
                val category = f.choice("Категория", categories.map { it.name }, categories.indexOfFirst { it.id == old?.categoryId })
                category.isEnabled = old == null
                val owner = f.choice("Для кого", Owners.labels, Owners.values.indexOf(old?.owner ?: ProfileStore.currentOwner(a)).coerceAtLeast(0))
                val amount = f.text("Лимит на ${monthLabel(selectedMonth)}", old?.let { Money.input(it.amountMinor) } ?: "", true)
                if (old == null) f.note("Лимит будет автоматически переноситься на следующие месяцы для выбранного владельца. Фактические траты каждого месяца начинаются с нуля.")
                f.show("Месячный лимит") {
                    repo.saveBudget(categories[category.selectedItemPosition].id, selectedMonth, Money.parse(amount.text.toString()), Owners.values[owner.selectedItemPosition])
                }
            }

            fun goalForm(old: Goal? = null) {
                val accounts = s.accounts.filter { it.isSavings && !it.archived }
                if (accounts.isEmpty()) {
                    android.widget.Toast.makeText(a, "Сначала создай накопительный счёт в разделе «Счета»", android.widget.Toast.LENGTH_LONG).show()
                    return
                }
                val f = ExtraForm(a)
                val name = f.text("Название цели", old?.name ?: "")
                val acc = f.choice("Накопительный счёт", accounts.map { it.name }, accounts.indexOfFirst { it.id == old?.accountId })
                val target = f.text("Сколько нужно накопить", old?.let { Money.input(it.targetMinor) } ?: "", true)
                val owner = f.choice("Для кого цель", Owners.labels, Owners.values.indexOf(old?.owner ?: ProfileStore.currentOwner(a)).coerceAtLeast(0))
                f.note(if (old == null) "После создания цели отдельно укажешь, сколько денег из выбранного счёта уже отложено на неё." else "Изменение названия или цели не меняет уже выделенную сумму.")
                f.show(if (old == null) "Новая цель" else "Редактировать цель") {
                    repo.saveGoal(
                        name.text.toString(),
                        accounts[acc.selectedItemPosition].id,
                        Money.parse(target.text.toString()),
                        old?.reservedMinor ?: 0L,
                        old?.id,
                        Owners.values[owner.selectedItemPosition]
                    )
                }
            }

            fun goalAllocationForm(goal: Goal) {
                val accountBalance = summary.balances[goal.accountId] ?: 0L
                val reservedByOthers = s.goals.filter { it.accountId == goal.accountId && it.id != goal.id }.sumOf { it.reservedMinor }
                val available = (accountBalance - reservedByOthers).coerceAtLeast(0L)
                val f = ExtraForm(a)
                val amount = f.text("Сколько выделено на эту цель", Money.input(goal.reservedMinor), true)
                f.note("Свободно для распределения на счёте: ${s.money(available)}. Это распределение уже имеющихся денег, а не новый доход или перевод.")
                f.note("Сумма не может превышать целевую сумму и свободный остаток счёта.")
                f.show("Выделенная сумма · ${goal.name}") {
                    repo.saveGoal(goal.name, goal.accountId, goal.targetMinor, Money.parse(amount.text.toString(), true), goal.id, goal.owner)
                }
            }

            fun select(nextPage: String) {
                page = nextPage
                render(a.finance.state.value)
            }

            if (page != "menu") content.action("‹ Все разделы") { select("menu") }
            b.description.text = "Управление бюджетом · ${ledger.currencyCode}"

            when (page) {
                "accounts" -> {
                    b.title.text = "Счета"
                    content.action("+ Добавить счёт") { accountForm() }
                    s.accounts.forEach { account ->
                        content.card(
                            account.name,
                            "${s.money(summary.balances[account.id] ?: 0)} · ${if (account.type == "CARD") "Карта" else "Наличные"} · ${Owners.label(account.owner)}${if (account.isSavings) " · Накопления" else ""}",
                            click = { accountForm(account) }
                        )
                    }
                }

                "categories" -> {
                    b.title.text = "Категории"
                    content.action("+ Добавить категорию") { categoryForm() }
                    for (kind in listOf("EXPENSE", "INCOME")) {
                        content.label(if (kind == "EXPENSE") "Расходы" else "Доходы", true)
                        s.categories.filter { it.kind == kind && !it.stamp.deleted && !it.archived }.forEach { category ->
                            content.card(category.name, "${Owners.label(category.owner)} · нажми для изменения или удаления", click = {
                                a.editOrDelete("Категория · ${category.name}", { categoryForm(category) }) { repo.deleteCategory(category.id) }
                            })
                        }
                    }
                }

                "budgets" -> {
                    b.title.text = "Лимиты"
                    // Create this month's rows from the latest previous active limits.
                    // Existing rows (including deleted tombstones) are never overwritten.
                    a.lifecycleScope.launch { repo.ensureBudgetsForMonth(selectedMonth) }
                    content.label(monthLabel(selectedMonth), true)
                    content.action("‹ Предыдущий месяц") { month = selectedMonth.minusMonths(1); render(a.finance.state.value) }
                    content.action("Следующий месяц ›") {
                        month = selectedMonth.plusMonths(1)
                        render(a.finance.state.value)
                    }.isEnabled = selectedMonth < current.plusMonths(12)
                    content.action("+ Установить лимит") { budgetForm() }

                    val budgets = s.budgets.filter { it.month == selectedMonth.toString() }
                    if (budgets.isEmpty()) content.label("На этот месяц лимитов пока нет. Создай лимит — он будет повторяться в следующих месяцах.")
                    for (budget in budgets) {
                        val spent = s.entries.filter {
                            !it.stamp.deleted && it.status == "POSTED" && it.type == "EXPENSE" &&
                                it.categoryId == budget.categoryId && it.date.startsWith(selectedMonth.toString()) && it.owner == budget.owner
                        }.sumOf { it.amountMinor }
                        val percent = (spent.toDouble() / budget.amountMinor * 100).coerceAtMost(Int.MAX_VALUE.toDouble()).toInt()
                        val status = when {
                            spent > budget.amountMinor -> "Превышение: ${s.money(spent - budget.amountMinor)}"
                            percent >= 80 -> "Почти исчерпан"
                            else -> "Осталось: ${s.money(budget.amountMinor - spent)}"
                        }
                        content.card(
                            "${s.categoryName(budget.categoryId)} · ${Owners.label(budget.owner)}",
                            "${s.money(spent)} из ${s.money(budget.amountMinor)} · $percent%\n$status",
                            percent,
                            percent >= 80
                        ) { a.editOrDelete("Лимит", { budgetForm(budget) }) { repo.deleteBudget(budget.id) } }
                    }
                }

                "goals" -> {
                    b.title.text = "Цели накоплений"
                    content.label("Сначала создай цель, затем прямо под её карточкой укажи выделенную сумму.")
                    content.action("+ Новая цель") { goalForm() }
                    for (account in s.accounts.filter { it.isSavings && !it.archived }) {
                        val free = (summary.balances[account.id] ?: 0L) - s.goals.filter { it.accountId == account.id }.sumOf { it.reservedMinor }
                        content.label("${account.name}: свободно ${s.money(free)}${if (free < 0) " · выделено больше, чем осталось" else ""}")
                    }
                    if (s.goals.isEmpty()) content.label("Пока нет целей. Например, создай «Ноутбук», укажи целевую сумму 80 000 ₽, а затем выдели на неё часть копилки.")
                    for (goal in s.goals) {
                        val percent = (goal.reservedMinor.toDouble() / goal.targetMinor * 100).toInt()
                        val remaining = (goal.targetMinor - goal.reservedMinor).coerceAtLeast(0L)
                        val allocatedText = if (goal.reservedMinor == 0L) "Пока ничего не выделено" else "Выделено: ${s.money(goal.reservedMinor)}"
                        content.card(
                            goal.name,
                            "$allocatedText из ${s.money(goal.targetMinor)} · $percent%\n${s.accountName(goal.accountId)} · ${Owners.label(goal.owner)} · осталось выделить ${s.money(remaining)}",
                            percent
                        ) {
                            a.editOrDelete("Цель", { goalForm(goal) }) { repo.deleteGoal(goal.id) }
                        }
                        content.action(if (goal.reservedMinor == 0L) "Выделить средства на цель" else "Изменить выделенную сумму") {
                            goalAllocationForm(goal)
                        }
                    }
                }

                else -> {
                    b.title.text = "Ещё"
                    content.card("Профиль телефона", "Сейчас: ${Owners.label(ProfileStore.currentOwner(a))} · выбрать Саша / Даша", click = { a.showProfilePicker() })
                    content.card("Счета", "Карта Саши, карта Даши, наличные и накопительные счета", click = { select("accounts") })
                    content.card("Категории", "Свои категории доходов и расходов", click = { select("categories") })
                    content.card("Лимиты", "Лимиты автоматически переносятся на новый месяц", click = { select("budgets") })
                    content.card("Цели", "Целевая сумма и отдельное распределение средств", click = { select("goals") })
                    val prefs = a.getSharedPreferences("income_reminders", android.content.Context.MODE_PRIVATE)
                    val enabled = prefs.getBoolean("enabled", false)
                    content.card("Напоминания о доходах", if (enabled) "Включены · нажми для отключения" else "Выключены · нажми для включения", click = {
                        prefs.edit().putBoolean("enabled", !enabled).apply()
                        if (!enabled) {
                            if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(a, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) requestNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            else com.example.coinkeeper.worker.IncomeReminder.update(a, s)
                        } else a.getSystemService(android.app.NotificationManager::class.java)?.cancel(301)
                        render(s)
                    })
                    content.card("Синхронизация · beta", "Обмен по Wi-Fi или точке доступа", click = { SyncDialogs(a).open() })
                }
            }
        }
        observeFinance(::render)
    }
}
