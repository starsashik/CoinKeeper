package com.example.coinkeeper.worker
import android.content.Context
import androidx.work.*
import com.example.coinkeeper.CoinKeeperApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
class SubscriptionWorker(context: Context, params: WorkerParameters): CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val repo=(applicationContext as CoinKeeperApp).repository
        repo.processSubscriptions(); IncomeReminder.update(applicationContext,repo.state.first { it.loaded }); Result.success()
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.retry() }
    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("subscriptions", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<SubscriptionWorker>(6, TimeUnit.HOURS).build())
        }
    }
}
