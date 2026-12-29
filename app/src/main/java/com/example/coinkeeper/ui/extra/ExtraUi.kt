package com.example.coinkeeper.ui.extra

import android.content.Context
import android.content.res.ColorStateList
import android.text.InputType
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.coinkeeper.MainActivity
import com.example.coinkeeper.R
import com.example.coinkeeper.ui.perform
import com.example.coinkeeper.databinding.DialogExtraBinding
import com.example.coinkeeper.databinding.ItemExtraBinding
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density + .5f).toInt()
fun LinearLayout.label(text: String, heading: Boolean = false): TextView = TextView(context).also {
    it.text = text; it.textSize = if (heading) 19f else 14f
    it.setTextColor(ContextCompat.getColor(context, if (heading) R.color.ck_text else R.color.ck_secondary))
    if (heading) it.setTypeface(null, android.graphics.Typeface.BOLD)
    it.setPadding(0, context.dp(if (heading) 14 else 6), 0, context.dp(6))
    addView(it)
}
fun LinearLayout.action(text: String, click: () -> Unit): MaterialButton = MaterialButton(context).also {
    it.text = text; it.isAllCaps = false
    it.layoutParams = LinearLayout.LayoutParams(-1, -2)
    it.setOnClickListener { click() }; addView(it)
}
fun LinearLayout.card(title: String, details: String, percent: Int? = null, danger: Boolean = false, click: (() -> Unit)? = null): ItemExtraBinding {
    val b = ItemExtraBinding.inflate(android.view.LayoutInflater.from(context), this, false)
    b.title.text = title; b.details.text = details
    b.progress.isVisible = percent != null
    b.progress.progress = (percent ?: 0).coerceIn(0, 100)
    b.progress.progressTintList = ColorStateList.valueOf(ContextCompat.getColor(context, if (danger) R.color.ck_expense else R.color.ck_accent))
    if (click != null) b.root.setOnClickListener { click() }
    addView(b.root); return b
}
class ExtraForm(private val activity: MainActivity) {
    private val binding = DialogExtraBinding.inflate(activity.layoutInflater)
    private val fields = binding.fields
    fun text(label: String, value: String = "", numeric: Boolean = false): EditText {
        fields.label(label)
        return EditText(activity).also { it.setText(value); it.setSingleLine(true); it.inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; fields.addView(it, -1, -2) }
    }
    fun choice(label: String, values: List<String>, index: Int = 0): Spinner {
        fields.label(label)
        return Spinner(activity).also { it.adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, values); if (values.isNotEmpty()) it.setSelection(index.coerceIn(0, values.lastIndex)); fields.addView(it, -1, activity.dp(48)) }
    }
    fun check(label: String, value: Boolean): CheckBox = CheckBox(activity).also { it.text = label; it.isChecked = value; fields.addView(it) }
    fun note(text: String) { fields.label(text) }
    fun show(title: String, save: suspend () -> Unit) {
        val error = fields.label(""); error.setTextColor(ContextCompat.getColor(activity, R.color.ck_expense))
        val d = MaterialAlertDialogBuilder(activity).setTitle(title).setView(binding.root).setNegativeButton("Отмена", null).setPositiveButton("Сохранить", null).create()
        d.setOnShowListener {
            val button = d.getButton(AlertDialog.BUTTON_POSITIVE)
            button.setOnClickListener {
                button.isEnabled = false; error.text = ""
                activity.lifecycleScope.launch { try { save(); d.dismiss() } catch (e: CancellationException) { throw e } catch (e: Exception) { error.text = e.localizedMessage ?: "Не удалось сохранить" } finally { button.isEnabled = true } }
            }
        }; d.show()
    }
}
fun MainActivity.editOrDelete(title: String, edit: () -> Unit, delete: suspend () -> Unit) {
    MaterialAlertDialogBuilder(this).setTitle(title).setItems(arrayOf("Редактировать", "Удалить")) { _, i ->
        if (i == 0) edit() else MaterialAlertDialogBuilder(this).setTitle("Удалить?").setMessage("Действие изменит учёт в приложении.").setNegativeButton("Отмена", null).setPositiveButton("Удалить") { _, _ -> perform(delete) }.show()
    }.show()
}
