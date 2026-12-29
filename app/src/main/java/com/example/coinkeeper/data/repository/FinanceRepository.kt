package com.example.coinkeeper.data.repository

import androidx.room.withTransaction
import com.example.coinkeeper.data.local.*
import com.example.coinkeeper.domain.money.Money
import java.time.*
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

data class FinanceState(
    val loaded: Boolean = false,
    val ledger: Ledger? = null,
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val regular: List<RegularIncome> = emptyList(),
    val budgets: List<Budget> = emptyList(),
    val goals: List<Goal> = emptyList()
) {
    fun today(): LocalDate = LocalDate.now(ledger?.let { ZoneId.of(it.timeZone) } ?: ZoneId.systemDefault())
}

class FinanceRepository(private val db: CoinDatabase) {
    private val dao = db.dao()
    val sync = com.example.coinkeeper.data.sync.SyncStore(db)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: Flow<FinanceState> = dao.observeLedger().flatMapLatest { ledger ->
        if (ledger == null) flowOf(FinanceState(loaded = true)) else combine(
            dao.observeAccounts(ledger.id),
            dao.observeCategories(ledger.id),
            dao.observeEntries(ledger.id),
            dao.observeRegular(ledger.id)
        ) { accounts, categories, entries, regular ->
            FinanceState(true, ledger, accounts, categories, entries, regular)
        }.combine(dao.observeBudgets(ledger.id)) { s, budgets -> s.copy(budgets = budgets) }
            .combine(dao.observeGoals(ledger.id)) { s, goals -> s.copy(goals = goals) }
    }

    private fun uuid() = UUID.randomUUID().toString()

    private suspend fun stamp(previous: Stamp? = null): Stamp {
        val device = dao.device() ?: DeviceState(deviceId = uuid(), counter = 0)
        val next = Math.addExact(device.counter, 1L)
        dao.saveDevice(device.copy(counter = next))
        val now = System.currentTimeMillis()
        val vector = org.json.JSONObject(previous?.revisionVector ?: "{}")
        vector.put(device.deviceId, next)
        return Stamp(previous?.createdAtUtc ?: now, now, vector.toString())
    }

    private suspend fun requireLedger() = requireNotNull(dao.ledger()) { "Сначала настрой бюджет" }

    private suspend fun account(id: String?, ledger: Ledger): Account {
        val value = id?.let { dao.account(it) }
        require(value != null && value.ledgerId == ledger.id) { "Выбери счёт" }
        return value
    }

    private suspend fun category(id: String?, kind: String, ledger: Ledger): Category {
        val value = id?.let { dao.category(it) }
        require(value != null && value.ledgerId == ledger.id && value.kind == kind) { "Выбери действующую категорию" }
        return value
    }

    private fun validateOwner(owner: String) {
        require(Owners.valid(owner)) { "Выбери владельца: Саша, Даша или общие" }
    }

    suspend fun setup(currency: String, sashaCard: Long, dashaCard: Long, cash: Long) = db.withTransaction {
        if (dao.ledger() != null) return@withTransaction
        require(currency in listOf("RUB", "EUR", "USD"))
        require(listOf(sashaCard, dashaCard, cash).all { it in 0..Money.MAX_MINOR })
        val ledger = Ledger(uuid(), "Семейный бюджет", currency, ZoneId.systemDefault().id, stamp())
        dao.insertLedger(ledger)
        val date = LocalDate.now(ZoneId.of(ledger.timeZone)).toString()
        val defaults = listOf(
            Triple("card:sasha", "Карта Саши", sashaCard) to Owners.SASHA,
            Triple("card:dasha", "Карта Даши", dashaCard) to Owners.DASHA,
            Triple("cash", "Копилка (наличные)", cash) to Owners.SHARED
        )
        for ((accountInfo, owner) in defaults) {
            val (key, name, amount) = accountInfo
            val id = "${ledger.id}:$key"
            dao.insertAccount(Account(id, ledger.id, name, if (key == "cash") "CASH" else "CARD", key == "cash", stamp = stamp(), owner = owner))
            if (amount > 0) {
                dao.insertEntry(Entry(uuid(), ledger.id, "OPENING", amount, date, toAccountId = id, note = "Начальный остаток", stamp = stamp(), owner = owner))
            }
        }
        val incomes = listOf("Зарплата", "Подработка", "Подарок", "Возврат", "Прочие доходы")
        val expenses = listOf("Продукты", "Кафе", "Транспорт", "Дом и ЖКХ", "Здоровье", "Одежда", "Развлечения", "Подписки", "Обучение", "Подарки", "Прочее")
        for ((kind, names) in listOf("INCOME" to incomes, "EXPENSE" to expenses)) {
            for ((index, name) in names.withIndex()) {
                dao.insertCategory(Category("${ledger.id}:$kind:$index", ledger.id, name, kind, stamp = stamp(), owner = Owners.SHARED))
            }
        }
    }

