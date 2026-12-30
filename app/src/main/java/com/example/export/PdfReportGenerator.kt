package com.example.export

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.CategoryBreakdown
import com.example.data.TransactionType
import com.example.data.categoryLabel
import com.example.data.formatMoney
import com.example.firebase.FsCoachTip
import com.example.firebase.FsTransaction
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FinancialReportData(
    val periodLabel: String,
    val currency: String,
    val totalIncome: Double,
    val totalExpense: Double,
    val netSavings: Double,
    val vaultTotal: Double,
    val roundUpTotal: Double,
    val categories: List<CategoryBreakdown>,
    val transactions: List<FsTransaction>,
    val coachTips: List<FsCoachTip>
)

object PdfReportGenerator {
    private const val PAGE_WIDTH = 595 // A4 width in pt
    private const val PAGE_HEIGHT = 842 // A4 height in pt
    private const val MARGIN = 36f

    private val emerald = Color.rgb(14, 77, 59)
    private val mint = Color.rgb(20, 142, 104)
    private val gold = Color.rgb(196, 130, 30)
    private val coral = Color.rgb(196, 61, 56)
    private val ink = Color.rgb(18, 28, 24)
    private val muted = Color.rgb(86, 106, 98)
    private val surfaceSoft = Color.rgb(242, 246, 243)
    private val dividerColor = Color.rgb(218, 227, 221)

    fun writeToCacheAndShare(context: Context, data: FinancialReportData): Intent {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val dateStamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.FRANCE).format(Date())
        val file = File(dir, "EpargneZen_Rapport_$dateStamp.pdf")
        FileOutputStream(file).use { out ->
            generatePdfToStream(data, out)
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Rapport financier ÉpargneZen — ${data.periodLabel}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun writeToUri(context: Context, uri: Uri, data: FinancialReportData) {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            generatePdfToStream(data, out)
        }
    }

