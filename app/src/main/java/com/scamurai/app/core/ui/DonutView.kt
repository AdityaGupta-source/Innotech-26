package com.scamurai.app.core.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** Simple ring chart: each slice is (fraction, colour). Used for the trip budget split. */
class DonutView(context: Context, private val slices: List<Pair<Float, Int>>, private val strokeDp: Float = 14f) : View(context) {
    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokeDp * density
        strokeCap = Paint.Cap.BUTT
    }
    private val box = RectF()

    override fun onDraw(canvas: Canvas) {
        val inset = paint.strokeWidth / 2
        box.set(inset, inset, width - inset, height - inset)
        val total = slices.sumOf { it.first.toDouble() }.toFloat().takeIf { it > 0f } ?: return
        var start = -90f
        slices.forEach { (fraction, color) ->
            val sweep = 360f * fraction / total
            paint.color = color
            canvas.drawArc(box, start, sweep, false, paint)
            start += sweep
        }
    }
}
