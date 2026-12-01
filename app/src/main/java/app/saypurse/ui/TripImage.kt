package app.saypurse.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import app.saypurse.core.ME
import app.saypurse.data.TripView

/**
 * Draws a Trip's split as one tall PNG for the group chat: the total, a Paid / Share / Balance table,
 * who pays whom, and every expense with who it was split between. "You" becomes the Owner's name.
 */
object TripImage {
    private const val W = 1080
    private const val P = 72f
    private const val MAX_ROWS = 80
    private val ink = Color.rgb(18, 20, 22)
    private val muted = Color.rgb(91, 99, 108)
    private val line = Color.rgb(226, 229, 232)
    private val head = Color.rgb(11, 12, 14)
    private val teal = Color.rgb(51, 209, 184)
    private val tealText = Color.rgb(11, 127, 111)
    private val tealSoft = Color.rgb(217, 244, 239)
    private val soft = Color.rgb(244, 245, 246)
    private val green = Color.rgb(19, 122, 62)
    private val red = Color.rgb(192, 57, 43)

    private fun paint(size: Float, color: Int = ink, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT, spacing: Float = 0f) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
            textAlign = align
            letterSpacing = spacing
        }

    private fun fit(text: String, p: TextPaint, width: Float) = TextUtils.ellipsize(text, p, width, TextUtils.TruncateAt.END).toString()

    fun render(v: TripView, ownerName: String): Bitmap {
        val me = ownerName.ifBlank { "Me" }
        fun nm(n: String) = if (n == ME) me else n
        val all = v.expenses.sortedWith(compareBy({ it.date }, { it.id }))
        // A very long trip would make a picture too tall to hold in memory; the newest expenses are left off.
        val xs = all.take(MAX_ROWS)
        val more = all.size - xs.size
        val rows = v.balances
        val settle = v.settle

        val height = 300 + 190 + 100 + rows.size * 78 + 130 + maxOf(1, settle.size) * 74 + 130 + xs.size * 96 + 200 + if (more > 0) 70 else 0
        val bmp = Bitmap.createBitmap(W, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val rule = Paint().apply { color = line; strokeWidth = 2f }
        fun label(text: String, y: Float) = c.drawText(text, P, y, paint(24f, muted, bold = true, spacing = 0.12f))

        // Header
        c.drawRect(0f, 0f, W.toFloat(), 300f, Paint().apply { color = head })
        c.drawText("SAYPURSE · TRIP SPLIT", P, 86f, paint(26f, teal, bold = true, spacing = 0.15f))
        c.drawText(fit(v.row.name, paint(76f, Color.rgb(236, 238, 240), bold = true), W - 2 * P), P, 180f, paint(76f, Color.rgb(236, 238, 240), bold = true))
        c.drawText("${tripDays(v)} · ${v.members.size} people · ${all.count { !it.payment }} expenses", P, 240f, paint(30f, Color.rgb(163, 170, 178)))

        // Total
        var y = 380f
        c.drawText("Total spent", P, y, paint(28f, muted))
        c.drawText(taka(v.total), P, y + 80, paint(72f, ink, bold = true))
        val pill = RectF(W - P - 300, y + 18, W - P, y + 82)
        c.drawRoundRect(pill, 32f, 32f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tealSoft })
        c.drawText("Split equally", pill.centerX(), y + 61, paint(28f, tealText, bold = true, align = Paint.Align.CENTER))

        // Who paid what
        y = 530f
        label("WHO PAID WHAT", y)
        y += 56
        val cols = floatArrayOf(P, 600f, 800f, W - P)
        c.drawText("Name", cols[0], y, paint(24f, muted))
        c.drawText("Paid", cols[1], y, paint(24f, muted, align = Paint.Align.RIGHT))
        c.drawText("Share", cols[2], y, paint(24f, muted, align = Paint.Align.RIGHT))
        c.drawText("Balance", cols[3], y, paint(24f, muted, align = Paint.Align.RIGHT))
        y += 24
        rows.forEach { r ->
            c.drawLine(P, y, W - P, y, rule)
            y += 52
            c.drawText(fit(nm(r.name), paint(32f, ink), 330f), cols[0], y, paint(32f, ink))
            c.drawText(taka(r.paid), cols[1], y, paint(30f, ink, align = Paint.Align.RIGHT))
            c.drawText(taka(r.share), cols[2], y, paint(30f, ink, align = Paint.Align.RIGHT))
            val bal = when {
                r.net > 0 -> "+" + taka(r.net)
                r.net < 0 -> "−" + taka(-r.net)
                else -> "Even"
            }
            c.drawText(bal, cols[3], y, paint(30f, if (r.net > 0) green else if (r.net < 0) red else muted, bold = true, align = Paint.Align.RIGHT))
            y += 26
        }

        // Settle up
        y += 60
        label("SETTLE UP", y)
        y += 20
        c.drawRoundRect(RectF(P - 20, y, W - P + 20, y + maxOf(1, settle.size) * 74 + 20), 24f, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = soft })
        y += 10
        if (settle.isEmpty()) {
            y += 52
            c.drawText("Everyone is even", P + 10, y, paint(32f, ink))
            y += 22
        }
        settle.forEach { t ->
            y += 52
            c.drawText(fit("${nm(t.from)}  →  ${nm(t.to)}", paint(32f, ink), 680f), P + 10, y, paint(32f, ink))
            c.drawText(taka(t.amount), W - P - 10, y, paint(32f, ink, bold = true, align = Paint.Align.RIGHT))
            y += 22
        }

        // Expenses
        y += 80
        label("EXPENSES", y)
        y += 20
        xs.forEach { x ->
            c.drawLine(P, y, W - P, y, rule)
            y += 48
            c.drawText(fit(x.note.ifBlank { if (x.payment) "Payment" else "Expense" }, paint(30f, ink), 700f), P, y, paint(30f, ink))
            c.drawText(taka(x.amount), W - P, y, paint(30f, ink, bold = true, align = Paint.Align.RIGHT))
            y += 36
            val forWho = if (x.split.size == v.members.size) "everyone" else x.split.joinToString(", ") { nm(it) }
            val sub = if (x.payment) "${dayLabel(x.date)} · ${nm(x.payer)} paid ${nm(x.split.first())} back"
            else "${dayLabel(x.date)} · ${nm(x.payer)} paid · ${eachText(x)} each for $forWho"
            c.drawText(fit(sub, paint(24f, muted), W - 2 * P), P, y, paint(24f, muted))
            y += 12
        }

        if (more > 0) {
            y += 50
            c.drawText("+ $more more expenses in Saypurse", P, y, paint(26f, muted))
        }

        // Footer
        y += 40
        c.drawLine(P, y, W - P, y, rule)
        y += 50
        c.drawText("Each expense is split equally between the people who shared it.", P, y, paint(24f, muted))
        c.drawText("Shares are rounded to whole Taka and still add up to the total.", P, y + 36, paint(24f, muted))
        c.drawText("Kept with Saypurse", W - P, y + 80, paint(24f, muted, align = Paint.Align.RIGHT))
        return bmp
    }
}