    private fun generatePdfToStream(data: FinancialReportData, outputStream: OutputStream) {
        val pdf = PdfDocument()
        val dateFormat = SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE)
        val genDate = SimpleDateFormat("dd MMM yyyy 'à' HH:mm", Locale.FRANCE).format(Date())

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(205, 238, 225)
            textSize = 11f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = emerald
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 10f
        }
        val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 9f
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = dividerColor
            strokeWidth = 1f
        }

        // PAGE 1: Summary, Category Chart, Vault & Coach
        val page1 = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create())
        val c = page1.canvas

        // Header banner
        fillPaint.color = emerald
        c.drawRoundRect(RectF(0f, 0f, PAGE_WIDTH.toFloat(), 108f), 0f, 0f, fillPaint)
        c.drawText("ÉpargneZen — Bilan Financier", MARGIN, 48f, titlePaint)
        c.drawText("Période : ${data.periodLabel}   •   Généré le $genDate", MARGIN, 74f, subtitlePaint)

        // KPI Cards Row
        var y = 128f
        val kpiWidth = (PAGE_WIDTH - MARGIN * 2 - 24f) / 3f
        val kpis = listOf(
            Triple("REVENUS", formatMoney(data.totalIncome, data.currency), mint),
            Triple("DÉPENSES", formatMoney(data.totalExpense, data.currency), coral),
            Triple("ÉPARGNE NETTE", formatMoney(data.netSavings, data.currency, showSign = true), if (data.netSavings >= 0) emerald else coral)
        )
        kpis.forEachIndexed { idx, (label, value, accent) ->
            val left = MARGIN + idx * (kpiWidth + 12f)
            fillPaint.color = surfaceSoft
            c.drawRoundRect(RectF(left, y, left + kpiWidth, y + 66f), 10f, 10f, fillPaint)
            fillPaint.color = accent
            c.drawRoundRect(RectF(left, y, left + kpiWidth, y + 4f), 2f, 2f, fillPaint)
            mutedPaint.color = muted
            c.drawText(label, left + 12f, y + 24f, mutedPaint)
            val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent
                textSize = 14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            c.drawText(value, left + 12f, y + 48f, valPaint)
        }

        // Virtual Vault highlight box
        y += 84f
        fillPaint.color = Color.rgb(255, 245, 224)
        c.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 52f), 10f, 10f, fillPaint)
        fillPaint.color = gold
        c.drawRoundRect(RectF(MARGIN, y, MARGIN + 5f, y + 52f), 2f, 2f, fillPaint)
        bodyBoldPaint.color = Color.rgb(92, 58, 0)
        c.drawText("Coffre d'épargne virtuel : ${formatMoney(data.vaultTotal, data.currency)}", MARGIN + 18f, y + 23f, bodyBoldPaint)
        mutedPaint.color = Color.rgb(122, 82, 20)
        c.drawText("Dont ${formatMoney(data.roundUpTotal, data.currency)} accumulés grâce aux arrondis automatiques.", MARGIN + 18f, y + 40f, mutedPaint)
        bodyBoldPaint.color = ink
        mutedPaint.color = muted

        // Category breakdown bars
        y += 76f
        c.drawText("Répartition des dépenses & suivi budget", MARGIN, y, sectionPaint)
        y += 14f
        c.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, linePaint)
        y += 18f

        val maxBarWidth = PAGE_WIDTH - MARGIN * 2 - 220f
        if (data.categories.isEmpty()) {
            c.drawText("Aucune dépense enregistrée sur cette période.", MARGIN, y + 8f, mutedPaint)
            y += 28f
        } else {
            val maxAmount = data.categories.maxOfOrNull { maxOf(it.total, it.budgetLimit ?: 0.0) }?.coerceAtLeast(1.0) ?: 1.0
            data.categories.take(8).forEach { item ->
                bodyBoldPaint.color = ink
                c.drawText(item.category.label, MARGIN, y + 11f, bodyBoldPaint)
                val barX = MARGIN + 110f
                val trackRect = RectF(barX, y + 2f, barX + maxBarWidth, y + 13f)
                fillPaint.color = surfaceSoft
                c.drawRoundRect(trackRect, 5f, 5f, fillPaint)
                val fillRatio = (item.total / maxAmount).toFloat().coerceIn(0f, 1f)
                fillPaint.color = when {
                    item.isExceeded -> coral
                    item.isWarning -> gold
                    else -> mint
                }
                c.drawRoundRect(
                    RectF(barX, y + 2f, barX + maxBarWidth * fillRatio, y + 13f),
                    5f, 5f, fillPaint
                )
                val statusText = buildString {
                    append(formatMoney(item.total, data.currency))
                    if (item.budgetLimit != null) append(" / ${formatMoney(item.budgetLimit, data.currency)}")
                    if (item.isExceeded) append(" !")
                }
                mutedPaint.color = if (item.isExceeded) coral else muted
                c.drawText(statusText, barX + maxBarWidth + 10f, y + 11f, mutedPaint)
                mutedPaint.color = muted
                y += 24f
            }
        }

        // Coach Notes
        y += 18f
        c.drawText("Conseils du coach financier Gemini", MARGIN, y, sectionPaint)
        y += 12f
        c.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, linePaint)
        y += 18f
        data.coachTips.take(3).forEach { tip ->
            bodyBoldPaint.color = emerald
            c.drawText("• ${tip.title} (+${formatMoney(tip.potentialMonthlySavings, data.currency)}/mois)", MARGIN, y, bodyBoldPaint)
            bodyBoldPaint.color = ink
            y += 14f
            y = drawWrappedText(c, tip.summary, MARGIN + 10f, y, PAGE_WIDTH - MARGIN * 2 - 14f, mutedPaint, 12f)
            y += 10f
        }

        drawFooter(c, 1)
        pdf.finishPage(page1)

        // PAGE 2+: Transactions Ledger
        val rowsPerPage = 32
        val chunks = data.transactions.take(128).chunked(rowsPerPage)
        chunks.forEachIndexed { chunkIdx, rows ->
            val pageNumber = chunkIdx + 2
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            val canvas = page.canvas
            fillPaint.color = emerald
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 54f, fillPaint)
            val smallHeader = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("Historique des opérations (${data.periodLabel})", MARGIN, 34f, smallHeader)

            var ty = 80f
            // Table header
            fillPaint.color = surfaceSoft
            canvas.drawRect(MARGIN, ty - 14f, PAGE_WIDTH - MARGIN, ty + 8f, fillPaint)
            canvas.drawText("Date", MARGIN + 6f, ty, bodyBoldPaint)
            canvas.drawText("Opération", MARGIN + 76f, ty, bodyBoldPaint)
            canvas.drawText("Catégorie", MARGIN + 265f, ty, bodyBoldPaint)
            canvas.drawText("Arrondi", MARGIN + 375f, ty, bodyBoldPaint)
            canvas.drawText("Montant", PAGE_WIDTH - MARGIN - 68f, ty, bodyBoldPaint)
            ty += 22f

            rows.forEachIndexed { i, tx ->
                val isIncome = tx.type == TransactionType.INCOME.name
                val typeEnum = if (isIncome) TransactionType.INCOME else TransactionType.EXPENSE
                if (i % 2 == 1) {
                    fillPaint.color = Color.rgb(249, 251, 249)
                    canvas.drawRect(MARGIN, ty - 12f, PAGE_WIDTH - MARGIN, ty + 7f, fillPaint)
                }
                canvas.drawText(dateFormat.format(Date(tx.dateMillis)), MARGIN + 6f, ty, mutedPaint)
                canvas.drawText(tx.title.take(28), MARGIN + 76f, ty, bodyPaint)
                canvas.drawText(categoryLabel(tx.categoryId, typeEnum), MARGIN + 265f, ty, mutedPaint)
                canvas.drawText(
                    if (tx.roundUpAmount > 0.0) "+${formatMoney(tx.roundUpAmount, data.currency)}" else "—",
                    MARGIN + 375f,
                    ty,
                    mutedPaint
                )
                bodyBoldPaint.color = if (isIncome) mint else coral
                val signed = if (isIncome) tx.amount else -tx.amount
                canvas.drawText(formatMoney(signed, data.currency, showSign = true), PAGE_WIDTH - MARGIN - 82f, ty, bodyBoldPaint)
                bodyBoldPaint.color = ink
                ty += 20f
            }

            drawFooter(canvas, pageNumber)
            pdf.finishPage(page)
        }

        pdf.writeTo(outputStream)
        pdf.close()
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        x: Float,
        startY: Float,
        maxWidth: Float,
        paint: Paint,
        lineHeight: Float
    ): Float {
        var y = startY
        var line = ""
        text.split(" ").forEach { word ->
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) > maxWidth) {
                canvas.drawText(line, x, y, paint)
                y += lineHeight
                line = word
            } else {
                line = candidate
            }
        }
        if (line.isNotEmpty()) {
            canvas.drawText(line, x, y, paint)
            y += lineHeight
        }
        return y
    }

    private fun drawFooter(canvas: Canvas, pageNumber: Int) {
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 8.5f
        }
        canvas.drawText("ÉpargneZen — Export PDF généré localement sur votre appareil", MARGIN, PAGE_HEIGHT - 20f, footerPaint)
        canvas.drawText("Page $pageNumber", PAGE_WIDTH - MARGIN - 34f, PAGE_HEIGHT - 20f, footerPaint)
    }
}
