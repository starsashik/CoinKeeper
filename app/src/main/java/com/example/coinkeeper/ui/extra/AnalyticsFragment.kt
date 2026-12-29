package com.example.coinkeeper.ui.extra

import android.content.Context
import android.graphics.*
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Spinner
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.example.coinkeeper.MainActivity
import com.example.coinkeeper.R
import com.example.coinkeeper.data.local.Owners
import com.example.coinkeeper.data.repository.FinanceState
import com.example.coinkeeper.databinding.FragmentExtraBinding
import com.example.coinkeeper.ui.*
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val palette = listOf(0xff607d8b, 0xff819c8c, 0xffb6a384, 0xff8a91b0, 0xffb0899d, 0xffa4a6a8, 0xffb57f74, 0xff789fa9).map { it.toInt() }

class AnalyticsFragment : Fragment(R.layout.fragment_extra) {
    private var month: YearMonth? = null
    private var ownerFilter: String = Owners.SHARED

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentExtraBinding.bind(view)
        val a = requireActivity() as MainActivity
        val ownerCodes = listOf(
            Owners.SHARED,
            Owners.DASHA,
            Owners.SASHA
        )

        fun render(s: FinanceState) {
            if (s.ledger == null) return
            val c = b.content
            c.removeAllViews()
            val now = YearMonth.from(s.today())
            val m = month ?: now
            b.title.text = "Аналитика"
            b.description.text = "Расходы и поступления · ${monthLabel(m)}"

            val filter = Spinner(a)
            filter.adapter = ArrayAdapter(
                a,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("Общие", "Даша", "Саша")
            )
            filter.setSelection(ownerCodes.indexOf(ownerFilter).coerceAtLeast(0))
            filter.setOnItemSelectedListener(object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val next = ownerCodes.getOrElse(position) { Owners.SHARED }
                    if (next != ownerFilter) { ownerFilter = next; render(s) }
                }
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            })
            c.addView(filter, -1, a.dp(48))
            c.action("‹ Предыдущий месяц") { month = m.minusMonths(1); render(s) }
            c.action("Следующий месяц ›") { month = m.plusMonths(1); render(s) }.isEnabled = m < now
            val total = s.summary(m, ownerFilter)
            c.card("${s.money(total.expense)} расходов", "Доходы: ${s.money(total.income)}\nРазница: ${s.money(total.income - total.expense)}")
            val filteredEntries = s.entries.filter { !it.stamp.deleted && it.status == "POSTED" && ownerMatches(it.owner, ownerFilter) }
            val groups = filteredEntries.filter { it.type == "EXPENSE" && it.date.startsWith(m.toString()) }
                .groupBy { it.categoryId }
                .map { (id, rows) -> s.categoryName(id) to rows.sumOf { it.amountMinor } }
                .sortedByDescending { it.second }
            val grouped = if (groups.size > 8) groups.take(7) + ("Остальные" to groups.drop(7).sumOf { it.second }) else groups
            c.label("Расходы по категориям", true)
            if (grouped.isEmpty()) c.card("Нет расходов", "Диаграмма появится после добавления операций") else {
                val chart = DonutView(a, grouped.map { it.second }, s.money(total.expense))
                c.addView(chart, -1, a.dp(210))
                chart.contentDescription = "Диаграмма расходов: " + grouped.joinToString { "${it.first}: ${s.money(it.second)}" }
                grouped.forEachIndexed { index, g -> c.label("●  ${g.first} — ${s.money(g.second)} · ${(g.second.toDouble() / total.expense * 100).toInt()}% ").setTextColor(palette[index % palette.size]) }
            }
            c.label("Доходы и расходы · 6 месяцев", true)
            val months = (5 downTo 0).map { m.minusMonths(it.toLong()) }
            val stats = months.map { s.summary(it, ownerFilter) }
            val bars = BarsView(a, months.map { it.format(DateTimeFormatter.ofPattern("LLL", ru)) }, stats.map { it.income }, stats.map { it.expense })
            c.addView(bars, -1, a.dp(205))
            bars.contentDescription = "Доходы и расходы за шесть месяцев"
            c.label("Доходы — зелёные · расходы — синие")
            months.zip(stats).forEach { (period, sum) -> c.card(monthLabel(period), "Доходы ${s.money(sum.income)} · расходы ${s.money(sum.expense)}") }
        }
        observeFinance(::render)
    }
}

private class DonutView(context: Context, private val values: List<Long>, private val total: String) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(cx, cy) * .76f
        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        var angle = -90f
        val sum = values.sum().toDouble()
        if (sum <= 0) return
        p.style = Paint.Style.STROKE
        p.strokeWidth = context.dp(20).toFloat()
        p.strokeCap = Paint.Cap.BUTT
        values.forEachIndexed { i, v ->
            val sweep = (360 * v / sum).toFloat()
            p.color = palette[i % palette.size]
            canvas.drawArc(rect, angle, sweep, false, p)
            angle += sweep
        }
        p.style = Paint.Style.FILL
        p.color = ContextCompat.getColor(context, R.color.ck_text)
        p.textAlign = Paint.Align.CENTER
        p.textSize = context.dp(18).toFloat()
        if (p.measureText(total) > radius * 1.6f) p.textSize *= radius * 1.6f / p.measureText(total)
        canvas.drawText(total, cx, cy + context.dp(3), p)
        p.textSize = context.dp(11).toFloat()
        p.color = ContextCompat.getColor(context, R.color.ck_secondary)
        canvas.drawText("Всего расходов", cx, cy + context.dp(20), p)
    }
}

private class BarsView(context: Context, private val labels: List<String>, private val income: List<Long>, private val expense: List<Long>) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val base = height - context.dp(26).toFloat()
        val max = (income + expense).maxOrNull()?.coerceAtLeast(1L)?.toDouble() ?: 1.0
        val step = width.toFloat() / labels.size
        p.color = ContextCompat.getColor(context, R.color.ck_line)
        canvas.drawLine(0f, base, width.toFloat(), base, p)
        labels.forEachIndexed { i, label ->
            val x = i * step + step * .5f
            val w = step * .25f
            val h = base - context.dp(12)
            p.color = 0xff819c8c.toInt()
            canvas.drawRoundRect(x - w - 2, base - (income[i] / max * h).toFloat(), x - 2, base, 4f, 4f, p)
            p.color = 0xff607d8b.toInt()
            canvas.drawRoundRect(x + 2, base - (expense[i] / max * h).toFloat(), x + w + 2, base, 4f, 4f, p)
            p.color = ContextCompat.getColor(context, R.color.ck_secondary)
            p.textAlign = Paint.Align.CENTER
            p.textSize = context.dp(11).toFloat()
            canvas.drawText(label, x, base + context.dp(18), p)
        }
    }
}
