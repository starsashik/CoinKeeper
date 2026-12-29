package com.example.coinkeeper.data.sync

import androidx.room.withTransaction
import com.example.coinkeeper.data.local.*
import org.json.JSONObject

/** No socket I/O inside database transactions. A conflict aborts the complete merge. */
class SyncStore(private val db: CoinDatabase) {
    private val dao = db.dao()
    private suspend fun read(): Snapshot {
        val ledger = requireNotNull(dao.ledger()) { "Сначала настрой бюджет" }; val id = ledger.id
        return Snapshot(ledger,dao.allAccounts(id),dao.allCategories(id),dao.allRegular(id),dao.allEntries(id),dao.allBudgets(id),dao.allGoals(id))
    }
    suspend fun snapshot(): Snapshot = db.withTransaction { read() }
    suspend fun merge(remote: Snapshot, adoptEmpty: Boolean = false): Snapshot = db.withTransaction {
        validate(remote); val local = read()
        val result = if (local.ledger.id != remote.ledger.id) {
            require(adoptEmpty && local.emptyBudget()) { "Разные бюджеты. Можно подключить только пустой второй бюджет с явным разрешением." }
            // Caller explicitly approved replacing the initial setup; posted operations, templates, limits and goals are never silently discarded.
            dao.clearEntries(local.ledger.id)
            dao.clearRegular(local.ledger.id)
            dao.clearBudgets(local.ledger.id)
            dao.clearGoals(local.ledger.id)
            dao.clearAccounts(local.ledger.id)
            dao.clearCategories(local.ledger.id)
            dao.clearLedger(local.ledger.id)
            remote
        } else mergeSnapshots(local, remote)
        validate(result)
        dao.upsertLedger(result.ledger); dao.upsertAccounts(result.accounts); dao.upsertCategories(result.categories)
        dao.upsertRegular(result.regular); dao.upsertEntries(result.entries); dao.upsertBudgets(result.budgets); dao.upsertGoals(result.goals)
        read()
    }
}
fun mergeSnapshots(a: Snapshot,b: Snapshot): Snapshot {
    require(a.ledger.id==b.ledger.id && a.ledger.currencyCode==b.ledger.currencyCode && a.ledger.timeZone==b.ledger.timeZone) { "Несовместимые бюджеты" }
    return Snapshot(
        mergeOne(a.ledger,b.ledger,{it.stamp},{v,s->v.copy(stamp=s)},"Бюджет"),
        mergeRows(a.accounts,b.accounts,{it.id},{it.stamp},{v,s->v.copy(stamp=s)},"Счёт"),
        mergeRows(a.categories,b.categories,{it.id},{it.stamp},{v,s->v.copy(stamp=s)},"Категория"),
        mergeRows(a.regular,b.regular,{it.id},{it.stamp},{v,s->v.copy(stamp=s)},"Регулярный платёж"),
        mergeRows(a.entries,b.entries,{it.id},{it.stamp},{v,s->v.copy(stamp=s)},"Операция"),
        mergeRows(a.budgets,b.budgets,{it.id},{it.stamp},{v,s->v.copy(stamp=s)},"Лимит"),
        mergeRows(a.goals,b.goals,{it.id},{it.stamp},{v,s->v.copy(stamp=s)},"Цель")
    )
}
private fun <T> mergeRows(a: List<T>,b: List<T>,id:(T)->String,stamp:(T)->Stamp,copy:(T,Stamp)->T,label:String): List<T> {
    val result=a.associateBy(id).toMutableMap()
    for (v in b) { val key=id(v); result[key]=result[key]?.let { mergeOne(it,v,stamp,copy,"$label $key") } ?: v }
    return result.values.toList()
}
private fun <T> mergeOne(a:T,b:T,stamp:(T)->Stamp,copy:(T,Stamp)->T,label:String):T {
    val sa=stamp(a); val sb=stamp(b); val va=vector(sa); val vb=vector(sb); val keys=va.keys+vb.keys
    val aNew=keys.any { (va[it]?:0L)>(vb[it]?:0L) }; val bNew=keys.any { (vb[it]?:0L)>(va[it]?:0L) }
    if(aNew&&!bNew) return a; if(bNew&&!aNew) return b
    val same = copy(a,Stamp(0,0,"{}",sa.deleted)) == copy(b,Stamp(0,0,"{}",sb.deleted))
    require(same) { "Конфликт: $label изменён по-разному. Обмен отменён, исходные данные сохранены. Сверьте записи на обоих устройствах." }
    val merged=JSONObject(); keys.sorted().forEach { merged.put(it,maxOf(va[it]?:0L,vb[it]?:0L)) }
    return copy(a,Stamp(minOf(sa.createdAtUtc,sb.createdAtUtc),maxOf(sa.updatedAtUtc,sb.updatedAtUtc),merged.toString(),sa.deleted))
}
