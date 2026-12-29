package com.example.coinkeeper.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.coinkeeper.MainActivity
import com.example.coinkeeper.R
import com.example.coinkeeper.data.repository.FinanceState
import com.example.coinkeeper.domain.money.Money
import java.time.YearMonth

object IncomeReminder {
    private const val CHANNEL = "regular_income"
    private const val ID = 301
    fun update(context: Context, state: FinanceState) {
        if(state.ledger==null) return
        val today=state.today(); val month=YearMonth.from(today)
        val pending=state.regular.count { r -> r.kind=="INCOME" && !r.archived && r.startMonth<=month.toString() && Money.dueDate(month,r.dayOfMonth)<=today && state.entries.none { it.regularIncomeId==r.id && it.occurrenceMonth==month.toString() } }
        val manager=context.getSystemService(NotificationManager::class.java) ?: return
        if(pending==0) { manager.cancel(ID); return }
        val prefs=context.getSharedPreferences("income_reminders",Context.MODE_PRIVATE)
        if(!prefs.getBoolean("enabled",false) || (Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) || !manager.areNotificationsEnabled()) return
        if(prefs.getString("lastDay",null)==today.toString()) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"Регулярные доходы",NotificationManager.IMPORTANCE_DEFAULT))
        val intent=PendingIntent.getActivity(context,0,Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val note=NotificationCompat.Builder(context,CHANNEL).setSmallIcon(R.drawable.ic_wallet).setContentTitle("CoinKeeper: ожидается доход").setContentText("Проверь регулярные поступления в приложении.").setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(intent).setAutoCancel(true).setOnlyAlertOnce(true).build()
        try { manager.notify(ID,note); prefs.edit().putString("lastDay",today.toString()).apply() } catch (_: SecurityException) { /* permission may have been revoked */ }
    }
}
