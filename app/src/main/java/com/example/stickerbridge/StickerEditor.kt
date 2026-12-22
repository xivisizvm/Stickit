package com.example.stickerbridge

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.cos
import kotlin.math.sin

/** Full-screen editor: erase leftovers, add a white border and a caption. */
class StickerEditor(
    context: Context,
    private val cutout: Bitmap,
    private val onSave: (Bitmap) -> Unit
) : Dialog(context, android.R.style.Theme_Material_NoActionBar) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        val canvasView = EraseView(context, trim(cutout))
        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0C0B08"))
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                view.setPadding(bars.left + dp(20), bars.top + dp(12), bars.right + dp(20), bars.bottom + dp(12))
                insets
            }
        }
        val tip = text("Rub to erase", 14f)
        page.addView(tip)
        page.addView(canvasView, LinearLayout.LayoutParams(-1, 0, 1f))

        val tools = LinearLayout(context)
        val names = listOf("Erase", "Restore", "Move text")
        val help = listOf("Rub to erase", "Rub to bring parts back", "Drag to place your text")
        val chips = names.map { text(it, 14f).apply { gravity = Gravity.CENTER } }
        fun select(tool: Int) {
            canvasView.tool = tool
            tip.text = help[tool]
            chips.forEachIndexed { i, chip ->
                chip.background = pill(if (i == tool) "#8A6A00" else "#26FFFFFF")
            }
        }
        chips.forEachIndexed { i, chip ->
            chip.setOnClickListener { select(i) }
            tools.addView(chip, LinearLayout.LayoutParams(0, dp(40), 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
        }
        select(0)
        page.addView(tools)

        page.addView(text("Brush size", 13f))
        page.addView(SeekBar(context).apply {
            max = 50
            progress = 18
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    canvasView.brush = value + 6f
                }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        })

        page.addView(CheckBox(context).apply {
            text = "Border"
            setTextColor(Color.WHITE)
            isChecked = true
            setOnCheckedChangeListener { _, checked ->
                canvasView.border = checked
                canvasView.refresh()
            }
        })

        page.addView(EditText(context).apply {
            hint = "Add text (optional)"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#A8A08A"))
            isSingleLine = true
            filters = arrayOf(InputFilter.LengthFilter(24))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    canvasView.caption = s?.toString()?.trim() ?: ""
                    canvasView.refresh()
                }
            })
        })

        fun colours(title: String, pick: (Int) -> Unit) {
            val line = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            line.addView(text(title, 13f), LinearLayout.LayoutParams(dp(64), -2))
            listOf("#FFFFFF", "#111111", "#FFD60A", "#FF4D8D", "#22C1F1", "#3DDC84").forEach { hex ->
                val dot = View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor(hex))
                        setStroke(dp(1), Color.GRAY)
                    }
                    contentDescription = "$title colour $hex"
                    setOnClickListener {
                        pick(Color.parseColor(hex))
                        canvasView.refresh()
                    }
                }
                line.addView(dot, LinearLayout.LayoutParams(dp(30), dp(30)).apply { setMargins(dp(6), dp(4), dp(6), dp(4)) })
            }
            page.addView(line)
        }
        colours("Border") { canvasView.borderColor = it }
        colours("Text") { canvasView.textColor = it }

        val actions = LinearLayout(context)
        fun action(title: String, color: String, run: () -> Unit) {
            val view = text(title, 16f).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(color))
                    cornerRadius = dp(16).toFloat()
                }
                setOnClickListener { run() }
            }
            actions.addView(view, LinearLayout.LayoutParams(0, dp(52), 1f).apply {
                setMargins(dp(4), dp(8), dp(4), 0)
            })
        }
        action("Cancel", "#26FFFFFF") { dismiss() }
        action("Undo", "#26FFFFFF") { canvasView.undo() }
        action("Save", "#8A6A00") {
            onSave(canvasView.result)
            dismiss()
        }
        page.addView(actions)
        setContentView(page)
        window?.setLayout(-1, -1)
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    private fun pill(color: String) = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = dp(14).toFloat()
    }

    private fun text(value: String, size: Float) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(Color.WHITE)
    }

    /** Crops away the empty space around the subject so it fills the sticker. */
    private fun trim(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val line = IntArray(w)
        var left = w
        var top = h
        var right = -1
        var bottom = -1
        for (y in 0 until h) {
            source.getPixels(line, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                if ((line[x] ushr 24) > 20) {
                    left = minOf(left, x)
                    right = maxOf(right, x)
                    top = minOf(top, y)
                    bottom = maxOf(bottom, y)
                }
            }
        }
        val crop = if (right < 0) source
            else Bitmap.createBitmap(source, left, top, right - left + 1, bottom - top + 1)
        val scale = minOf(1f, 480f / maxOf(crop.width, crop.height))
        val small = Bitmap.createScaledBitmap(
            crop, maxOf(1, (crop.width * scale).toInt()), maxOf(1, (crop.height * scale).toInt()), true
        )
        return small.copy(Bitmap.Config.ARGB_8888, true)
    }
}

