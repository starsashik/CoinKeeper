package com.example.coinkeeper
import android.app.Application
import com.example.coinkeeper.data.local.CoinDatabase
import com.example.coinkeeper.data.repository.FinanceRepository
class CoinKeeperApp : Application() {
    override fun onCreate() { super.onCreate(); com.example.coinkeeper.worker.SubscriptionWorker.schedule(this) }
    val repository by lazy { FinanceRepository(CoinDatabase.create(this)) }
}
