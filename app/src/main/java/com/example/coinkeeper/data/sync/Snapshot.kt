package com.example.coinkeeper.data.sync

import com.example.coinkeeper.data.local.*
import com.example.coinkeeper.domain.money.Money
import org.json.JSONArray
import org.json.JSONObject
import java.time.*

data class Snapshot(
    val ledger: Ledger,
    val accounts: List<Account>,
    val categories: List<Category>,
    val regular: List<RegularIncome>,
    val entries: List<Entry>,
    val budgets: List<Budget>,
    val goals: List<Goal>
) {
    fun emptyBudget() = entries.all { it.type == "OPENING" } && regular.isEmpty() && budgets.isEmpty() && goals.isEmpty()
}

private fun obj(vararg pairs: Pair<String, Any?>) = JSONObject().apply { pairs.forEach { (k, v) -> put(k, v ?: JSONObject.NULL) } }
private fun JSONObject.str(k: String) = get(k) as String
private fun JSONObject.num(k: String): Long = when (val v = get(k)) {
    is Long -> v
    is Int -> v.toLong()
    else -> error("Некорректное число: $k")
}
private fun JSONObject.bool(k: String) = get(k) as Boolean
private fun JSONObject.nullStr(k: String) = if (!has(k) || isNull(k)) null else str(k)
private fun JSONObject.strOr(k: String, fallback: String) = if (!has(k) || isNull(k)) fallback else str(k)
private fun JSONObject.nullInt(k: String): Int? = if (!has(k) || isNull(k)) null else Math.toIntExact(num(k))
private fun JSONObject.intOr(k: String, fallback: Int) = if (!has(k) || isNull(k)) fallback else Math.toIntExact(num(k))

private fun Stamp.json() = obj("createdAtUtc" to createdAtUtc, "updatedAtUtc" to updatedAtUtc, "revisionVector" to revisionVector, "deleted" to deleted)
private fun readStamp(o: JSONObject) = Stamp(o.num("createdAtUtc"), o.num("updatedAtUtc"), o.str("revisionVector"), o.bool("deleted"))

private fun Ledger.json() = obj("id" to id, "name" to name, "currencyCode" to currencyCode, "timeZone" to timeZone, "stamp" to stamp.json())
private fun readLedger(o: JSONObject) = Ledger(o.str("id"), o.str("name"), o.str("currencyCode"), o.str("timeZone"), readStamp(o.getJSONObject("stamp")))

private fun Account.json() = obj("id" to id, "ledgerId" to ledgerId, "name" to name, "type" to type, "isSavings" to isSavings, "archived" to archived, "owner" to owner, "stamp" to stamp.json())
private fun readAccount(o: JSONObject) = Account(
    id = o.str("id"), ledgerId = o.str("ledgerId"), name = o.str("name"), type = o.str("type"),
    isSavings = o.bool("isSavings"), archived = o.bool("archived"), stamp = readStamp(o.getJSONObject("stamp")),
    owner = o.strOr("owner", Owners.SHARED)
)

private fun Category.json() = obj("id" to id, "ledgerId" to ledgerId, "name" to name, "kind" to kind, "archived" to archived, "owner" to owner, "stamp" to stamp.json())
private fun readCategory(o: JSONObject) = Category(
    id = o.str("id"), ledgerId = o.str("ledgerId"), name = o.str("name"), kind = o.str("kind"),
    archived = o.bool("archived"), stamp = readStamp(o.getJSONObject("stamp")), owner = o.strOr("owner", Owners.SHARED)
)

private fun RegularIncome.json() = obj(
    "id" to id, "ledgerId" to ledgerId, "name" to name, "amountMinor" to amountMinor,
    "dayOfMonth" to dayOfMonth, "startMonth" to startMonth, "accountId" to accountId,
    "categoryId" to categoryId, "archived" to archived, "stamp" to stamp.json(), "kind" to kind,
    "owner" to owner, "frequency" to frequency, "intervalDays" to intervalDays,
    "totalPayments" to totalPayments, "firstDueDate" to firstDueDate
)
private fun readRegularIncome(o: JSONObject) = RegularIncome(
    id = o.str("id"), ledgerId = o.str("ledgerId"), name = o.str("name"), amountMinor = o.num("amountMinor"),
    dayOfMonth = Math.toIntExact(o.num("dayOfMonth")), startMonth = o.str("startMonth"),
    accountId = o.str("accountId"), categoryId = o.str("categoryId"), archived = o.bool("archived"),
    stamp = readStamp(o.getJSONObject("stamp")), kind = o.strOr("kind", "INCOME"),
    owner = o.strOr("owner", Owners.SHARED), frequency = o.strOr("frequency", "MONTHLY"),
    intervalDays = o.intOr("intervalDays", 14), totalPayments = o.nullInt("totalPayments"),
    firstDueDate = o.nullStr("firstDueDate")
)

