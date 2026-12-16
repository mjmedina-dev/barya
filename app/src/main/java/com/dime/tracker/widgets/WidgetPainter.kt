package com.dime.tracker.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.dime.tracker.R
import com.dime.tracker.model.AppFontChoice
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Category
import com.dime.tracker.model.CategoryBreakdownItem
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.Transaction
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One bar of the Insights widget's chart: a day. */
class WidgetBar(val label: String, val value: Double, val isToday: Boolean, val isFuture: Boolean)

/**
 * Draws a widget's content in the app's own look: its font, dual-tone amounts, Insights bars and category
 * tiles. Widgets can't use an app's fonts in ordinary text views, so the content is a picture the size of the widget,
 * over the card's background; buttons get an invisible view on top (see widget_content.xml).
 *
 * All sizes are in dp.
 */
class WidgetPainter(
    private val context: Context,
    private val settings: AppSettings,
    private val palette: WidgetPalette,
    private val width: Float,
    private val height: Float,
    /** Below 1 the picture is drawn coarser, to fit in the memory a widget may use. */
    detail: Float = 1f
) {
    private val density = context.resources.displayMetrics.density * detail
    private val fontScale = context.resources.configuration.fontScale.coerceIn(0.9f, 1.15f)
    private val bitmap = run {
        val w = max(1, (width * density).roundToInt())
        val h = max(1, (height * density).roundToInt())
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    }
    private val canvas = Canvas(bitmap).also {
        it.scale(density, density)
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val size = widgetSizeFor(width, height)
    private val hidden = settings.hideWidgetAmounts

    private val medium = typeface(500, R.font.allo_medium, R.font.atkinson_medium)
    private val semiBold = typeface(600, R.font.allo_semibold, R.font.atkinson_semibold)

    private fun typeface(weight: Int, rounded: Int, atkinson: Int): Typeface {
        val res = when (settings.appFont) {
            AppFontChoice.ROUNDED -> rounded
            AppFontChoice.ATKINSON -> atkinson
            AppFontChoice.SYSTEM -> null
        }
        return res?.let { runCatching { ResourcesCompat.getFont(context, it) }.getOrNull() }
            ?: if (weight >= 600) Typeface.DEFAULT_BOLD else Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    // ----------------------------------------------------------------- today

    /** What was spent today and Log Expense; on a wide widget, also what it was spent on. */
    fun today(spent: Double, bought: List<Transaction>, categoriesById: Map<Long, Category>): Bitmap {
        val title = context.getString(R.string.widget_spent_today)
        if (size == WidgetSize.TINY) {
            val d = min(44f, height - 14f)
            val room = width - PAD * 2 - d - 8f
            text(title, PAD, height / 2 - 13f, 13f, semiBold, palette.subtitle, room)
            amount(spent, PAD, height / 2 + 9f, 24f, room)
            val cx = width - (height - d) / 2 - d / 2
            paint.color = palette.button
            canvas.drawCircle(cx, height / 2, d / 2, paint)
            stroke(palette.onButton, 2.4f)
            canvas.drawLine(cx - 7f, height / 2, cx + 7f, height / 2, paint)
            canvas.drawLine(cx, height / 2 - 7f, cx, height / 2 + 7f, paint)
            return bitmap
        }
        val wide = size == WidgetSize.WIDE
        val column = if (wide) (width - PAD * 2 - GAP) / 2 else width - PAD * 2
        text(title, PAD, PAD + 9f, 15f, semiBold, palette.subtitle, column)
        val buttonTop = height - PAD - BUTTON
        amount(spent, PAD, (PAD + 18f + buttonTop) / 2, 36f, column)
        paint.color = palette.button
        canvas.drawRoundRect(RectF(PAD, buttonTop, PAD + column, buttonTop + BUTTON), BUTTON / 2, BUTTON / 2, paint)
        text(
            context.getString(R.string.widget_log_expense), PAD + column / 2, buttonTop + BUTTON / 2, 15f, semiBold,
            palette.onButton, column - 16f, Paint.Align.CENTER
        )
        if (!wide) return bitmap

        val left = PAD + column + GAP
        if (bought.isEmpty()) {
            text(
                context.getString(R.string.widget_nothing_spent), left + column / 2, height / 2, 14f, medium, palette.subtitle,
                column, Paint.Align.CENTER
            )
            return bitmap
        }
        val room = height - PAD * 2
        val rows = max(1, ((room + ROW_GAP) / (BUTTON + ROW_GAP)).toInt())
        // Pills like the button's, the first level with the title and the last with the button.
        val pill = min(BUTTON + 4f, (room - ROW_GAP * (rows - 1)) / rows)
        val pitch = if (rows > 1) (room - pill) / (rows - 1) else 0f
        val right = left + column
        fun row(i: Int): Float {
            val top = PAD + pitch * i
            paint.color = ColorUtils.setAlphaComponent(palette.text, 0x1F)
            canvas.drawRoundRect(RectF(left, top, right, top + pill), pill / 2, pill / 2, paint)
            return top + pill / 2
        }
        // When they don't all fit, the last row says how many more there are.
        val shown = if (bought.size > rows) bought.take(rows - 1) else bought
        shown.forEachIndexed { i, tx ->
            val category = categoriesById[tx.categoryId]
            val y = row(i)
            emoji(category?.emoji ?: "•", left + 20f, y, 16f)
            val amount = if (hidden) HIDDEN else DimeAnalytics.formatCurrency(tx.amount, settings.currency)
            val used = text(amount, right - 13f, y, 13f, semiBold, palette.text, column * 0.5f, Paint.Align.RIGHT)
            text(tx.note.ifBlank { category?.name ?: "" }, left + 35f, y, 13f, medium, palette.text, column - 48f - used - 6f)
        }
        if (bought.size > shown.size) text(
            context.getString(R.string.widget_more, bought.size - shown.size),
            left + column / 2, row(rows - 1), 13f, medium, palette.subtitle, column - 26f, Paint.Align.CENTER
        )
        return bitmap
    }

    // -------------------------------------------------------------- insights

    /** The Insights screen's Spent card for a [page] of [pages]: bars for a week or month, categories for a day. */
    fun insights(
        title: String, page: Int, pages: Int, spent: Double, average: Double,
        bars: List<WidgetBar>, categories: List<CategoryBreakdownItem>
    ): Bitmap {
        val tiny = size == WidgetSize.TINY
        val room = width - PAD * 2
        val titleY = if (tiny) height / 2 - 13f else PAD + 9f
        repeat(pages) { i ->
            paint.color = if (i == page) palette.text else ColorUtils.setAlphaComponent(palette.text, 0x40)
            canvas.drawCircle(width - PAD - DOT_RADIUS - (pages - 1 - i) * DOT_GAP, titleY, DOT_RADIUS, paint)
        }
        text(title, PAD, titleY, if (tiny) 13f else 15f, semiBold, palette.subtitle, room - pages * DOT_GAP - 4f)
        if (tiny) {
            amount(spent, PAD, height / 2 + 9f, 24f, room)
            return bitmap
        }
        amount(spent, PAD, PAD + 39f, 32f, room)
        val area = RectF(PAD, PAD + 66f, width - PAD, height - PAD)
        if (bars.isNotEmpty()) chart(area, bars, average) else shares(area, categories)
        if (spent <= 0.0) {
            val y = if (bars.isEmpty()) area.centerY() else area.top + (area.height() - LABELS) / 2
            text(
                context.getString(R.string.widget_nothing_spent), area.centerX(), y, 14f, medium, palette.subtitle, room,
                Paint.Align.CENTER
            )
        }
        return bitmap
    }

    /** `InsightsBarChart`: rounded bars on faint tracks, today's brightest, with the day's average dashed across. */
    private fun chart(area: RectF, bars: List<WidgetBar>, average: Double) {
        val n = bars.size
        val many = n > 8
        val spacing = if (!many) 8f else if (area.width() > 200f) 3f else 1.5f
        val bar = (area.width() - spacing * (n - 1)) / n
        val full = max(8f, area.height() - LABELS)
        val bottom = area.top + full
        val radius = min(bar / 2, if (many) 3f else 9f)
        val top = max(bars.maxOf { it.value }, average).let { if (it > 0) it * 1.12 else 1.0 }
        val withData = bars.count { it.value > 0 }
        if (average > 0 && withData > 1 && withData >= bars.count { !it.isFuture } * 0.25) {
            val y = bottom - full * (average / top).toFloat()
            stroke(palette.subtitle, 1f)
            paint.pathEffect = DashPathEffect(floatArrayOf(3f, 3f), 0f)
            canvas.drawLine(area.left, y, area.right, y, paint)
            paint.pathEffect = null
            paint.style = Paint.Style.FILL
        }
        bars.forEachIndexed { i, b ->
            val x = area.left + i * (bar + spacing)
            paint.color = ColorUtils.setAlphaComponent(palette.text, if (b.isFuture) 0x0A else 0x14)
            canvas.drawRoundRect(RectF(x, area.top, x + bar, bottom), radius, radius, paint)
            if (b.value > 0) {
                val h = max(min(full, 5f), full * (b.value / top).toFloat())
                val r = min(radius, h / 2)
                paint.color = if (b.isToday) palette.bar else ColorUtils.setAlphaComponent(palette.bar, 0xB3)
                canvas.drawRoundRect(RectF(x, bottom - h, x + bar, bottom), r, r, paint)
            }
            if (b.label.isNotEmpty()) {
                text(
                    b.label, x + bar / 2, area.bottom - 6f, 12f, if (b.isToday) semiBold else medium,
                    if (b.isToday) palette.text else palette.subtitle, 40f, Paint.Align.CENTER
                )
            }
        }
    }

    /** The Top Categories card: every category's share in one bar, then the biggest by name. */
    private fun shares(area: RectF, categories: List<CategoryBreakdownItem>) {
        if (categories.isEmpty()) return
        val bar = RectF(area.left, area.top, area.right, area.top + 12f)
        val shown = categories.filter { it.percentage >= 1f }.ifEmpty { categories }
        val total = shown.sumOf { it.percentage.toDouble() }.coerceAtLeast(0.0001)
        val spread = bar.width() - 2f * (shown.size - 1)
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(bar, 6f, 6f, Path.Direction.CW) })
        var x = bar.left
        shown.forEach {
            val w = max(5f, spread * (it.percentage / total).toFloat())
            paint.color = it.category.colorHex.toInt()
            canvas.drawRect(x, bar.top, x + w, bar.bottom, paint)
            x += w + 2f
        }
        canvas.restore()

        val top = bar.bottom + 6f
        val rows = max(1, ((area.bottom - top) / 25f).toInt())
        val pitch = min(34f, (area.bottom - top) / rows)
        categories.take(rows).forEachIndexed { i, item ->
            val y = top + pitch * (i + 0.5f)
            emoji(item.category.emoji, area.left + 9f, y, 15f)
            val amount = if (hidden) "${item.percentage.roundToInt()}%"
            else DimeAnalytics.formatCurrency(item.totalAmount, settings.currency)
            val used = text(amount, area.right, y, 14f, semiBold, palette.text, area.width() * 0.55f, Paint.Align.RIGHT)
            text(item.category.name, area.left + 25f, y, 14f, medium, palette.text, area.width() - 25f - used - 6f)
        }
    }

    // ---------------------------------------------------------------- pieces

    private fun emoji(emoji: String, x: Float, y: Float, sp: Float) =
        text(emoji, x, y, sp, Typeface.DEFAULT, palette.text, 40f, Paint.Align.CENTER)

    /** `DimeDualAmountText`: the symbol dimmed, the digits bright; smaller when it would not fit [room]. */
    private fun amount(amount: Double, x: Float, y: Float, sp: Float, room: Float) {
        val parts = DimeAnalytics.splitCurrency(amount, settings.currency)
        val digits = if (hidden) HIDDEN else parts.digits
        val p = textPaint(sp, semiBold)
        val wanted = p.measureText(parts.prefix + digits)
        if (wanted > room) p.textSize *= room / wanted
        val baseline = y - (p.ascent() + p.descent()) / 2
        p.color = palette.subtitle
        canvas.drawText(parts.prefix, x, baseline, p)
        p.color = palette.text
        canvas.drawText(digits, x + p.measureText(parts.prefix), baseline, p)
    }

    /** One line centred on [y], cut short with an ellipsis after [room]. Returns its width. */
    private fun text(
        text: String, x: Float, y: Float, sp: Float, face: Typeface, color: Int, room: Float,
        align: Paint.Align = Paint.Align.LEFT
    ): Float {
        val p = textPaint(sp, face)
        p.color = color
        val line = TextUtils.ellipsize(text, p, max(0f, room), TextUtils.TruncateAt.END).toString()
        val w = p.measureText(line)
        val start = when (align) {
            Paint.Align.LEFT -> x
            Paint.Align.CENTER -> x - w / 2
            Paint.Align.RIGHT -> x - w
        }
        // A label wider than its bar stays inside the widget's edges.
        val inside = start.coerceAtMost(width - PAD / 2 - w).coerceAtLeast(PAD / 2)
        canvas.drawText(line, inside, y - (p.ascent() + p.descent()) / 2, p)
        return w
    }

    private fun textPaint(sp: Float, face: Typeface) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = face
        textSize = sp * fontScale
    }

    private fun stroke(color: Int, width: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = width
        paint.color = color
    }

    private companion object {
        const val DOT_RADIUS = 3f
        /** Also the side margins of the button views in widget_content.xml. */
        const val PAD = 16f
        const val GAP = 16f
        const val BUTTON = 40f
        const val ROW_GAP = 6f
        const val LABELS = 18f
        const val DOT_GAP = 10f
        const val HIDDEN = "••••"
    }
}
