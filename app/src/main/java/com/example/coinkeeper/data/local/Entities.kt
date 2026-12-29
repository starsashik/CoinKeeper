package com.example.coinkeeper.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

data class Stamp(
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
    val revisionVector: String,
    val deleted: Boolean = false
)

object Owners {
    const val SHARED = "SHARED"
    const val SASHA = "SASHA"
    const val DASHA = "DASHA"

    val values = listOf(SHARED, SASHA, DASHA)
    val labels = listOf("Общие", "Саша", "Даша")

    fun label(value: String): String = when (value) {
        SASHA -> "Саша"
        DASHA -> "Даша"
        else -> "Общие"
    }

    fun valid(value: String): Boolean = value in values
}

@Entity(tableName = "ledgers")
data class Ledger(
    @PrimaryKey val id: String,
    val name: String,
    val currencyCode: String,
    val timeZone: String,
    @androidx.room.Embedded val stamp: Stamp
)

@Entity(tableName = "device_state")
data class DeviceState(@PrimaryKey val id: Int = 1, val deviceId: String, val counter: Long)

@Entity(
    tableName = "accounts",
    indices = [Index("ledgerId")],
    foreignKeys = [ForeignKey(entity = Ledger::class, parentColumns = ["id"], childColumns = ["ledgerId"])]
)
data class Account(
    @PrimaryKey val id: String,
    val ledgerId: String,
    val name: String,
    val type: String,
    val isSavings: Boolean,
    val archived: Boolean = false,
    @androidx.room.Embedded val stamp: Stamp,
    @ColumnInfo(defaultValue = "'SHARED'") val owner: String = Owners.SHARED
)

@Entity(
    tableName = "categories",
    indices = [Index("ledgerId")],
    foreignKeys = [ForeignKey(entity = Ledger::class, parentColumns = ["id"], childColumns = ["ledgerId"])]
)
data class Category(
    @PrimaryKey val id: String,
    val ledgerId: String,
    val name: String,
    val kind: String,
    val archived: Boolean = false,
    @androidx.room.Embedded val stamp: Stamp,
    @ColumnInfo(defaultValue = "'SHARED'") val owner: String = Owners.SHARED
)

@Entity(
    tableName = "regular_incomes",
    indices = [Index("ledgerId"), Index("accountId"), Index("categoryId")],
    foreignKeys = [
        ForeignKey(entity = Ledger::class, parentColumns = ["id"], childColumns = ["ledgerId"]),
        ForeignKey(entity = Account::class, parentColumns = ["id"], childColumns = ["accountId"]),
        ForeignKey(entity = Category::class, parentColumns = ["id"], childColumns = ["categoryId"])
    ]
)
data class RegularIncome(
    @PrimaryKey val id: String,
    val ledgerId: String,
    val name: String,
    val amountMinor: Long,
    val dayOfMonth: Int,
    val startMonth: String,
    val accountId: String,
    val categoryId: String,
    val archived: Boolean = false,
    @androidx.room.Embedded val stamp: Stamp,
    @ColumnInfo(defaultValue = "'INCOME'") val kind: String = "INCOME",
    @ColumnInfo(defaultValue = "'SHARED'") val owner: String = Owners.SHARED,
    @ColumnInfo(defaultValue = "'MONTHLY'") val frequency: String = "MONTHLY",
    @ColumnInfo(defaultValue = "14") val intervalDays: Int = 14,
    val totalPayments: Int? = null,
    val firstDueDate: String? = null
)

@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["ledgerId", "date"]),
        Index("fromAccountId"),
        Index("toAccountId"),
        Index("categoryId"),
        Index("regularIncomeId"),
        Index(value = ["ledgerId", "regularIncomeId", "occurrenceKey"], unique = true)
    ],
    foreignKeys = [
        ForeignKey(entity = Ledger::class, parentColumns = ["id"], childColumns = ["ledgerId"]),
        ForeignKey(entity = Account::class, parentColumns = ["id"], childColumns = ["fromAccountId"]),
        ForeignKey(entity = Account::class, parentColumns = ["id"], childColumns = ["toAccountId"]),
        ForeignKey(entity = Category::class, parentColumns = ["id"], childColumns = ["categoryId"]),
        ForeignKey(entity = RegularIncome::class, parentColumns = ["id"], childColumns = ["regularIncomeId"])
    ]
)
data class Entry(
    @PrimaryKey val id: String,
    val ledgerId: String,
    val type: String,
    val amountMinor: Long,
    val date: String,
    val fromAccountId: String? = null,
    val toAccountId: String? = null,
    val categoryId: String? = null,
    val note: String = "",
    val regularIncomeId: String? = null,
    val occurrenceMonth: String? = null,
    val status: String = "POSTED",
    @androidx.room.Embedded val stamp: Stamp,
    @ColumnInfo(defaultValue = "'SHARED'") val owner: String = Owners.SHARED,
    val occurrenceKey: String? = null
)

@Entity(
    tableName = "budgets",
    indices = [
        Index("ledgerId"),
        Index("categoryId"),
        Index(value = ["ledgerId", "categoryId", "month", "owner"], unique = true)
    ]
)
data class Budget(
    @PrimaryKey val id: String,
    val ledgerId: String,
    val categoryId: String,
    val month: String,
    val amountMinor: Long,
    @androidx.room.Embedded val stamp: Stamp,
    @ColumnInfo(defaultValue = "'SHARED'") val owner: String = Owners.SHARED
)

@Entity(tableName = "goals", indices = [Index("ledgerId"), Index("accountId")])
data class Goal(
    @PrimaryKey val id: String,
    val ledgerId: String,
    val accountId: String,
    val name: String,
    val targetMinor: Long,
    val reservedMinor: Long,
    @androidx.room.Embedded val stamp: Stamp,
    @ColumnInfo(defaultValue = "'SHARED'") val owner: String = Owners.SHARED
)