    suspend fun addEntry(
        kind: String,
        amount: Long,
        date: LocalDate,
        accountId: String,
        otherId: String?,
        categoryId: String?,
        note: String,
        editId: String? = null,
        owner: String = Owners.SHARED
    ) = db.withTransaction {
        val ledger = requireLedger()
        validateOwner(owner)
        require(amount in 1..Money.MAX_MINOR) { "Недопустимая сумма" }
        require(date <= LocalDate.now(ZoneId.of(ledger.timeZone))) { "Будущую операцию пока нельзя провести" }
        val source = account(accountId, ledger).id
        val entry = when (kind) {
            "INCOME" -> Entry(uuid(), ledger.id, kind, amount, date.toString(), toAccountId = source, categoryId = category(categoryId, kind, ledger).id, note = note.trim(), stamp = stamp(), owner = owner)
            "EXPENSE" -> Entry(uuid(), ledger.id, kind, amount, date.toString(), fromAccountId = source, categoryId = category(categoryId, kind, ledger).id, note = note.trim(), stamp = stamp(), owner = owner)
            "TRANSFER" -> {
                val dest = account(otherId, ledger).id
                require(dest != source) { "Выбери разные счета" }
                Entry(uuid(), ledger.id, kind, amount, date.toString(), fromAccountId = source, toAccountId = dest, note = note.trim(), stamp = stamp(), owner = owner)
            }
            else -> error("Неизвестный тип операции")
        }
        if (editId == null) dao.insertEntry(entry) else {
            val old = requireNotNull(dao.entry(editId))
            require(old.ledgerId == ledger.id && !old.stamp.deleted && old.type == kind && old.type != "OPENING")
            dao.updateEntry(entry.copy(
                id = old.id,
                regularIncomeId = old.regularIncomeId,
                occurrenceMonth = old.occurrenceMonth,
                occurrenceKey = old.occurrenceKey,
                stamp = stamp(old.stamp)
            ))
        }
    }

    suspend fun addRegular(
        name: String,
        amount: Long,
        day: Int,
        accountId: String,
        categoryId: String,
        kind: String = "INCOME",
        owner: String = Owners.SHARED,
        frequency: String = "MONTHLY",
        firstDueDate: LocalDate? = null,
        totalPayments: Int? = null
    ) = db.withTransaction {
        val ledger = requireLedger()
        validateOwner(owner)
        require(name.isNotBlank() && name.length <= 80) { "Название: от 1 до 80 символов" }
        require(amount in 1..Money.MAX_MINOR && day in 1..31) { "Проверь сумму и день" }
        require(kind in listOf("INCOME", "EXPENSE"))
        require(frequency in listOf("MONTHLY", "BIWEEKLY"))
        require(frequency != "BIWEEKLY" || kind == "EXPENSE") { "Платёж раз в 2 недели пока доступен только для расходов" }
        if (frequency == "BIWEEKLY") {
            require(firstDueDate != null) { "Укажи дату первого платежа" }
            require(totalPayments != null && totalPayments in 1..120) { "Укажи количество платежей от 1 до 120" }
        }
        val a = account(accountId, ledger)
        val c = category(categoryId, kind, ledger)
        val today = LocalDate.now(ZoneId.of(ledger.timeZone))
        val current = YearMonth.from(today)
        val startMonth = if (frequency == "BIWEEKLY") YearMonth.from(requireNotNull(firstDueDate)) else {
            if (kind == "EXPENSE" && Money.dueDate(current, day) < today) current.plusMonths(1) else current
        }
        dao.insertRegular(
            RegularIncome(
                uuid(), ledger.id, name.trim(), amount, day, startMonth.toString(), a.id, c.id,
                stamp = stamp(), kind = kind, owner = owner, frequency = frequency,
                intervalDays = 14, totalPayments = totalPayments,
                firstDueDate = firstDueDate?.toString()
            )
        )
    }

