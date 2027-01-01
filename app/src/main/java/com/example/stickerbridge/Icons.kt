package com.example.stickerbridge

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/** Crisp vector-style Canvas drawables matching the exact stroke icons in Stickit 2.0.0 designs. */
object Icons {
    enum class Kind {
        HOME, SEARCH, BOOKMARK, PERSON, GEAR, BACK, CLOSE, CHEVRON_RIGHT,
        IMAGE, STICKER, EDIT, PLUS, HEART, HEART_FILLED, TRASH, CHECK
    }

    fun stroke(kind: Kind, color: Int, strokeScale: Float = 2.2f): Drawable = object : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }

        override fun draw(canvas: Canvas) {
            val s = minOf(bounds.width(), bounds.height()) / 24f
            if (s <= 0f) return
            val dx = bounds.left + (bounds.width() - 24f * s) / 2f
            val dy = bounds.top + (bounds.height() - 24f * s) / 2f
            paint.strokeWidth = strokeScale * s

            canvas.save()
            canvas.translate(dx, dy)
            canvas.scale(s, s)

            when (kind) {
                Kind.HOME -> {
                    val p = Path().apply {
                        moveTo(3f, 11f); lineTo(12f, 3f); lineTo(21f, 11f)
                        lineTo(21f, 21f); lineTo(15f, 21f); lineTo(15f, 15f)
                        lineTo(9f, 15f); lineTo(9f, 21f); lineTo(3f, 21f); close()
                    }
                    canvas.drawPath(p, paint)
                }
                Kind.SEARCH -> {
                    canvas.drawCircle(11f, 11f, 7f, paint)
                    canvas.drawLine(20f, 20f, 16f, 16f, paint)
                }
                Kind.BOOKMARK -> {
                    val p = Path().apply {
                        moveTo(6f, 3f); lineTo(18f, 3f); lineTo(18f, 21f)
                        lineTo(12f, 17f); lineTo(6f, 21f); close()
                    }
                    canvas.drawPath(p, paint)
                }
                Kind.PERSON -> {
                    canvas.drawCircle(12f, 8f, 4f, paint)
                    val p = Path().apply {
                        moveTo(4f, 21f)
                        cubicTo(5f, 15f, 19f, 15f, 20f, 21f)
                    }
                    canvas.drawPath(p, paint)
                }
                Kind.GEAR -> {
                    canvas.drawCircle(12f, 12f, 3f, paint)
                    canvas.drawCircle(12f, 12f, 6.8f, paint)
                    val rays = arrayOf(
                        floatArrayOf(12f, 2f, 12f, 5f),
                        floatArrayOf(12f, 19f, 12f, 22f),
                        floatArrayOf(2f, 12f, 5f, 12f),
                        floatArrayOf(19f, 12f, 22f, 12f),
                        floatArrayOf(5f, 5f, 7f, 7f),
                        floatArrayOf(17f, 17f, 19f, 19f),
                        floatArrayOf(5f, 19f, 7f, 17f),
                        floatArrayOf(17f, 7f, 19f, 5f)
                    )
                    rays.forEach { canvas.drawLine(it[0], it[1], it[2], it[3], paint) }
                }
                Kind.BACK -> {
                    val p = Path().apply {
                        moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f)
                    }
                    canvas.drawPath(p, paint)
                }
                Kind.CLOSE -> {
                    canvas.drawLine(6f, 6f, 18f, 18f, paint)
                    canvas.drawLine(18f, 6f, 6f, 18f, paint)
                }
                Kind.CHEVRON_RIGHT -> {
                    val p = Path().apply {
                        moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f)
                    }
                    canvas.drawPath(p, paint)
                }
                Kind.IMAGE -> {
                    canvas.drawRoundRect(RectF(3f, 4f, 21f, 20f), 3f, 3f, paint)
                    canvas.drawCircle(9f, 10f, 2f, paint)
                    val p = Path().apply {
                        moveTo(4f, 18f); lineTo(10f, 13f); lineTo(14f, 16f)
                        lineTo(17f, 13f); lineTo(20f, 16f)
                    }
                    canvas.drawPath(p, paint)
                }
                Kind.STICKER -> {
                    val p = Path().apply {
                        moveTo(5f, 4f); lineTo(19f, 4f); lineTo(19f, 14f)
                        lineTo(13f, 20f); lineTo(5f, 20f); close()
                    }
                    canvas.drawPath(p, paint)
                    val fold = Path().apply {
                        moveTo(13f, 20f); lineTo(13f, 14f); lineTo(19f, 14f)
                    }
                    canvas.drawPath(fold, paint)
                }
                Kind.EDIT -> {
                    val p = Path().apply {
                        moveTo(4f, 20f); lineTo(8f, 19f); lineTo(19f, 8f)
                        lineTo(16f, 5f); lineTo(5f, 16f); close()
                    }
                    canvas.drawPath(p, paint)
                }
                Kind.PLUS -> {
                    canvas.drawLine(12f, 5f, 12f, 19f, paint)
                    canvas.drawLine(5f, 12f, 19f, 12f, paint)
                }
                Kind.HEART, Kind.HEART_FILLED -> {
                    val p = Path().apply {
                        moveTo(12f, 20f)
                        cubicTo(5f, 15f, 3f, 11f, 3f, 8f)
                        cubicTo(3f, 5f, 5.5f, 3.5f, 8f, 3.5f)
                        cubicTo(10f, 3.5f, 11.3f, 4.7f, 12f, 6f)
                        cubicTo(12.7f, 4.7f, 14f, 3.5f, 16f, 3.5f)
                        cubicTo(18.5f, 3.5f, 21f, 5f, 21f, 8f)
                        cubicTo(21f, 11f, 19f, 15f, 12f, 20f)
                        close()
                    }
                    if (kind == Kind.HEART_FILLED) canvas.drawPath(p, fillPaint)
                    else canvas.drawPath(p, paint)
                }
                Kind.TRASH -> {
                    canvas.drawLine(4f, 6f, 20f, 6f, paint)
                    canvas.drawLine(9f, 6f, 9f, 3.5f, paint)
                    canvas.drawLine(9f, 3.5f, 15f, 3.5f, paint)
                    canvas.drawLine(15f, 3.5f, 15f, 6f, paint)
                    val p = Path().apply {
                        moveTo(6f, 6f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 6f)
                    }
                    canvas.drawPath(p, paint)
                }
                Kind.CHECK -> {
                    val p = Path().apply {
                        moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f)
                    }
                    canvas.drawPath(p, paint)
                }
            }
            canvas.restore()
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
            fillPaint.alpha = alpha
        }
        override fun setColorFilter(filter: ColorFilter?) {
            paint.colorFilter = filter
            fillPaint.colorFilter = filter
        }
        @Deprecated("Required by Drawable")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** Preserves the signature 6 x 5 dot grid from Stickit 1.0.0 with theme-aware colors. */
    fun dots(filled: Int, onColor: Int, offColor: Int): Drawable = object : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas: Canvas) {
            val stepX = bounds.width() / 5f
            val stepY = bounds.height() / 6f
            val radius = minOf(stepX, stepY) * 0.30f
            for (i in 0 until 30) {
                paint.color = if (i < filled) onColor else offColor
                canvas.drawCircle(
                    bounds.left + stepX * (i % 5 + 0.5f),
                    bounds.top + stepY * (i / 5 + 0.5f),
                    radius,
                    paint
                )
            }
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        @Deprecated("Required by Drawable")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