private class EraseView(context: Context, private val work: Bitmap) : View(context) {
    var brush = 24f
    var border = true
    var caption = ""
    var tool = 0
    var borderColor = Color.WHITE
    var textColor = Color.WHITE

    private val pad = 14
    private val side = maxOf(work.width, work.height) + pad * 2
    private val offsetX = (side - work.width) / 2f
    private val offsetY = (side - work.height) / 2f
    private val history = ArrayDeque<Bitmap>()
    private val original: Bitmap = work.copy(Bitmap.Config.ARGB_8888, false)
    private var textX = 0.5f
    private var textY = 0.92f
    private var erasing = false
    private var lastX = 0f
    private var lastY = 0f

    private val smooth = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val eraser = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        strokeCap = Paint.Cap.ROUND
    }

    var result: Bitmap = compose()
        private set

    fun refresh() {
        result = compose()
        invalidate()
    }

    fun undo() {
        val previous = history.removeLastOrNull() ?: return
        val canvas = Canvas(work)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        canvas.drawBitmap(previous, 0f, 0f, null)
        refresh()
    }

    private fun compose(): Bitmap {
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (border) {
            val mask = work.extractAlpha()
            val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = borderColor }
            for (step in 0 until 32) {
                val angle = step * Math.PI / 16
                canvas.drawBitmap(mask, offsetX + (cos(angle) * 10).toFloat(), offsetY + (sin(angle) * 10).toFloat(), white)
            }
        }
        canvas.drawBitmap(work, offsetX, offsetY, smooth)
        if (caption.isNotEmpty()) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textColor
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
                textSize = side / 7f
            }
            val width = fill.measureText(caption)
            if (width > side * 0.9f) fill.textSize *= side * 0.9f / width
            val outline = Paint(fill).apply {
                color = if (Color.luminance(textColor) < 0.2f) Color.WHITE else Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = fill.textSize / 6
                strokeJoin = Paint.Join.ROUND
            }
            val x = side * textX
            val y = side * textY
            canvas.drawText(caption, x, y, outline)
            canvas.drawText(caption, x, y, fill)
        }
        return out
    }

    private fun scale() = minOf(width, height) / side.toFloat()

    override fun onDraw(canvas: Canvas) {
        val s = scale()
        canvas.translate((width - side * s) / 2, (height - side * s) / 2)
        canvas.scale(s, s)
        // While rubbing, draw the plain cutout so it stays responsive.
        if (erasing) canvas.drawBitmap(work, offsetX, offsetY, smooth)
        else canvas.drawBitmap(result, 0f, 0f, smooth)
    }

    /** Erases along a line, or paints the original pixels back. */
    private fun stroke(x1: Float, y1: Float, x2: Float, y2: Float) {
        val paint = if (tool == 0) eraser else Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(original, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            strokeCap = Paint.Cap.ROUND
        }
        paint.strokeWidth = brush
        Canvas(work).drawLine(x1, y1, x2, y2, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val s = scale()
        if (s <= 0f) return false
        val x = (event.x - (width - side * s) / 2) / s - offsetX
        val y = (event.y - (height - side * s) / 2) / s - offsetY
        if (tool == 2) {
            textX = ((x + offsetX) / side).coerceIn(0.1f, 0.9f)
            textY = ((y + offsetY) / side).coerceIn(0.15f, 0.97f)
            refresh()
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                history.addLast(work.copy(Bitmap.Config.ARGB_8888, false))
                if (history.size > 10) history.removeFirst()
                erasing = true
                stroke(x, y, x, y)
            }
            MotionEvent.ACTION_MOVE -> stroke(lastX, lastY, x, y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                erasing = false
                result = compose()
            }
        }
        lastX = x
        lastY = y
        invalidate()
        return true
    }
}