    suspend fun editRegular(
        id: String,
        name: String,
        amount: Long,
        day: Int,
        accountId: String,
        categoryId: String,
        owner: String,
        frequency: String,
        firstDueDate: LocalDate?,
        totalPayments: Int?
    ) = db.withTransaction {
        processSubscriptions()
        val ledger = requireLedger()
        val old = requireNotNull(dao.regular(id))
        validateOwner(owner)
        require(old.ledgerId == ledger.id && !old.archived)
        require(name.isNotBlank() && name.length <= 80 && amount in 1..Money.MAX_MINOR && day in 1..31)
        require(frequency in listOf("MONTHLY", "BIWEEKLY"))
        require(frequency != "BIWEEKLY" || old.kind == "EXPENSE")
        if (frequency == "BIWEEKLY") {
            require(firstDueDate != null && totalPayments != null && totalPayments in 1..120) { "Укажи дату начала и количество платежей от 1 до 120" }
        }
        val a = account(accountId, ledger)
        val c = category(categoryId, old.kind, ledger)
        val startMonth = when {
            frequency == "BIWEEKLY" -> YearMonth.from(requireNotNull(firstDueDate)).toString()
            old.frequency == "BIWEEKLY" -> {
                val today = LocalDate.now(ZoneId.of(ledger.timeZone))
                val current = YearMonth.from(today)
                if (old.kind == "EXPENSE" && Money.dueDate(current, day) < today) current.plusMonths(1).toString() else current.toString()
            }
            else -> old.startMonth
        }
        dao.updateRegular(old.copy(
            name = name.trim(), amountMinor = amount, dayOfMonth = day,
            accountId = a.id, categoryId = c.id, owner = owner,
            frequency = frequency, intervalDays = 14, totalPayments = totalPayments,
            firstDueDate = firstDueDate?.toString(), startMonth = startMonth,
            stamp = stamp(old.stamp)
        ))
        processSubscriptions()
    }

    suspend fun confirmRegular(id: String, month: YearMonth, actualDate: LocalDate, amount: Long) = db.withTransaction {
        val ledger = requireLedger()
        val item = requireNotNull(dao.regular(id)) { "Шаблон не найден" }
        require(item.ledgerId == ledger.id && !item.archived && item.kind == "INCOME") { "Шаблон отключён" }
        require(month.toString() >= item.startMonth && month <= YearMonth.now(ZoneId.of(ledger.timeZone))) { "Недопустимый расчётный месяц" }
        require(actualDate <= LocalDate.now(ZoneId.of(ledger.timeZone)) && YearMonth.from(actualDate) >= YearMonth.parse(item.startMonth)) { "Проверь фактическую дату" }
        require(amount in 1..Money.MAX_MINOR) { "Недопустимая сумма" }
        require(dao.occurrence(ledger.id, id, month.toString()) == null) { "Доход за этот месяц уже учтён" }
        val a = account(item.accountId, ledger)
        val c = category(item.categoryId, "INCOME", ledger)
        val stableId = UUID.nameUUIDFromBytes("${ledger.id}:income:$id:$month".toByteArray(Charsets.UTF_8)).toString()
        dao.insertEntry(Entry(
            stableId, ledger.id, "INCOME", amount, actualDate.toString(),
            toAccountId = a.id, categoryId = c.id, note = item.name,
            regularIncomeId = id, occurrenceMonth = month.toString(),
            stamp = stamp(), owner = item.owner, occurrenceKey = month.toString()
        ))
    }

    suspend fun archiveRegular(id: String) = db.withTransaction {
        processSubscriptions()
        val ledger = requireLedger()
        val item = requireNotNull(dao.regular(id))
        require(item.ledgerId == ledger.id)
        dao.updateRegular(item.copy(archived = true, stamp = stamp(item.stamp)))
    }

