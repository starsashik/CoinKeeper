package com.example.coinkeeper
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.coinkeeper.data.local.CoinDatabase
import com.example.coinkeeper.data.repository.FinanceRepository
import com.example.coinkeeper.data.repository.FinanceState
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RepositoryTest {
    @Test fun setupAndOneIncomePerMonth() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, CoinDatabase::class.java).build()
        try {
            val repo = FinanceRepository(db)
            repo.setup("RUB", 3000000, 0, 1000000)
            var s: FinanceState = repo.state.first { it.ledger != null }
            assertEquals(3, s.accounts.size)
            val card = s.accounts.first { it.type == "CARD" && it.owner == "SASHA" }
            val salary = s.categories.first { it.name == "Зарплата" }
            repo.addRegular("Зарплата", 500000, 31, card.id, salary.id)
            s = repo.state.first { it.regular.size == 1 }
            val r = s.regular.single()
            assertEquals(2, s.entries.size) // plan is not a transaction
            repo.confirmRegular(r.id, YearMonth.from(s.today()), s.today(), 480000)
            assertTrue(runCatching { repo.confirmRegular(r.id, YearMonth.from(s.today()), s.today(), 480000) }.isFailure)
            s = repo.state.first { it.entries.size == 3 }
            assertEquals(480000L, s.entries.single { it.type == "INCOME" }.amountMinor)
        } finally { db.close() }
    }
}
