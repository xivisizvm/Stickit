package com.example.stickerbridge

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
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
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-screen 2.0.0 Sticker Editor:
 *  - Step 1: Erase / Restore / Move text, brush size, border toggle & colours
 *  - Step 2 ("Add text"): dedicated 10-font picker screen matching Editor.dc.html
 */
class StickerEditor(
    context: Context,
    private val cutout: Bitmap,
    private val initialCaption: String = "",
    private val startOnTextStep: Boolean = false,
    private val onSave: (Bitmap) -> Unit
) : Dialog(context, android.R.style.Theme_Material_NoActionBar) {

    private lateinit var canvasView: EraseView
    private lateinit var rootContainer: LinearLayout
    private lateinit var palette: ThemeManager.Palette
    private var currentFontName = "Poppins"
    private var currentCaption = initialCaption

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        palette = ThemeManager.palette(context)

        canvasView = EraseView(context, trim(cutout)).apply {
            caption = currentCaption
            val (tf, scale) = FontManager.editorTypeface(context, currentFontName)
            captionTypeface = tf
            captionScale = scale
            refresh()
        }

        rootContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeManager.blobBackground(palette)
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        setContentView(rootContainer)
        window?.setLayout(-1, -1)

        val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window?.insetsController?.setSystemBarsAppearance(if (palette.isDark) 0 else lightBars, lightBars)

        if (startOnTextStep) showTextStep() else showCutoutStep()
    }

    private fun dp(value: Int) = ThemeManager.dp(context, value)

    private fun uiText(value: String, size: Float, color: Int = palette.ink, bold: Boolean = false) =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = FontManager.appTypeface(context, ThemeManager.selectedFontName(context), bold)
        }

    private fun headerRow(title: String, onBack: () -> Unit): LinearLayout =
        LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            val backBtn = ImageView(context).apply {
                background = ThemeManager.ripple(ThemeManager.cardDrawable(context, palette, 22), palette.accent)
                elevation = dp(3).toFloat()
                setImageDrawable(Icons.stroke(Icons.Kind.BACK, palette.ink))
                setPadding(dp(11), dp(11), dp(11), dp(11))
                contentDescription = "Back"
                setOnClickListener { onBack() }
            }
            addView(backBtn, LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(uiText(title, 22f, palette.ink, true).apply {
                setPadding(dp(14), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }

    private fun pillButton(label: String, bg: Int, fg: Int, onClick: () -> Unit) =
        uiText(label, 16f, fg, true).apply {
            gravity = Gravity.CENTER
            background = ThemeManager.ripple(ThemeManager.pillDrawable(context, bg, 27), palette.accent)
            elevation = dp(4).toFloat()
            setOnClickListener { onClick() }
        }

    /** Step 1: Cutout refinement (Erase / Restore / Move text / Border / Colours). */
    private fun showCutoutStep() {
        rootContainer.removeAllViews()
        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(16))
        }
        page.addView(headerRow("Edit sticker") { dismiss() })

        val tip = uiText("Rub to erase", 13f, palette.muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(6))
        }
        page.addView(tip)

        // Detach canvasView if previously attached
        (canvasView.parent as? LinearLayout)?.removeView(canvasView)
        val canvasCard = LinearLayout(context).apply {
            background = ThemeManager.cardDrawable(context, palette, 22)
            elevation = dp(3).toFloat()
            setPadding(dp(12), dp(12), dp(12), dp(12))
            addView(canvasView, LinearLayout.LayoutParams(-1, -1))
        }
        page.addView(canvasCard, LinearLayout.LayoutParams(-1, 0, 1f))

        val tools = LinearLayout(context).apply { setPadding(0, dp(12), 0, dp(4)) }
        val names = listOf("Erase", "Restore", "Move text")
        val help = listOf("Rub to erase", "Rub to bring parts back", "Drag to place your text")
        val chips = names.map { uiText(it, 13f, palette.ink, true).apply { gravity = Gravity.CENTER } }
        fun select(tool: Int) {
            canvasView.tool = tool
            tip.text = help[tool]
            chips.forEachIndexed { i, chip ->
                if (i == tool) {
                    chip.setTextColor(palette.pillDarkText)
                    chip.background = ThemeManager.pillDrawable(context, palette.pillDark, 20)
                } else {
                    chip.setTextColor(palette.ink)
                    chip.background = ThemeManager.cardDrawable(context, palette, 20)
                }
            }
        }
        chips.forEachIndexed { i, chip ->
            chip.setOnClickListener { select(i) }
            tools.addView(chip, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                setMargins(dp(4), 0, dp(4), 0)
            })
        }
        select(canvasView.tool)
        page.addView(tools)

        page.addView(uiText("Brush size", 12f, palette.muted, true).apply { setPadding(dp(4), dp(8), 0, 0) })
        page.addView(SeekBar(context).apply {
            max = 50
            progress = (canvasView.brush - 6f).toInt().coerceIn(0, 50)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    canvasView.brush = value + 6f
                }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        })

        val borderRow = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(CheckBox(context).apply {
                text = "Border"
                setTextColor(palette.ink)
                typeface = FontManager.appTypeface(context, ThemeManager.selectedFontName(context), true)
                isChecked = canvasView.border
                setOnCheckedChangeListener { _, checked ->
                    canvasView.border = checked
                    canvasView.refresh()
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(uiText("Undo", 13f, palette.ink, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(8), dp(16), dp(8))
                background = ThemeManager.ripple(ThemeManager.cardDrawable(context, palette, 18), palette.accent)
                setOnClickListener { canvasView.undo() }
            })
        }
        page.addView(borderRow)

        page.addView(colourRow("Border", canvasView.borderColor) {
            canvasView.borderColor = it
            canvasView.refresh()
        })

        val actions = LinearLayout(context).apply { setPadding(0, dp(10), 0, 0) }
        actions.addView(pillButton("Cancel", palette.card, palette.ink) { dismiss() },
            LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(8) })
        actions.addView(pillButton("Add text", palette.accent, palette.onAccent) { showTextStep() },
            LinearLayout.LayoutParams(0, dp(52), 1.35f).apply { marginStart = dp(8) })
        page.addView(actions)

        rootContainer.addView(page, LinearLayout.LayoutParams(-1, -1))
    }

    /** Step 2: Dedicated Add Text & 10-font selector screen matching Editor.dc.html. */
    private fun showTextStep() {
        rootContainer.removeAllViews()
        val scroll = ScrollView(context).apply { isFillViewport = true }
        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(20))
        }
        page.addView(headerRow("Add text") { showCutoutStep() })

        // Large sticker + live text preview card
        (canvasView.parent as? LinearLayout)?.removeView(canvasView)
        val previewCard = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            background = ThemeManager.cardDrawable(context, palette, 22)
            elevation = dp(4).toFloat()
            setPadding(dp(12), dp(12), dp(12), dp(12))
            addView(canvasView, LinearLayout.LayoutParams(-1, -1))
        }
        canvasView.tool = 2 // Allow dragging text right in preview
        page.addView(previewCard, LinearLayout.LayoutParams(-1, dp(210)).apply { topMargin = dp(14) })

        val dragHint = uiText("Drag on preview to move text", 12f, palette.muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(4))
        }
        page.addView(dragHint)

        // Caption input pill
        val input = EditText(context).apply {
            this.hint = "Your text (optional)"
            setText(currentCaption)
            setTextColor(palette.ink)
            setHintTextColor(palette.muted)
            textSize = 15f
            isSingleLine = true
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = ThemeManager.cardDrawable(context, palette, 22)
            elevation = dp(2).toFloat()
            filters = arrayOf(InputFilter.LengthFilter(28))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    currentCaption = s?.toString()?.trim() ?: ""
                    canvasView.caption = currentCaption
                    canvasView.refresh()
                }
            })
        }
        page.addView(input, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        page.addView(colourRow("Text", canvasView.textColor) {
            canvasView.textColor = it
            canvasView.refresh()
        })

        // 2-column grid of all 10 fonts from SPEC.md & Editor.dc.html
        val fontLabel = uiText("Font", 14f, palette.ink, true).apply { setPadding(dp(4), dp(10), 0, dp(6)) }
        page.addView(fontLabel)

        val fontGrid = GridLayout(context).apply { columnCount = 2 }
        val fontButtons = mutableListOf<TextView>()

        fun updateFontSelection() {
            fontButtons.forEachIndexed { idx, btn ->
                val spec = FontManager.editorFonts[idx]
                val selected = spec.name == currentFontName
                btn.background = ThemeManager.cardDrawable(context, palette, 16).apply {
                    if (selected) setStroke(dp(2), palette.ink)
                }
            }
        }

        val colW = (context.resources.displayMetrics.widthPixels - dp(50)) / 2
        FontManager.editorFonts.forEachIndexed { idx, spec ->
            val (tf, scale) = FontManager.editorTypeface(context, spec.name)
            val btn = TextView(context).apply {
                text = spec.name
                textSize = (15f * scale).coerceIn(10f, 17f)
                setTextColor(palette.ink)
                typeface = tf
                gravity = Gravity.CENTER
                elevation = dp(2).toFloat()
                setOnClickListener {
                    currentFontName = spec.name
                    canvasView.captionTypeface = tf
                    canvasView.captionScale = scale
                    canvasView.refresh()
                    updateFontSelection()
                }
            }
            fontButtons.add(btn)
            fontGrid.addView(btn, GridLayout.LayoutParams().apply {
                width = colW
                height = dp(50)
                setMargins(if (idx % 2 == 1) dp(5) else 0, dp(4), if (idx % 2 == 0) dp(5) else 0, dp(4))
            })
        }
        updateFontSelection()
        page.addView(fontGrid)

        val doneBtn = pillButton("Done", palette.accent, palette.onAccent) {
            onSave(canvasView.result)
            dismiss()
        }
        page.addView(doneBtn, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(16) })

        scroll.addView(page)
        rootContainer.addView(scroll, LinearLayout.LayoutParams(-1, -1))
    }

    private fun colourRow(title: String, initial: Int, pick: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(2))
        }
        row.addView(uiText(title, 13f, palette.muted, true), LinearLayout.LayoutParams(dp(58), -2))
        val swatches = listOf("#FFFFFF", "#17130A", "#FFC928", "#FF4D8D", "#22C1F1", "#3DDC84")
        val dots = mutableListOf<View>()
        fun highlight(activeColor: Int) {
            dots.forEachIndexed { idx, v ->
                val c = Color.parseColor(swatches[idx])
                v.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c)
                    if (c == activeColor) setStroke(dp(3), palette.accent)
                    else setStroke(dp(1), palette.muted)
                }
            }
        }
        swatches.forEach { hex ->
            val c = Color.parseColor(hex)
            val dot = View(context).apply {
                contentDescription = "$title colour $hex"
                setOnClickListener {
                    pick(c)
                    highlight(c)
                }
            }
            dots.add(dot)
            row.addView(dot, LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                setMargins(dp(5), dp(2), dp(5), dp(2))
            })
        }
        highlight(initial)
        return row
    }

    /** Crops away empty space around the subject so it fills the sticker neatly. */
    private fun trim(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val line = IntArray(w)
        var left = w; var top = h; var right = -1; var bottom = -1
        for (y in 0 until h) {
            source.getPixels(line, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                if ((line[x] ushr 24) > 20) {
                    left = minOf(left, x); right = maxOf(right, x)
                    top = minOf(top, y); bottom = maxOf(bottom, y)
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
    var captionTypeface: Typeface = Typeface.DEFAULT_BOLD
    var captionScale: Float = 1f
    var tool = 0
    var borderColor = Color.WHITE
    var textColor = Color.WHITE

    private val pad = 16
    private val side = maxOf(work.width, work.height) + pad * 2
    private val offsetX = (side - work.width) / 2f
    private val offsetY = (side - work.height) / 2f
    private val history = ArrayDeque<Bitmap>()
    private val original: Bitmap = work.copy(Bitmap.Config.ARGB_8888, false)
    private var textX = 0.5f
    private var textY = 0.90f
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
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = borderColor }
            for (step in 0 until 32) {
                val angle = step * Math.PI / 16
                canvas.drawBitmap(
                    mask,
                    offsetX + (cos(angle) * 10).toFloat(),
                    offsetY + (sin(angle) * 10).toFloat(),
                    ring
                )
            }
        }
        canvas.drawBitmap(work, offsetX, offsetY, smooth)
        if (caption.isNotEmpty()) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textColor
                typeface = captionTypeface
                textAlign = Paint.Align.CENTER
                textSize = (side / 6.8f) * captionScale
            }
            val measured = fill.measureText(caption)
            if (measured > side * 0.9f) fill.textSize *= side * 0.9f / measured
            val outline = Paint(fill).apply {
                color = if (Color.luminance(textColor) < 0.2f) Color.WHITE else Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = maxOf(4f, fill.textSize / 5.8f)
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
        if (erasing) canvas.drawBitmap(work, offsetX, offsetY, smooth)
        else canvas.drawBitmap(result, 0f, 0f, smooth)
    }

    private fun stroke(x1: Float, y1: Float, x2: Float, y2: Float) {
        val paint = if (tool == 0) eraser else Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(original, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            strokeCap = Paint.Cap.ROUND
        }
        paint.strokeWidth = brush
        Canvas(work).drawLine(x1, y1, x2, y2, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        val s = scale()
        if (s <= 0f) return false
        val x = (event.x - (width - side * s) / 2) / s - offsetX
        val y = (event.y - (height - side * s) / 2) / s - offsetY
        if (tool == 2) {
            textX = ((x + offsetX) / side).coerceIn(0.1f, 0.9f)
            textY = ((y + offsetY) / side).coerceIn(0.15f, 0.96f)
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
