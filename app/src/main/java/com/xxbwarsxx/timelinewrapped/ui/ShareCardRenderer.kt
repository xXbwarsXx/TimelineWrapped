package com.xxbwarsxx.timelinewrapped.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.content.FileProvider
import com.xxbwarsxx.timelinewrapped.domain.TimelineSummary
import com.xxbwarsxx.timelinewrapped.domain.PeriodType
import java.io.File
import java.io.FileOutputStream
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Renders a self-contained, high-resolution social share card.
 * The generated PNG stays in the app cache and is shared through FileProvider.
 */
object ShareCardRenderer {
    private const val WIDTH = 1080
    private const val HEIGHT = 1800

    fun render(context: Context, summary: TimelineSummary): android.net.Uri {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isSubpixelText = true
        }

        paint.shader = LinearGradient(
            0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
            intArrayOf(0xFF090A12.toInt(), 0xFF15152A.toInt(), 0xFF092A32.toInt()),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), paint)
        paint.shader = null

        drawText(canvas, paint, "TIMELINE", 76f, 112f, 54f, 0xFFFFFFFF.toInt(), true)
        drawText(canvas, paint, "WRAPPED  ·  A TE UTAZÁSAID", 80f, 158f, 22f, 0xFFB7A5FF.toInt(), true)

        val periodLabel = when (summary.period) {
            PeriodType.WEEK -> "EZEN A HÉTEN"
            PeriodType.MONTH -> "EBBEN A HÓNAPBAN"
            PeriodType.YEAR -> "EBBEN AZ ÉVBEN"
        }
        val formatter = DateTimeFormatter.ofPattern("yyyy. MMM d.", Locale("hu", "HU"))
        val dateRange = summary.rangeStart.format(formatter) + " – " + summary.rangeEnd.format(formatter)

        val hero = RectF(64f, 218f, 1016f, 650f)
        paint.shader = LinearGradient(64f, 218f, 1016f, 650f,
            intArrayOf(0xFF5141A5.toInt(), 0xFF6950C7.toInt(), 0xFF147B7D.toInt()),
            null, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(hero, 54f, 54f, paint)
        paint.shader = null
        drawText(canvas, paint, periodLabel, 112f, 302f, 25f, 0xFFDCD5FF.toInt(), true)
        drawText(canvas, paint, formatNumber(summary.distanceKm) + " km", 108f, 430f, 91f, 0xFFFFFFFF.toInt(), true)
        drawText(canvas, paint, "megtett távolság", 114f, 480f, 30f, 0xFFE6E2FF.toInt())
        drawText(canvas, paint, dateRange, 112f, 578f, 25f, 0xFFFFFFFF.toInt(), false)
        drawText(canvas, paint, summary.tripCount.toString() + " út", 850f, 578f, 27f, 0xFFFFFFFF.toInt(), true)

        drawCard(canvas, paint, RectF(64f, 700f, 1016f, 1050f))
        drawText(canvas, paint, "UTAZÁSI AKTIVITÁS", 104f, 770f, 28f, 0xFFFFFFFF.toInt(), true)
        drawText(canvas, paint, "Kilométerek időszakokra bontva", 104f, 812f, 22f, 0xFFAAAFC5.toInt())
        val max = (summary.chart.maxOfOrNull { it.value } ?: 0.0).coerceAtLeast(0.1)
        val left = 112f
        val usable = 850f
        val slot = usable / summary.chart.size.coerceAtLeast(1)
        summary.chart.forEachIndexed { index, point ->
            val barHeight = (point.value / max * 145.0).toFloat().coerceAtLeast(if (point.value > 0) 7f else 3f)
            val x = left + index * slot + slot * 0.27f
            val width = slot * 0.46f
            paint.shader = LinearGradient(x, 860f, x, 860f + barHeight,
                intArrayOf(0xFF85E4CF.toInt(), 0xFF7667D8.toInt()), null, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(RectF(x, 982f - barHeight, x + width, 982f), 12f, 12f, paint)
            paint.shader = null
            drawText(canvas, paint, point.label, x - slot * 0.12f, 1022f, 17f, 0xFFAAAFC5.toInt(), false, Paint.Align.CENTER)
        }

        val metricY1 = 1090f
        val metricY2 = 1350f
        drawMetric(canvas, paint, RectF(64f, metricY1, 520f, metricY1 + 220f), "UTAZÁS", summary.tripCount.toString(), "mozgásszakasz")
        drawMetric(canvas, paint, RectF(560f, metricY1, 1016f, metricY1 + 220f), "HELYEK", summary.placesCount.toString(), summary.visitCount.toString() + " látogatás")
        drawMetric(canvas, paint, RectF(64f, metricY2, 520f, metricY2 + 220f), "ÚTON TÖLTÖTT IDŐ", formatDuration(summary.travelMinutes), summary.activeDays.toString() + " aktív nap")
        drawMetric(canvas, paint, RectF(560f, metricY2, 1016f, metricY2 + 220f), "LEGHOSSZABB ÚT", formatNumber(summary.longestTripKm) + " km", "egyetlen szakasz")

        val modesY = 1620f
        drawText(canvas, paint, "HOGYAN UTAZTÁL?", 78f, modesY, 24f, 0xFFFFFFFF.toInt(), true)
        val total = summary.modes.sumOf { it.distanceKm }.coerceAtLeast(0.001)
        var x = 80f
        summary.modes.take(5).forEach { mode ->
            val width = (900.0 * mode.distanceKm / total).toFloat()
            paint.color = modeColor(mode.key)
            canvas.drawRoundRect(RectF(x, modesY + 28f, x + width.coerceAtLeast(5f), modesY + 43f), 8f, 8f, paint)
            x += width
        }
        summary.modes.take(4).forEachIndexed { index, mode ->
            val y = modesY + 94f + index * 36f
            paint.color = modeColor(mode.key)
            canvas.drawCircle(91f, y - 7f, 8f, paint)
            drawText(canvas, paint, mode.label, 120f, y, 19f, 0xFFECEBFA.toInt())
            drawText(canvas, paint, formatNumber(mode.distanceKm) + " km", 970f, y, 19f, 0xFFAAAFC5.toInt(), false, Paint.Align.RIGHT)
        }

        drawText(canvas, paint, "KÉSZÜLT A TIMELINE WRAPPEDDEL", 80f, 1770f, 18f, 0xFFAAAFC5.toInt(), true)

        val directory = File(context.cacheDir, "shared").apply { mkdirs() }
        val output = File(directory, "timeline-wrapped.png")
        FileOutputStream(output).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            stream.flush()
        }
        bitmap.recycle()
        return FileProvider.getUriForFile(context, context.packageName + ".fileprovider", output)
    }

    private fun drawCard(canvas: Canvas, paint: Paint, rect: RectF) {
        paint.color = 0xFF141625.toInt()
        canvas.drawRoundRect(rect, 42f, 42f, paint)
    }

    private fun drawMetric(canvas: Canvas, paint: Paint, rect: RectF, label: String, value: String, detail: String) {
        drawCard(canvas, paint, rect)
        drawText(canvas, paint, label, rect.left + 34f, rect.top + 55f, 18f, 0xFFAAAFC5.toInt(), true)
        drawText(canvas, paint, value, rect.left + 34f, rect.top + 132f, 42f, 0xFFFFFFFF.toInt(), true)
        drawText(canvas, paint, detail, rect.left + 34f, rect.top + 177f, 18f, 0xFFAAAFC5.toInt())
    }

    private fun drawText(
        canvas: Canvas, paint: Paint, text: String, x: Float, y: Float, size: Float,
        color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT
    ) {
        paint.shader = null
        paint.color = color
        paint.textSize = size
        paint.typeface = if (bold) android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            else android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        paint.textAlign = align
        canvas.drawText(text.take(64), x, y, paint)
        paint.textAlign = Paint.Align.LEFT
    }

    private fun modeColor(key: String): Int = when (key) {
        "WALK" -> 0xFF8BDCC5.toInt()
        "BIKE" -> 0xFFB7A5FF.toInt()
        "BUS" -> 0xFFFFBD80.toInt()
        "TRAIN" -> 0xFF76B7FF.toInt()
        "CAR" -> 0xFFFF8298.toInt()
        "AIR" -> 0xFFDED68B.toInt()
        "WATER" -> 0xFF71D9E7.toInt()
        else -> 0xFF9EA3B9.toInt()
    }

    private fun formatNumber(value: Double): String = String.format(Locale("hu", "HU"), "%,.1f", value)

    private fun formatDuration(minutes: Long): String {
        if (minutes <= 0L) return "–"
        val hours = minutes / 60
        val remaining = minutes % 60
        return when {
            hours > 0L && remaining > 0L -> hours.toString() + "ó " + remaining + "p"
            hours > 0L -> hours.toString() + "ó"
            else -> remaining.toString() + "p"
        }
    }
}
