package com.example.coinkeeper.ui.extra

import android.text.InputType
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.coinkeeper.MainActivity
import com.example.coinkeeper.data.sync.LanSync
import com.example.coinkeeper.databinding.DialogExtraBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class SyncDialogs(private val activity: MainActivity) {
    private val store get() = activity.finance.repository.sync
    fun open() {
        MaterialAlertDialogBuilder(activity).setTitle("Локальная синхронизация · beta")
            .setMessage("Подключи оба телефона к одной Wi-Fi сети или точке доступа. Открой обмен на обоих устройствах. Данные не отправляются в облако. Для первого подключения второй телефон должен содержать только стартовые счета/категории и, при необходимости, начальные остатки без обычных операций, шаблонов, лимитов и целей. Профиль Саша/Даша остаётся локальным на каждом телефоне.")
            .setNegativeButton("Закрыть",null).setNeutralButton("Подключиться") { _,_-> join() }.setPositiveButton("Создать сеанс") { _,_-> host() }.show()
    }
    private fun host() {
        val ips=LanSync.addresses(); if(ips.isEmpty()) { Toast.makeText(activity,"Локальный IPv4 не найден. Проверь Wi-Fi/точку доступа.",Toast.LENGTH_LONG).show(); return }
        val session=LanSync(store); val key=LanSync.newKey(); val b=DialogExtraBinding.inflate(activity.layoutInflater)
        b.fields.label("Введи на втором телефоне один из этих адресов:")
        b.fields.label(ips.joinToString("\n"),true).setTextIsSelectable(true)
        b.fields.label("Одноразовый ключ (не отправляй посторонним):")
        b.fields.label(key,true).setTextIsSelectable(true)
        val status=b.fields.label("Ожидание подключения. Сеанс открыт до 2 минут.")
        val dialog=MaterialAlertDialogBuilder(activity).setTitle("Поделиться бюджетом").setView(b.root).setNegativeButton("Закрыть",null).create()
        var job:Job?=null
        dialog.setOnDismissListener { session.close(); job?.cancel() }
        dialog.show()
        job=activity.lifecycleScope.launch { try { status.text=session.host(key) } catch(e:CancellationException) { throw e } catch(e:Exception) { status.text="Обмен не завершён: ${e.localizedMessage ?: "проверь соединение и код"}" } finally { session.close() } }
    }
    private fun join() {
        val b=DialogExtraBinding.inflate(activity.layoutInflater)
        b.fields.label("IP первого телефона")
        val ip=EditText(activity).apply { setSingleLine(true); inputType=InputType.TYPE_CLASS_TEXT; hint="192.168.1.10" }; b.fields.addView(ip,-1,-2)
        b.fields.label("Одноразовый ключ")
        val key=EditText(activity).apply { setSingleLine(true); inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; hint="Код с первого телефона" }; b.fields.addView(key,-1,-2)
        val adopt=CheckBox(activity).apply { text="Первое подключение: заменить стартовый бюджет этого телефона данными первого телефона" }; b.fields.addView(adopt)
        val status=b.fields.label("Обычные операции, шаблоны, лимиты и цели не будут удаляться автоматически.")
        val dialog=MaterialAlertDialogBuilder(activity).setTitle("Подключиться к бюджету").setView(b.root).setNegativeButton("Закрыть",null).setPositiveButton("Обмен",null).create()
        var session:LanSync?=null; var job:Job?=null
        dialog.setOnDismissListener { session?.close(); job?.cancel() }
        dialog.setOnShowListener {
            val button=dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            button.setOnClickListener {
                val address=ip.text.toString(); val code=key.text.toString(); val allowed=adopt.isChecked
                val active=LanSync(store); session=active; button.isEnabled=false; status.text="Подключение…"
                job=activity.lifecycleScope.launch {
                    try { status.text=active.join(address,code,allowed) }
                    catch(e:CancellationException) { throw e }
                    catch(e:Exception) { status.text="Обмен не завершён: ${e.localizedMessage ?: "проверь соединение и код"}"; button.isEnabled=true }
                    finally { active.close() }
                }
            }
        }; dialog.show()
    }
}
