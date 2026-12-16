package com.alsayed.proxy

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** A single reusable visual system for the standalone native manager. */
object Design {
    val background = Color.rgb(8, 17, 30)
    val panel = Color.rgb(17, 32, 51)
    val raised = Color.rgb(23, 43, 65)
    val text = Color.rgb(239, 247, 255)
    val secondary = Color.rgb(144, 165, 188)
    val blue = Color.rgb(76, 178, 248)
    val mint = Color.rgb(86, 226, 181)
    val danger = Color.rgb(255, 127, 139)

    fun dp(c: Context, n: Int) = (c.resources.displayMetrics.density * n).toInt()

    fun shape(c: Context, color: Int, corner: Int = 20, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(c, corner).toFloat()
            if (stroke != null) setStroke(dp(c, 1), stroke)
        }

    fun ripple(c: Context, color: Int, corner: Int = 18): RippleDrawable =
        RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape(c, color, corner), null)

    fun label(
        c: Context, value: String, size: Float = 15f,
        color: Int = text, strong: Boolean = false
    ): TextView = TextView(c).apply {
        this.text = value
        textSize = size
        setTextColor(color)
        includeFontPadding = false
        if (strong) setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        gravity = Gravity.CENTER_VERTICAL
        setLineSpacing(dp(c, 2).toFloat(), 1.02f)
    }

    fun title(c: Context, name: String, detail: String): LinearLayout =
        LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(c, 19), 0, dp(c, 12))
            addView(label(c, name, 22f, text, true))
            addView(label(c, detail, 12f, secondary), LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(c, 7)
            })
        }

    fun action(c: Context, title: String, icon: String, major: Boolean = false, click: () -> Unit): LinearLayout {
        val row = LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(c, 17), dp(c, 12), dp(c, 17), dp(c, 12))
            background = ripple(c, if (major) Color.rgb(30, 103, 148) else raised, 17)
            isClickable = true
            isFocusable = true
            contentDescription = title
            setOnClickListener { click() }
        }
        val pictogram = Glyph(c, icon, if (major) Color.WHITE else blue)
        row.addView(pictogram, LinearLayout.LayoutParams(dp(c, 23), dp(c, 23)).apply {
            rightMargin = dp(c, 13)
        })
        row.addView(label(c, title, 14f, text, major), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Glyph(c, "chevron", secondary), LinearLayout.LayoutParams(dp(c, 15), dp(c, 15)))
        return row
    }

    fun sectionCard(c: Context, title: String, detail: String? = null): LinearLayout =
        LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(c, 18), dp(c, 18), dp(c, 18), dp(c, 18))
            background = shape(c, panel, 22, Color.rgb(38, 61, 83))
            addView(label(c, title, 15f, text, true))
            if (detail != null) addView(label(c, detail, 12f, secondary),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c, 5) })
        }
}

class Glyph(context: Context, private val type: String, private val tint: Int = Design.blue) : View(context) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.1f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = tint
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val save = canvas.save()
        canvas.translate((width - minOf(width, height)) / 2f, (height - minOf(width, height)) / 2f)
        val scale = minOf(width, height) / 24f
        canvas.scale(scale, scale)
        brush.color = tint
        brush.strokeWidth = 1.9f
        brush.style = Paint.Style.STROKE
        when (type) {
            "home" -> {
                line(canvas, 3f, 11f, 12f, 4f); line(canvas, 12f, 4f, 21f, 11f)
                line(canvas, 5f, 10f, 5f, 20f); line(canvas, 19f, 10f, 19f, 20f)
                line(canvas, 5f, 20f, 19f, 20f); line(canvas, 10f, 20f, 10f, 14f)
                line(canvas, 10f, 14f, 14f, 14f); line(canvas, 14f, 14f, 14f, 20f)
            }
            "profiles", "server" -> {
                canvas.drawRoundRect(3f, 4f, 21f, 10f, 2f, 2f, brush)
                canvas.drawRoundRect(3f, 14f, 21f, 20f, 2f, 2f, brush)
                canvas.drawCircle(7f, 7f, 0.8f, brush)
                canvas.drawCircle(7f, 17f, 0.8f, brush)
            }
            "apps" -> {
                for (x in listOf(3f, 13f)) for (y in listOf(3f, 13f))
                    canvas.drawRoundRect(x, y, x + 8f, y + 8f, 2f, 2f, brush)
            }
            "settings" -> {
                canvas.drawCircle(12f, 12f, 8f, brush)
                canvas.drawCircle(12f, 12f, 3f, brush)
                for (a in 0 until 8) {
                    val radians = a * Math.PI / 4
                    line(canvas,
                        12f + (8.5 * kotlin.math.cos(radians)).toFloat(),
                        12f + (8.5 * kotlin.math.sin(radians)).toFloat(),
                        12f + (10.5 * kotlin.math.cos(radians)).toFloat(),
                        12f + (10.5 * kotlin.math.sin(radians)).toFloat())
                }
            }
            "refresh" -> {
                canvas.drawArc(4f, 4f, 20f, 20f, -65f, 290f, false, brush)
                line(canvas, 20f, 5f, 20f, 10f); line(canvas, 20f, 10f, 15f, 10f)
            }
            "pulse" -> {
                val p = Path()
                p.moveTo(2f, 12f); p.lineTo(6f, 12f)
                p.lineTo(9f, 6f); p.lineTo(13f, 18f)
                p.lineTo(16f, 10f); p.lineTo(18f, 12f); p.lineTo(22f, 12f)
                canvas.drawPath(p, brush)
            }
            "shield" -> {
                val p=Path()
                p.moveTo(12f, 2f); p.lineTo(20f, 5f); p.lineTo(19f, 14f)
                p.quadTo(17f, 19f, 12f, 22f); p.quadTo(7f, 19f, 5f, 14f)
                p.lineTo(4f, 5f); p.close()
                canvas.drawPath(p,brush)
            }
            "add" -> { line(canvas, 12f, 4f, 12f, 20f); line(canvas, 4f, 12f, 20f, 12f) }
            "check" -> { line(canvas, 4f, 13f, 10f, 19f); line(canvas, 10f, 19f, 21f, 5f) }
            "chevron" -> { line(canvas, 8f, 5f, 15f, 12f); line(canvas, 15f, 12f, 8f, 19f) }
            "globe" -> {
                canvas.drawCircle(12f, 12f, 9f, brush)
                canvas.drawOval(8f, 3f, 16f, 21f, brush)
                line(canvas, 3f, 12f, 21f, 12f)
            }
            "wifi" -> {
                canvas.drawArc(3f, 8f, 21f, 22f, 210f, 120f, false, brush)
                canvas.drawArc(7f, 12f, 17f, 21f, 210f, 120f, false, brush)
                canvas.drawCircle(12f, 20f, 1f, brush)
            }
            "log" -> {
                canvas.drawRoundRect(5f, 3f, 19f, 21f, 2f, 2f, brush)
                for (y in listOf(8f, 12f, 16f)) line(canvas, 8f, y, 16f, y)
            }
            "power" -> {
                brush.strokeWidth = 2.5f
                canvas.drawArc(RectF(4f, 4f, 20f, 20f), -48f, 276f, false, brush)
                line(canvas, 12f, 2.5f, 12f, 12f)
            }
            else -> canvas.drawCircle(12f, 12f, 7f, brush)
        }
        canvas.restoreToCount(save)
    }

    private fun line(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) {
        c.drawLine(x1, y1, x2, y2, brush)
    }
}