private fun Entry.json() = obj(
    "id" to id, "ledgerId" to ledgerId, "type" to type, "amountMinor" to amountMinor, "date" to date,
    "fromAccountId" to fromAccountId, "toAccountId" to toAccountId, "categoryId" to categoryId,
    "note" to note, "regularIncomeId" to regularIncomeId, "occurrenceMonth" to occurrenceMonth,
    "status" to status, "stamp" to stamp.json(), "owner" to owner, "occurrenceKey" to occurrenceKey
)
private fun readEntry(o: JSONObject) = Entry(
    id = o.str("id"), ledgerId = o.str("ledgerId"), type = o.str("type"), amountMinor = o.num("amountMinor"),
    date = o.str("date"), fromAccountId = o.nullStr("fromAccountId"), toAccountId = o.nullStr("toAccountId"),
    categoryId = o.nullStr("categoryId"), note = o.str("note"), regularIncomeId = o.nullStr("regularIncomeId"),
    occurrenceMonth = o.nullStr("occurrenceMonth"), status = o.str("status"), stamp = readStamp(o.getJSONObject("stamp")),
    owner = o.strOr("owner", Owners.SHARED), occurrenceKey = o.nullStr("occurrenceKey") ?: o.nullStr("occurrenceMonth")
)

private fun Budget.json() = obj("id" to id, "ledgerId" to ledgerId, "categoryId" to categoryId, "month" to month, "amountMinor" to amountMinor, "owner" to owner, "stamp" to stamp.json())
private fun readBudget(o: JSONObject) = Budget(
    id = o.str("id"), ledgerId = o.str("ledgerId"), categoryId = o.str("categoryId"), month = o.str("month"),
    amountMinor = o.num("amountMinor"), stamp = readStamp(o.getJSONObject("stamp")), owner = o.strOr("owner", Owners.SHARED)
)

private fun Goal.json() = obj("id" to id, "ledgerId" to ledgerId, "accountId" to accountId, "name" to name, "targetMinor" to targetMinor, "reservedMinor" to reservedMinor, "owner" to owner, "stamp" to stamp.json())
private fun readGoal(o: JSONObject) = Goal(
    id = o.str("id"), ledgerId = o.str("ledgerId"), accountId = o.str("accountId"), name = o.str("name"),
    targetMinor = o.num("targetMinor"), reservedMinor = o.num("reservedMinor"), stamp = readStamp(o.getJSONObject("stamp")),
    owner = o.strOr("owner", Owners.SHARED)
)

private fun <T> readList(o: JSONObject, name: String, read: (JSONObject) -> T): List<T> {
    val a = o.getJSONArray(name)
    require(a.length() <= 30000) { "Слишком много записей" }
    return (0 until a.length()).map { read(a.getJSONObject(it)) }
}

object SnapshotCodec {
    fun encode(s: Snapshot): JSONObject = obj(
        "protocol" to 1, "schema" to 3, "ledger" to s.ledger.json(),
        "accounts" to JSONArray(s.accounts.map { it.json() }),
        "categories" to JSONArray(s.categories.map { it.json() }),
        "regular" to JSONArray(s.regular.map { it.json() }),
        "entries" to JSONArray(s.entries.map { it.json() }),
        "budgets" to JSONArray(s.budgets.map { it.json() }),
        "goals" to JSONArray(s.goals.map { it.json() })
    )

    fun decode(o: JSONObject): Snapshot {
        require(o.num("protocol") == 1L && o.num("schema") in 2L..3L) { "Несовместимые версии приложения" }
        return Snapshot(
            readLedger(o.getJSONObject("ledger")), readList(o, "accounts", ::readAccount),
            readList(o, "categories", ::readCategory), readList(o, "regular", ::readRegularIncome),
            readList(o, "entries", ::readEntry), readList(o, "budgets", ::readBudget),
            readList(o, "goals", ::readGoal)
        ).also { validate(it) }
    }
}

private fun checkId(id: String) { require(id.length in 1..160 && id.matches(Regex("[A-Za-z0-9:_-]+"))) { "Неверный ID" } }

fun vector(stamp: Stamp): Map<String, Long> {
    val o = JSONObject(stamp.revisionVector)
    require(o.length() in 1..100)
    return o.keys().asSequence().associateWith { key -> checkId(key); o.num(key).also { require(it > 0) } }
}

