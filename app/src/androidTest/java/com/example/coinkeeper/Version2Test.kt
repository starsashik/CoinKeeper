package com.example.coinkeeper
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.coinkeeper.data.local.CoinDatabase
import com.example.coinkeeper.data.repository.FinanceRepository
import com.example.coinkeeper.data.sync.*
import kotlinx.coroutines.runBlocking
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Version2Test {
    private fun db() = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, CoinDatabase::class.java).build()
    @Test fun subscriptionsAndBudgetsAndMerge() = runBlocking {
        val a=db(); val b=db()
        try {
            val ra=FinanceRepository(a); val rb=FinanceRepository(b)
            ra.setup("RUB",500000,0,200000); rb.setup("RUB",0,0,0)
            val seed=ra.sync.snapshot(); val card=seed.accounts.first{it.type=="CARD"}; val cash=seed.accounts.first{it.isSavings}; val cat=seed.categories.first{it.kind=="EXPENSE"}
            ra.addRegular("Тестовая подписка",10000,31,card.id,cat.id,"EXPENSE")
            val sub=ra.sync.snapshot().regular.single(); val due=YearMonth.parse(sub.startMonth).atEndOfMonth()
            rb.sync.merge(ra.sync.snapshot(),true)
            ra.processSubscriptions(due); rb.processSubscriptions(due); ra.processSubscriptions(due)
            val merged=ra.sync.merge(rb.sync.snapshot()); rb.sync.merge(merged)
            assertEquals(1,merged.entries.count{it.regularIncomeId==sub.id})
            ra.saveBudget(cat.id,YearMonth.from(due),30000); ra.saveGoal("Цель",cash.id,300000,100000)
            assertTrue(runCatching{ra.saveGoal("Лишнее",cash.id,400000,150000)}.isFailure)
            val end=rb.sync.merge(ra.sync.snapshot()); assertEquals(1,end.budgets.size); assertEquals(1,end.goals.size)
            val rec=merged.entries.single{it.regularIncomeId==sub.id}; ra.deleteEntry(rec.id); ra.processSubscriptions(due)
            assertTrue(ra.sync.snapshot().entries.single{it.id==rec.id}.stamp.deleted)
            assertTrue(rb.sync.merge(ra.sync.snapshot()).entries.single{it.id==rec.id}.stamp.deleted)
        } finally { a.close(); b.close() }
    }
    @Test fun independentEditsRejectConflict() = runBlocking {
        val a=db(); val b=db()
        try {
            val ra=FinanceRepository(a); val rb=FinanceRepository(b)
            ra.setup("EUR",0,0,0); rb.setup("EUR",0,0,0); rb.sync.merge(ra.sync.snapshot(),true)
            val id=ra.sync.snapshot().accounts.first{it.type=="CARD"}.id
            ra.saveAccount("A","CARD",false,0,id); rb.saveAccount("B","CARD",false,0,id)
            assertTrue(runCatching{ra.sync.merge(rb.sync.snapshot())}.isFailure)
            assertEquals("A",ra.sync.snapshot().accounts.first{it.id==id}.name)
        } finally { a.close(); b.close() }
    }
    @Test fun budgetsCarryForwardLatestLimitAndRespectDeletedStopMarker() = runBlocking {
        val database = db()
        try {
            val repo = FinanceRepository(database)
            repo.setup("RUB", 0, 0, 0)
            val seed = repo.sync.snapshot()
            val category = seed.categories.first { it.kind == "EXPENSE" }
            val december = YearMonth.of(2026, 12)
            val january = december.plusMonths(1)
            val february = january.plusMonths(1)
            val march = february.plusMonths(1)

            repo.saveBudget(category.id, december, 150000)
            repo.ensureBudgetsForMonth(january)
            var budgets = repo.sync.snapshot().budgets
            assertEquals(150000L, budgets.single { it.month == january.toString() }.amountMinor)

            repo.saveBudget(category.id, january, 175000)
            repo.ensureBudgetsForMonth(february)
            budgets = repo.sync.snapshot().budgets
            assertEquals(175000L, budgets.single { it.month == february.toString() }.amountMinor)

            val februaryBudget = budgets.single { it.month == february.toString() }
            repo.deleteBudget(februaryBudget.id)
            repo.ensureBudgetsForMonth(march)
            budgets = repo.sync.snapshot().budgets
            assertFalse(budgets.any { it.month == march.toString() && !it.stamp.deleted })
        } finally {
            database.close()
        }
    }

}