    suspend fun processSubscriptions(asOf: LocalDate? = null) = db.withTransaction {
        val ledger = dao.ledger() ?: return@withTransaction
        val today = asOf ?: LocalDate.now(ZoneId.of(ledger.timeZone))
        for (item in dao.activeSubscriptions(ledger.id)) {
            if (item.frequency == "BIWEEKLY") {
                val first = item.firstDueDate?.let(LocalDate::parse) ?: continue
                val count = item.totalPayments ?: continue
                for (index in 0 until count) {
                    val due = first.plusDays(item.intervalDays.toLong() * index)
                    if (due > today) break
                    val key = due.toString()
                    if (dao.occurrence(ledger.id, item.id, key) == null) {
                        val id = UUID.nameUUIDFromBytes("${ledger.id}:expense:${item.id}:$key".toByteArray(Charsets.UTF_8)).toString()
                        dao.insertEntry(Entry(
                            id, ledger.id, "EXPENSE", item.amountMinor, due.toString(),
                            fromAccountId = item.accountId, categoryId = item.categoryId,
                            note = item.name, regularIncomeId = item.id,
                            occurrenceMonth = YearMonth.from(due).toString(),
                            stamp = stamp(), owner = item.owner, occurrenceKey = key
                        ))
                    }
                }
            } else {
                var month = YearMonth.parse(item.startMonth)
                while (month <= YearMonth.from(today)) {
                    val due = Money.dueDate(month, item.dayOfMonth)
                    val key = month.toString()
                    if (due <= today && dao.occurrence(ledger.id, item.id, key) == null) {
                        val id = UUID.nameUUIDFromBytes("${ledger.id}:expense:${item.id}:$month".toByteArray(Charsets.UTF_8)).toString()
                        dao.insertEntry(Entry(
                            id, ledger.id, "EXPENSE", item.amountMinor, due.toString(),
                            fromAccountId = item.accountId, categoryId = item.categoryId,
                            note = item.name, regularIncomeId = item.id,
                            occurrenceMonth = month.toString(), stamp = stamp(),
                            owner = item.owner, occurrenceKey = key
                        ))
                    }
                    month = month.plusMonths(1)
                }
            }
        }
    }

    suspend fun deleteEntry(id: String) = db.withTransaction {
        val ledger = requireLedger()
        val old = requireNotNull(dao.entry(id))
        require(old.ledgerId == ledger.id && old.type != "OPENING" && !old.stamp.deleted)
        dao.updateEntry(old.copy(status = "VOID", stamp = stamp(old.stamp).copy(deleted = true)))
    }

    suspend fun saveAccount(
        name: String,
        type: String,
        savings: Boolean,
        initial: Long,
        id: String? = null,
        owner: String = Owners.SHARED
    ) = db.withTransaction {
        val l = requireLedger()
        validateOwner(owner)
        require(name.isNotBlank() && name.length <= 80 && type in listOf("CARD", "CASH"))
        require(initial in 0..Money.MAX_MINOR)
        if (id == null) {
            val key = uuid()
            dao.insertAccount(Account(key, l.id, name.trim(), type, savings, stamp = stamp(), owner = owner))
            if (initial > 0) dao.insertEntry(Entry(
                uuid(), l.id, "OPENING", initial, LocalDate.now(ZoneId.of(l.timeZone)).toString(),
                toAccountId = key, note = "Начальный остаток", stamp = stamp(), owner = owner
            ))
        } else {
            val old = account(id, l)
            require(savings || dao.goals(l.id).none { it.accountId == id }) { "Сначала перенеси цели на другой накопительный счёт" }
            dao.updateAccount(old.copy(name = name.trim(), type = type, isSavings = savings, owner = owner, stamp = stamp(old.stamp)))
            // An opening balance belongs to the account itself; keep its owner aligned when the account is reassigned.
            dao.openingEntries(l.id, id).forEach { opening ->
                dao.updateEntry(opening.copy(owner = owner, stamp = stamp(opening.stamp)))
            }
        }
    }

    suspend fun saveCategory(name: String, kind: String, id: String? = null, owner: String = Owners.SHARED) = db.withTransaction {
        val l = requireLedger()
        validateOwner(owner)
        require(name.isNotBlank() && name.length <= 80 && kind in listOf("INCOME", "EXPENSE"))
        if (id == null) {
            dao.insertCategory(Category(uuid(), l.id, name.trim(), kind, stamp = stamp(), owner = owner))
        } else {
            val old = category(id, kind, l)
            dao.updateCategory(old.copy(name = name.trim(), owner = owner, stamp = stamp(old.stamp)))
        }
    }

