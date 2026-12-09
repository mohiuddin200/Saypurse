package app.saypurse.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import app.saypurse.core.Direction
import app.saypurse.core.LedgerLine
import app.saypurse.core.describeBalance
import app.saypurse.core.words
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/**
 * Draws a Statement: one Person's Person Transactions with the Balance shown large,
 * as a PNG the Owner can send on WhatsApp or Messenger.
 */
object Statement {
    private const val W = 1080
    private const val PAD = 64f
    private val ink = Color.rgb(28, 27, 31)
    private val muted = Color.rgb(110, 108, 118)
    private val line = Color.rgb(226, 224, 232)
    private val owesYou = Color.rgb(232, 245, 236)
    private val youOwe = Color.rgb(253, 236, 234)
    private val settled = Color.rgb(238, 238, 242)
    private val green = Color.rgb(30, 120, 60)
    private val red = Color.rgb(180, 40, 40)

    private fun paint(size: Float, color: Int = ink, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun layout(text: String, p: TextPaint, width: Int, maxLines: Int = 2): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, p, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

    fun render(
        owner: String,
        person: String,
        lines: List<LedgerLine>,
        balance: Long,
        settledOn: String?,
        today: LocalDate = LocalDate.now(),
    ): Bitmap {
        val fmt = DateTimeFormatter.ofPattern("d MMM yyyy")
        val short = DateTimeFormatter.ofPattern("d MMM")
        val title = paint(56f, bold = true)
        val sub = paint(32f, muted)
        val label = paint(40f)
        val big = paint(112f, bold = true)
        val date = paint(32f, muted)
        val words = paint(36f, bold = true)
        val note = paint(30f, muted)
        val amount = paint(38f, bold = true)
        val small = paint(26f, muted)

        val dateCol = 170
        val amountCol = 400
        val midWidth = (W - 2 * PAD - dateCol - amountCol).toInt()
        val rows = lines.reversed().map { l ->
            val w = l.words(person, owner.ifBlank { "You" })
            val n = l.txn.note.ifBlank { "" }
            Triple(l, layout(w, words, midWidth, 1), if (n.isEmpty()) null else layout(n, note, midWidth))
        }
        val rowHeights = rows.map { (_, w, n) -> maxOf(110, w.height + (n?.height ?: 0) + 44) }

        val headerH = 330
        val boxH = 270
        val footerH = 140
        val height = headerH + boxH + 40 + rowHeights.sum() + footerH
        val bmp = Bitmap.createBitmap(W, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)

        var y = PAD + 56f
        c.drawText(if (owner.isNotBlank()) "$person ↔ $owner" else person, PAD, y, title)
        y += 56f
        c.drawText("Statement as of ${today.format(fmt)}", PAD, y, sub)
        y += 44f
        val period = when {
            lines.isEmpty() -> "No transactions"
            settledOn != null && balance != 0L -> "Since you last settled on ${LocalDate.parse(settledOn).format(short)}"
            else -> "${LocalDate.parse(lines.first().txn.date).format(short)} – ${LocalDate.parse(lines.last().txn.date).format(short)}"
        }
        c.drawText(period, PAD, y, sub)

        // Balance box
        val top = headerH.toFloat()
        val box = RectF(PAD, top, W - PAD, top + boxH - 30)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = when {
                balance > 0 -> owesYou
                balance < 0 -> youOwe
                else -> settled
            }
        }
        c.drawRoundRect(box, 36f, 36f, bg)
        // Read by the Person too, so it names both sides instead of saying "you".
        val who = when {
            balance > 0 -> if (owner.isBlank()) "$person has to pay" else "$person has to pay $owner"
            balance < 0 -> if (owner.isBlank()) "To pay $person" else "$owner has to pay $person"
            else -> describeBalance(balance, person)
        }
        c.drawText(who, PAD + 40, top + 70, label)
        big.color = when {
            balance > 0 -> green
            balance < 0 -> red
            else -> ink
        }
        c.drawText(taka(abs(balance)), PAD + 40, top + 195, big)

        // Rows, newest first
        y = (headerH + boxH + 40).toFloat()
        val sep = Paint().apply { color = line; strokeWidth = 2f }
        rows.forEachIndexed { i, (l, w, n) ->
            val h = rowHeights[i]
            c.drawLine(PAD, y, W - PAD, y, sep)
            val d = LocalDate.parse(l.txn.date)
            c.drawText(d.format(if (d.year == today.year) short else fmt), PAD, y + 56, date)

            c.save()
            c.translate(PAD + dateCol, y + 22)
            w.draw(c)
            n?.let { c.translate(0f, w.height.toFloat() + 4); it.draw(c) }
            c.restore()

            amount.color = when (l.txn.direction) {
                Direction.GAVE -> ink
                Direction.RECEIVED -> green
                Direction.FORGAVE -> muted
            }
            val amt = taka(l.txn.amount)
            c.drawText(amt, W - PAD - amount.measureText(amt), y + 56, amount)
            // In words, since the Person reads it too: who still has to pay after this line.
            val left = taka(abs(l.balanceAfter))
            val run = TextUtils.ellipsize(
                when {
                    l.balanceAfter > 0 -> "$person has to pay $left"
                    l.balanceAfter < 0 -> if (owner.isBlank()) "To pay $person $left" else "$owner has to pay $left"
                    else -> "Settled"
                },
                small, amountCol.toFloat(), TextUtils.TruncateAt.END,
            ).toString()
            c.drawText(run, W - PAD - small.measureText(run), y + 94, small)
            y += h
        }
        c.drawLine(PAD, y, W - PAD, y, sep)

        val mark = "Kept with Saypurse"
        c.drawText(mark, W - PAD - small.measureText(mark), y + 100, small)
        return bmp
    }

    /** Saves the Statement and opens Android's share sheet. */
    fun share(context: Context, bmp: Bitmap, person: String) = shareImage(context, bmp, person, "Send $person's statement")

    /** Saves [bmp] as a PNG named after [name] and opens Android's share sheet. Trip images use this too. */
    fun shareImage(context: Context, bmp: Bitmap, name: String, title: String) {
        val dir = File(context.cacheDir, "statements").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val safe = name.replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').ifEmpty { "saypurse" }
        val file = File(dir, "saypurse-$safe-${LocalDate.now()}.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, title))
    }
}
