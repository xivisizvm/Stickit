package com.example.stickerbridge

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.*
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
    private var current: File? = null

    private val picker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) makeSticker(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }
        preview = ImageView(this)
        status = TextView(this)
        box.addView(preview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 700))
        box.addView(status)
        fun button(label: String, action: () -> Unit) = box.addView(Button(this).apply {
            text = label
            setOnClickListener {
                try { action() } catch (e: Exception) { say(e.message ?: "Something went wrong") }
            }
        })
        button("Make sticker from photo") {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        button("Add pack to WhatsApp") { addToWhatsApp() }
        button("Add to Instagram Story") { addToStory() }
        button("Copy for Instagram DM") { copy() }
        button("Save for Instagram sticker maker") { saveToGallery() }
        setContentView(ScrollView(this).apply { addView(box) })
        show(StickerStore.list(this).lastOrNull())
    }

    private fun say(text: String) { status.text = text }

    private fun show(file: File?) {
        current = file
        if (file != null) preview.setImageBitmap(BitmapFactory.decodeFile(StickerStore.png(file).path))
        say("${StickerStore.list(this).size} sticker(s) saved. WhatsApp needs at least 3.")
    }

    private fun makeSticker(uri: Uri) {
        say("Cutting out...")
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
                    else try { show(StickerStore.save(this, cutout)) }
                    catch (e: Exception) { say(e.message ?: "Could not save") }
                }
                .addOnFailureListener {
                    say("Cutout failed. The model may still be downloading, so try again shortly. ${it.message}")
                }
                .addOnCompleteListener { segmenter.close() }
        } catch (e: Exception) {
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