    suspend fun deleteCategory(id: String) = db.withTransaction {
        val ledger = requireLedger()
        val old = requireNotNull(dao.category(id))
        require(old.ledgerId == ledger.id)
        dao.updateCategory(old.copy(stamp = stamp(old.stamp).copy(deleted = true)))
    }

    suspend fun ensureBudgetsForMonth(month: YearMonth) = db.withTransaction {
        val ledger = requireLedger()
        val all = dao.allBudgets(ledger.id)
        val activeCategoryIds = dao.allCategories(ledger.id).filter { !it.stamp.deleted && !it.archived && it.kind == "EXPENSE" }.map { it.id }.toSet()
        val currentKeys = all.filter { it.month == month.toString() }.map { it.categoryId to it.owner }.toSet()
        val latestPriorRows = all
            .filter { YearMonth.parse(it.month) < month && it.categoryId in activeCategoryIds }
            .groupBy { it.categoryId to it.owner }
            .values
            .mapNotNull { rows -> rows.maxByOrNull { it.month } }

        for (previous in latestPriorRows) {
            if (previous.stamp.deleted || (previous.categoryId to previous.owner) in currentKeys) continue
            val id = UUID.nameUUIDFromBytes("${ledger.id}:budget:${previous.categoryId}:${previous.owner}:$month".toByteArray(Charsets.UTF_8)).toString()
            if (dao.budget(id) == null) {
                dao.saveBudget(Budget(id, ledger.id, previous.categoryId, month.toString(), previous.amountMinor, stamp(), previous.owner))
            }
        }
    }

    suspend fun saveBudget(categoryId: String, month: YearMonth, amount: Long, owner: String = Owners.SHARED) = db.withTransaction {
        val l = requireLedger()
        validateOwner(owner)
        category(categoryId, "EXPENSE", l)
        require(amount in 1..Money.MAX_MINOR)
        val existing = dao.allBudgets(l.id).firstOrNull { it.categoryId == categoryId && it.month == month.toString() && it.owner == owner }
        val id = existing?.id ?: UUID.nameUUIDFromBytes("${l.id}:budget:$categoryId:$owner:$month".toByteArray(Charsets.UTF_8)).toString()
        dao.saveBudget(Budget(id, l.id, categoryId, month.toString(), amount, stamp(existing?.stamp), owner))
    }

    suspend fun deleteBudget(id: String) = db.withTransaction {
        val l = requireLedger()
        val old = requireNotNull(dao.budget(id))
        require(old.ledgerId == l.id)
        dao.saveBudget(old.copy(stamp = stamp(old.stamp).copy(deleted = true)))
    }

    suspend fun saveGoal(
        name: String,
        accountId: String,
        target: Long,
        reserved: Long,
        id: String? = null,
        owner: String = Owners.SHARED
    ) = db.withTransaction {
        val l = requireLedger()
        validateOwner(owner)
        val a = account(accountId, l)
        require(a.isSavings) { "Выбери накопительный счёт" }
        require(name.isNotBlank() && name.length <= 80 && target in 1..Money.MAX_MINOR && reserved in 0..target)
        val entries = dao.allEntries(l.id).filter { !it.stamp.deleted && it.status == "POSTED" }
        val balance = entries.sumOf { (if (it.toAccountId == a.id) it.amountMinor else 0L) - (if (it.fromAccountId == a.id) it.amountMinor else 0L) }
        val others = dao.goals(l.id).filter { it.accountId == a.id && it.id != id }.sumOf { it.reservedMinor }
        require(reserved <= (balance - others).coerceAtLeast(0)) { "Не хватает свободных средств на накопительном счёте" }
        val old = id?.let { requireNotNull(dao.goal(it)) }
        require(old == null || old.ledgerId == l.id)
        dao.saveGoal(Goal(id ?: uuid(), l.id, a.id, name.trim(), target, reserved, stamp(old?.stamp), owner))
    }

    suspend fun deleteGoal(id: String) = db.withTransaction {
        val l = requireLedger()
        val old = requireNotNull(dao.goal(id))
        require(old.ledgerId == l.id)
        dao.saveGoal(old.copy(stamp = stamp(old.stamp).copy(deleted = true)))
    }
}