fun validate(s: Snapshot) {
    val l = s.ledger
    checkId(l.id)
    require(!l.stamp.deleted && l.currencyCode in listOf("RUB", "EUR", "USD"))
    ZoneId.of(l.timeZone)
    vector(l.stamp)

    fun <T> rows(values: List<T>, id: (T) -> String, ledger: (T) -> String, stamp: (T) -> Stamp) {
        require(values.size <= 30000 && values.map(id).toSet().size == values.size)
        values.forEach { checkId(id(it)); require(ledger(it) == l.id); vector(stamp(it)) }
    }
    rows(s.accounts, { it.id }, { it.ledgerId }, { it.stamp })
    rows(s.categories, { it.id }, { it.ledgerId }, { it.stamp })
    rows(s.regular, { it.id }, { it.ledgerId }, { it.stamp })
    rows(s.entries, { it.id }, { it.ledgerId }, { it.stamp })
    rows(s.budgets, { it.id }, { it.ledgerId }, { it.stamp })
    rows(s.goals, { it.id }, { it.ledgerId }, { it.stamp })

    val a = s.accounts.associateBy { it.id }
    val c = s.categories.associateBy { it.id }
    val r = s.regular.associateBy { it.id }
    require(a.isNotEmpty())
    s.accounts.forEach { require(it.name.isNotBlank() && it.name.length <= 80 && it.type in listOf("CARD", "CASH") && Owners.valid(it.owner)) }
    s.categories.forEach { require(it.name.isNotBlank() && it.name.length <= 80 && it.kind in listOf("INCOME", "EXPENSE") && Owners.valid(it.owner)) }
    s.regular.forEach {
        require(it.name.isNotBlank() && it.name.length <= 80 && it.amountMinor in 1..Money.MAX_MINOR)
        require(it.dayOfMonth in 1..31 && it.kind in listOf("INCOME", "EXPENSE") && it.accountId in a)
        require(c[it.categoryId]?.kind == it.kind && Owners.valid(it.owner))
        require(it.frequency in listOf("MONTHLY", "BIWEEKLY"))
        YearMonth.parse(it.startMonth)
        if (it.frequency == "BIWEEKLY") {
            require(it.kind == "EXPENSE" && it.intervalDays == 14 && it.totalPayments != null && it.totalPayments in 1..120 && it.firstDueDate != null)
            LocalDate.parse(requireNotNull(it.firstDueDate))
        }
    }

    val occurrences = mutableSetOf<Pair<String, String>>()
    s.entries.forEach { e ->
        require(e.amountMinor in 1..Money.MAX_MINOR && e.status in listOf("POSTED", "VOID") && (e.status == "VOID") == e.stamp.deleted)
        require(Owners.valid(e.owner))
        LocalDate.parse(e.date)
        require(e.note.length <= 10000)
        when (e.type) {
            "OPENING" -> require(e.fromAccountId == null && e.toAccountId != null && a.containsKey(e.toAccountId) && e.categoryId == null)
            "TRANSFER" -> require(e.fromAccountId != null && a.containsKey(e.fromAccountId) && e.toAccountId != null && a.containsKey(e.toAccountId) && e.fromAccountId != e.toAccountId && e.categoryId == null)
            "INCOME" -> require(e.fromAccountId == null && e.toAccountId != null && a.containsKey(e.toAccountId) && c[e.categoryId]?.kind == "INCOME")
            "EXPENSE" -> require(e.toAccountId == null && e.fromAccountId != null && a.containsKey(e.fromAccountId) && c[e.categoryId]?.kind == "EXPENSE")
            else -> error("Неизвестный тип операции")
        }
        if (e.regularIncomeId != null) {
            val month = requireNotNull(e.occurrenceMonth)
            YearMonth.parse(month)
            val key = e.occurrenceKey ?: month
            require(r[e.regularIncomeId]?.kind == e.type && occurrences.add(e.regularIncomeId to key))
        } else {
            require(e.occurrenceMonth == null && e.occurrenceKey == null)
        }
    }

    require(s.budgets.map { Triple(it.categoryId, it.month, it.owner) }.toSet().size == s.budgets.size)
    s.budgets.forEach {
        require(c[it.categoryId]?.kind == "EXPENSE" && it.amountMinor in 1..Money.MAX_MINOR && Owners.valid(it.owner))
        YearMonth.parse(it.month)
    }
    s.goals.forEach {
        require(it.accountId in a && it.name.isNotBlank() && it.name.length <= 80)
        require(it.targetMinor in 1..Money.MAX_MINOR && it.reservedMinor in 0..it.targetMinor && Owners.valid(it.owner))
    }
}
