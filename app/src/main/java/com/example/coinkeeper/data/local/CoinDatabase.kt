package com.example.coinkeeper.data.local

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface FinanceDao {
    @Query("SELECT * FROM ledgers LIMIT 1") suspend fun ledger(): Ledger?
    @Query("SELECT * FROM ledgers LIMIT 1") fun observeLedger(): Flow<Ledger?>
    @Query("SELECT * FROM accounts WHERE ledgerId = :ledgerId AND deleted = 0 ORDER BY isSavings, name") fun observeAccounts(ledgerId: String): Flow<List<Account>>
    // Keep deleted categories in state so old transactions still display their original category name.
    @Query("SELECT * FROM categories WHERE ledgerId = :ledgerId ORDER BY name") fun observeCategories(ledgerId: String): Flow<List<Category>>
    @Query("SELECT * FROM `transactions` WHERE ledgerId = :ledgerId ORDER BY date DESC, createdAtUtc DESC, id DESC") fun observeEntries(ledgerId: String): Flow<List<Entry>>
    @Query("SELECT * FROM regular_incomes WHERE ledgerId = :ledgerId AND deleted = 0 ORDER BY dayOfMonth, name") fun observeRegular(ledgerId: String): Flow<List<RegularIncome>>
    @Query("SELECT * FROM accounts WHERE id = :id AND deleted = 0 AND archived = 0") suspend fun account(id: String): Account?
    @Query("SELECT * FROM categories WHERE id = :id AND deleted = 0 AND archived = 0") suspend fun category(id: String): Category?
    @Query("SELECT * FROM regular_incomes WHERE id = :id AND deleted = 0") suspend fun regular(id: String): RegularIncome?
    @Query("SELECT * FROM `transactions` WHERE ledgerId = :ledgerId AND regularIncomeId = :id AND occurrenceKey = :key LIMIT 1") suspend fun occurrence(ledgerId: String, id: String, key: String): Entry?
    @Query("SELECT * FROM device_state WHERE id = 1") suspend fun device(): DeviceState?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveDevice(value: DeviceState)
    @Insert suspend fun insertLedger(value: Ledger)
    @Insert suspend fun insertAccount(value: Account)
    @Insert suspend fun insertCategory(value: Category)
    @Insert suspend fun insertEntry(value: Entry)
    @Insert suspend fun insertRegular(value: RegularIncome)
    @Update suspend fun updateRegular(value: RegularIncome)
    @Update suspend fun updateAccount(value: Account)
    @Update suspend fun updateCategory(value: Category)
    @Update suspend fun updateEntry(value: Entry)
    @Query("SELECT * FROM `transactions` WHERE id = :id") suspend fun entry(id: String): Entry?
    @Query("SELECT * FROM `transactions` WHERE ledgerId = :ledgerId AND type = 'OPENING' AND toAccountId = :accountId") suspend fun openingEntries(ledgerId: String, accountId: String): List<Entry>
    @Query("SELECT * FROM `transactions` WHERE ledgerId = :id") suspend fun allEntries(id: String): List<Entry>
    @Query("SELECT * FROM regular_incomes WHERE ledgerId = :id AND deleted = 0 AND archived = 0 AND kind = 'EXPENSE'") suspend fun activeSubscriptions(id: String): List<RegularIncome>
    @Query("SELECT * FROM budgets WHERE ledgerId = :id AND deleted = 0 ORDER BY month DESC") fun observeBudgets(id: String): Flow<List<Budget>>
    @Query("SELECT * FROM goals WHERE ledgerId = :id AND deleted = 0 ORDER BY name") fun observeGoals(id: String): Flow<List<Goal>>
    @Query("SELECT * FROM goals WHERE ledgerId = :id AND deleted = 0") suspend fun goals(id: String): List<Goal>
    @Query("SELECT * FROM budgets WHERE id = :id") suspend fun budget(id: String): Budget?
    @Query("SELECT * FROM goals WHERE id = :id") suspend fun goal(id: String): Goal?
    @Upsert suspend fun saveBudget(value: Budget)
    @Upsert suspend fun saveGoal(value: Goal)
    @Query("SELECT * FROM accounts WHERE ledgerId = :id") suspend fun allAccounts(id: String): List<Account>
    @Query("SELECT * FROM categories WHERE ledgerId = :id") suspend fun allCategories(id: String): List<Category>
    @Query("SELECT * FROM regular_incomes WHERE ledgerId = :id") suspend fun allRegular(id: String): List<RegularIncome>
    @Query("SELECT * FROM budgets WHERE ledgerId = :id") suspend fun allBudgets(id: String): List<Budget>
    @Query("SELECT * FROM goals WHERE ledgerId = :id") suspend fun allGoals(id: String): List<Goal>
    @Upsert suspend fun upsertLedger(value: Ledger)
    @Upsert suspend fun upsertAccounts(value: List<Account>)
    @Upsert suspend fun upsertCategories(value: List<Category>)
    @Upsert suspend fun upsertRegular(value: List<RegularIncome>)
    @Upsert suspend fun upsertEntries(value: List<Entry>)
    @Upsert suspend fun upsertBudgets(value: List<Budget>)
    @Upsert suspend fun upsertGoals(value: List<Goal>)
    @Query("DELETE FROM `transactions` WHERE ledgerId = :id") suspend fun clearEntries(id: String)
    @Query("DELETE FROM regular_incomes WHERE ledgerId = :id") suspend fun clearRegular(id: String)
    @Query("DELETE FROM budgets WHERE ledgerId = :id") suspend fun clearBudgets(id: String)
    @Query("DELETE FROM goals WHERE ledgerId = :id") suspend fun clearGoals(id: String)
    @Query("DELETE FROM accounts WHERE ledgerId = :id") suspend fun clearAccounts(id: String)
    @Query("DELETE FROM categories WHERE ledgerId = :id") suspend fun clearCategories(id: String)
    @Query("DELETE FROM ledgers WHERE id = :id") suspend fun clearLedger(id: String)
}

