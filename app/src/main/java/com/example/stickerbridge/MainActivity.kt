package com.example.stickerbridge

import android.app.AlertDialog
import android.view.WindowInsetsController
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.PixelFormat
import android.graphics.Paint
import android.graphics.ColorFilter
import android.graphics.Canvas
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.WindowInsets
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.GridLayout
import android.widget.ProgressBar
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private lateinit var grid: GridLayout
    private lateinit var spinner: ProgressBar
    private var current: File? = null

    private val ink = Color.parseColor("#F7F3E6")
    private val dark = Color.parseColor("#14110A")
    private val muted = Color.parseColor("#A8A08A")
    private val accent = Color.parseColor("#FFD43B")
    private val black = Color.parseColor("#0C0B08")

    private lateinit var total: TextView
    private lateinit var caption: TextView
    private lateinit var dots: ImageView

    private val picker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) makeSticker(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = column()

        // Hero: yellow fading into black
        val hero = column().apply {
            setPadding(dp(22), dp(18), dp(22), dp(8))
            background = GradientDrawable().apply {
                orientation = GradientDrawable.Orientation.TOP_BOTTOM
                setColors(
                    intArrayOf(Color.parseColor("#FFE98F"), Color.parseColor("#F5C21B"), Color.parseColor("#5C4500"), black),
                    floatArrayOf(0f, 0.42f, 0.75f, 1f)
                )
            }
        }
        page.addView(hero)

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("Stickit", 24f, dark, true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(label("S", 16f, accent, true).apply {
            gravity = Gravity.CENTER
            background = circle(dark)
        }, LinearLayout.LayoutParams(dp(38), dp(38)))
        hero.addView(header)
        hero.addView(line(0x33000000), row(14, dp(1)))

        hero.addView(label("My sticker studio", 17f, dark), row(16))
        val figure = LinearLayout(this)
        total = label("0", 112f, dark).apply {
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            includeFontPadding = false
        }
        figure.addView(total)
        figure.addView(label("+", 24f, dark, true).apply {
            gravity = Gravity.CENTER
            background = circle(accent).apply { setStroke(dp(2), dark) }
            contentDescription = "New sticker"
            setOnClickListener { pick() }
        }, LinearLayout.LayoutParams(dp(52), dp(52)).apply { marginStart = dp(12); topMargin = dp(8) })
        hero.addView(figure, row(4))
        caption = label("", 16f, dark, true)
        hero.addView(caption, row(4))

        preview = ImageView(this).apply {
            background = rounded(Color.parseColor("#B30C0B08"), 24, 0x40FFD43B)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        hero.addView(preview, row(22, dp(260)))

        // Black body
        val body = column().apply { setPadding(dp(22), 0, dp(22), dp(32)) }
        page.addView(body)

        spinner = ProgressBar(this).apply {
            visibility = View.GONE
            indeterminateTintList = ColorStateList.valueOf(accent)
        }
        body.addView(spinner, row(8))
        status = label("", 14f, muted).apply { gravity = Gravity.CENTER }
        body.addView(status, row(6))

        val new = label("New sticker", 16f, dark, true).apply {
            gravity = Gravity.CENTER
            background = ripple(rounded(accent, 30, 0))
            setOnClickListener { pick() }
        }
        body.addView(new, row(12, dp(56)))

        body.addView(label("My stickers", 19f, ink), row(30))
        body.addView(label("Tap to select, hold to delete", 13f, muted), row(2))
        grid = GridLayout(this).apply { columnCount = 4 }
        body.addView(grid, row(12))

        body.addView(label("Send to", 19f, ink), row(22))
        dots = entry(body, "WhatsApp", "Add your sticker pack") { addToWhatsApp() }
        entry(body, "Story", "Open it in Instagram Stories") { addToStory() }.setImageDrawable(Dots(18, accent))
        entry(body, "DM", "Copy it, then paste (beta)") { copy() }.setImageDrawable(Dots(12, accent))
        entry(body, "Save", "For Instagram's sticker maker") { saveToGallery() }.setImageDrawable(Dots(6, accent))
        body.addView(line(0x26FFFFFF), row(0, dp(1)))

        val scroll = ScrollView(this).apply {
            setBackgroundColor(black)
            addView(page)
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        setContentView(scroll)
        val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(0, lightBars)

        show(StickerStore.list(this).lastOrNull())
        if (savedInstanceState == null && intent?.action == Intent.ACTION_SEND) {
            @Suppress("DEPRECATION")
            val shared = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            if (shared != null) makeSticker(shared)
        }
    }

    private fun pick() {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun circle(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    private fun rounded(color: Int, radius: Int, edge: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (edge != 0) setStroke(dp(1), edge)
    }

    private fun ripple(shape: Drawable?): RippleDrawable {
        val mask = if (shape == null) ColorDrawable(Color.WHITE) else null
        return RippleDrawable(ColorStateList.valueOf(0x40FFD43B), shape, mask)
    }

    private fun line(color: Int) = View(this).apply { setBackgroundColor(color) }

    /** A list row: dot grid, title, description and arrow. Returns the dot grid. */
    private fun entry(
        parent: LinearLayout,
        title: String,
        detail: String,
        action: () -> Unit
    ): ImageView {
        parent.addView(line(0x26FFFFFF), row(12, dp(1)))
        val item = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(18), 0, dp(6))
            background = ripple(null)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                try { action() } catch (e: Exception) { say(e.message ?: "Something went wrong") }
            }
        }
        val icon = ImageView(this)
        item.addView(icon, LinearLayout.LayoutParams(dp(54), dp(54)))
        val words = column()
        words.addView(label(title, 30f, ink))
        words.addView(label(detail, 13f, muted))
        item.addView(words, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(20) })
        item.addView(label("\u203A", 26f, accent))
        parent.addView(item)
        return icon
    }

    private fun row(top: Int, height: Int = LinearLayout.LayoutParams.WRAP_CONTENT) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height).apply {
            topMargin = dp(top)
        }

    private fun say(message: String) { status.text = message }

    private fun show(file: File?) {
        current = file
        val all = StickerStore.list(this)
        if (file != null) preview.setImageBitmap(BitmapFactory.decodeFile(StickerStore.png(file).path))
        else preview.setImageDrawable(null)

        grid.removeAllViews()
        if (all.isEmpty()) grid.addView(label("Nothing here yet", 14f, muted))
        val cell = (resources.displayMetrics.widthPixels - dp(84)) / 4
        all.asReversed().forEach { sticker ->
            val thumb = ImageView(this).apply {
                background = rounded(Color.parseColor("#1A1811"), 18, 0x26FFFFFF).apply {
                    if (sticker == file) setStroke(dp(3), accent)
                }
                setPadding(dp(8), dp(8), dp(8), dp(8))
                setImageBitmap(BitmapFactory.decodeFile(StickerStore.png(sticker).path))
                setOnClickListener { show(sticker) }
                setOnLongClickListener { confirmDelete(sticker); true }
            }
            grid.addView(thumb, GridLayout.LayoutParams().apply {
                width = cell
                height = cell
                setMargins(0, 0, dp(10), dp(10))
            })
        }

        total.text = all.size.toString()
        caption.text = when {
            all.size < 3 -> "Make ${3 - all.size} more to unlock WhatsApp."
            else -> "Your WhatsApp pack is ready."
        }
        dots.setImageDrawable(Dots(all.size, accent))
        say("${all.size} of ${StickerStore.MAX} stickers")
    }

    private fun confirmDelete(sticker: File) {
        AlertDialog.Builder(this)
            .setTitle("Delete this sticker?")
            .setMessage("A WhatsApp pack needs at least 3 stickers.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                StickerStore.png(sticker).delete()
                sticker.delete()
                getSharedPreferences("s", 0).edit().putInt("v", StickerStore.version(this) + 1).apply()
                show(StickerStore.list(this).lastOrNull())
            }
            .show()
    }

    private fun makeSticker(uri: Uri) {
        say("Cutting out...")
        spinner.visibility = View.VISIBLE
        try {
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val scale = minOf(1f, 1536f / maxOf(info.size.width, info.size.height))
                d.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            }
            val segmenter = SubjectSegmentation.getClient(
                SubjectSegmenterOptions.Builder().enableForegroundBitmap().build()
            )
            segmenter.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { result ->
                    val cutout = result.foregroundBitmap
                    if (cutout == null) say("No subject found. Try another photo.")
                    else StickerEditor(this, cutout) { edited ->
                        try {
                            show(StickerStore.save(this, edited))
                            preview.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        } catch (e: Exception) { say(e.message ?: "Could not save") }
                    }.show()
                }
                .addOnFailureListener {
                    say("Cutout failed. The model may still be downloading, so try again shortly. ${it.message}")
                }
                .addOnCompleteListener {
                    spinner.visibility = View.GONE
                    segmenter.close()
                }
        } catch (e: Exception) {
            spinner.visibility = View.GONE
            say("Could not open photo: ${e.message}")
        }
    }

    private fun pngUri(): Uri {
        val file = checkNotNull(current) { "Make a sticker first" }
        return FileProvider.getUriForFile(this, "$packageName.files", StickerStore.png(file))
    }

    private fun addToWhatsApp() {
        check(StickerStore.list(this).size >= 3) { "Make at least 3 stickers first" }
        val intent = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK")
            .putExtra("sticker_pack_id", StickerProvider.PACK_ID)
            .putExtra("sticker_pack_authority", "$packageName.stickers")
            .putExtra("sticker_pack_name", getString(R.string.app_name))
        startActivityForResult(intent, 1)
    }

    private fun addToStory() {
        val appId = getString(R.string.meta_app_id)
        check(appId.isNotEmpty()) { "Add your Meta app ID in strings.xml first" }
        val uri = pngUri()
        val intent = Intent("com.instagram.share.ADD_TO_STORY")
            .setPackage("com.instagram.android")
            .setType("image/png")
            .putExtra("source_application", appId)
            .putExtra("interactive_asset_uri", uri)
            .putExtra("top_background_color", "#222222")
            .putExtra("bottom_background_color", "#222222")
        grantUriPermission("com.instagram.android", uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(intent)
    }

    private fun copy() {
        val clip = ClipData.newUri(contentResolver, "sticker", pngUri())
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        say("Copied. Open an Instagram DM, long-press the message box and look for Paste.")
    }

    private fun saveToGallery() {
        val file = checkNotNull(current) { "Make a sticker first" }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, file.nameWithoutExtension + ".png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/StickerBridge")
        }
        val target = checkNotNull(contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        checkNotNull(contentResolver.openOutputStream(target)).use { out ->
            StickerStore.png(file).inputStream().use { it.copyTo(out) }
        }
        say("Saved to Pictures/StickerBridge. Now pick it in Instagram's sticker maker.")
    }

    @Deprecated("Kept simple for the starter")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1 && resultCode != RESULT_OK) {
            say(data?.getStringExtra("validation_error") ?: "WhatsApp did not add the pack.")
        }
    }
}

/** A 6 x 5 grid of dots with the first `filled` ones lit. */
private class Dots(private val filled: Int, private val tint: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val stepX = bounds.width() / 5f
        val stepY = bounds.height() / 6f
        for (i in 0 until 30) {
            paint.color = if (i < filled) tint else 0x33FFFFFF
            canvas.drawCircle(
                bounds.left + stepX * (i % 5 + 0.5f),
                bounds.top + stepY * (i / 5 + 0.5f),
                minOf(stepX, stepY) * 0.3f, paint
            )
        }
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Required by Drawable")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