@Database(
    entities = [Ledger::class, DeviceState::class, Account::class, Category::class, Entry::class, RegularIncome::class, Budget::class, Goal::class],
    version = 3,
    exportSchema = true
)
abstract class CoinDatabase : RoomDatabase() {
    abstract fun dao(): FinanceDao

    companion object {
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE regular_incomes ADD COLUMN kind TEXT NOT NULL DEFAULT 'INCOME'")
                db.execSQL("CREATE TABLE IF NOT EXISTS budgets (id TEXT NOT NULL PRIMARY KEY, ledgerId TEXT NOT NULL, categoryId TEXT NOT NULL, month TEXT NOT NULL, amountMinor INTEGER NOT NULL, createdAtUtc INTEGER NOT NULL, updatedAtUtc INTEGER NOT NULL, revisionVector TEXT NOT NULL, deleted INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_budgets_ledgerId ON budgets(ledgerId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_budgets_categoryId ON budgets(categoryId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_budgets_ledgerId_categoryId_month ON budgets(ledgerId, categoryId, month)")
                db.execSQL("CREATE TABLE IF NOT EXISTS goals (id TEXT NOT NULL PRIMARY KEY, ledgerId TEXT NOT NULL, accountId TEXT NOT NULL, name TEXT NOT NULL, targetMinor INTEGER NOT NULL, reservedMinor INTEGER NOT NULL, createdAtUtc INTEGER NOT NULL, updatedAtUtc INTEGER NOT NULL, revisionVector TEXT NOT NULL, deleted INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_goals_ledgerId ON goals(ledgerId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_goals_accountId ON goals(accountId)")
            }
        }

        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE accounts ADD COLUMN owner TEXT NOT NULL DEFAULT 'SHARED'")
                db.execSQL("ALTER TABLE categories ADD COLUMN owner TEXT NOT NULL DEFAULT 'SHARED'")
                db.execSQL("ALTER TABLE regular_incomes ADD COLUMN owner TEXT NOT NULL DEFAULT 'SHARED'")
                db.execSQL("ALTER TABLE regular_incomes ADD COLUMN frequency TEXT NOT NULL DEFAULT 'MONTHLY'")
                db.execSQL("ALTER TABLE regular_incomes ADD COLUMN intervalDays INTEGER NOT NULL DEFAULT 14")
                db.execSQL("ALTER TABLE regular_incomes ADD COLUMN totalPayments INTEGER")
                db.execSQL("ALTER TABLE regular_incomes ADD COLUMN firstDueDate TEXT")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN owner TEXT NOT NULL DEFAULT 'SHARED'")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN occurrenceKey TEXT")
                db.execSQL("UPDATE `transactions` SET occurrenceKey = occurrenceMonth WHERE regularIncomeId IS NOT NULL AND occurrenceMonth IS NOT NULL")
                db.execSQL("ALTER TABLE budgets ADD COLUMN owner TEXT NOT NULL DEFAULT 'SHARED'")
                db.execSQL("ALTER TABLE goals ADD COLUMN owner TEXT NOT NULL DEFAULT 'SHARED'")

                db.execSQL("DROP INDEX IF EXISTS index_transactions_ledgerId_regularIncomeId_occurrenceMonth")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_transactions_ledgerId_regularIncomeId_occurrenceKey ON `transactions`(ledgerId, regularIncomeId, occurrenceKey)")

                db.execSQL("DROP INDEX IF EXISTS index_budgets_ledgerId_categoryId_month")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_budgets_ledgerId_categoryId_month_owner ON budgets(ledgerId, categoryId, month, owner)")

                // Existing budgets keep their balances and become a shared family limit.
                // Add a second card to already configured ledgers without touching old balances.
                db.execSQL("""
                    INSERT INTO accounts (id, ledgerId, name, type, isSavings, archived,
                        createdAtUtc, updatedAtUtc, revisionVector, deleted, owner)
                    SELECT l.id || ':card:dasha', l.id, 'Карта Даши', 'CARD', 0, 0,
                        CAST(strftime('%s','now') AS INTEGER) * 1000,
                        CAST(strftime('%s','now') AS INTEGER) * 1000,
                        '{"migration":1}', 0, 'DASHA'
                    FROM ledgers l
                    WHERE NOT EXISTS (
                        SELECT 1 FROM accounts a
                        WHERE a.ledgerId = l.id AND a.owner = 'DASHA' AND a.type = 'CARD' AND a.deleted = 0
                    )
                """.trimIndent())
            }
        }

        fun create(context: Context): CoinDatabase = Room.databaseBuilder(
            context,
            CoinDatabase::class.java,
            "coinkeeper.db"
        ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
    }
}
