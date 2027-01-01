package com.example.stickerbridge

import android.content.Context
import android.graphics.Typeface
import java.util.concurrent.ConcurrentHashMap

/**
 * Loads app UI fonts (4) and sticker editor fonts (10).
 * Checks `assets/fonts/<slug>.ttf` first for bundled Google Fonts and falls back
 * gracefully to styled Android system typefaces so every option renders offline.
 */
object FontManager {
    data class FontSpec(
        val name: String,
        val slug: String,
        val fallbackFamily: String,
        val fallbackStyle: Int = Typeface.NORMAL,
        val scaleFactor: Float = 1f
    )

    val appFonts = listOf(
        FontSpec("Poppins", "poppins", "sans-serif-medium", Typeface.NORMAL),
        FontSpec("Nunito", "nunito", "sans-serif", Typeface.NORMAL),
        FontSpec("Space Grotesk", "space_grotesk", "sans-serif-condensed", Typeface.NORMAL),
        FontSpec("System", "system", "sans-serif", Typeface.NORMAL)
    )

    val editorFonts = listOf(
        FontSpec("Poppins", "poppins", "sans-serif-medium", Typeface.BOLD),
        FontSpec("Anton", "anton", "sans-serif-condensed", Typeface.BOLD, 1.08f),
        FontSpec("Bangers", "bangers", "sans-serif-black", Typeface.BOLD_ITALIC, 1.05f),
        FontSpec("Lobster", "lobster", "cursive", Typeface.BOLD, 1.02f),
        FontSpec("Pacifico", "pacifico", "cursive", Typeface.NORMAL, 1.0f),
        FontSpec("Caveat", "caveat", "cursive", Typeface.BOLD, 1.12f),
        FontSpec("Comic Neue", "comic_neue", "casual", Typeface.BOLD, 1.0f),
        FontSpec("Permanent Marker", "permanent_marker", "casual", Typeface.BOLD_ITALIC, 0.96f),
        FontSpec("Press Start 2P", "press_start_2p", "monospace", Typeface.BOLD, 0.62f),
        FontSpec("Manjari", "manjari", "sans-serif-light", Typeface.BOLD, 1.0f)
    )

    private val cache = ConcurrentHashMap<String, Typeface>()

    fun typeface(context: Context, spec: FontSpec, bold: Boolean = false): Typeface {
        val key = "${spec.slug}_$bold"
        cache[key]?.let { return it }

        val loaded = tryLoadAsset(context, spec, bold)
            ?: Typeface.create(
                spec.fallbackFamily,
                when {
                    bold && spec.fallbackStyle == Typeface.ITALIC -> Typeface.BOLD_ITALIC
                    bold && spec.fallbackStyle == Typeface.NORMAL -> Typeface.BOLD
                    else -> spec.fallbackStyle
                }
            )
        cache[key] = loaded
        return loaded
    }

    private fun tryLoadAsset(context: Context, spec: FontSpec, bold: Boolean): Typeface? {
        if (spec.slug == "system") return null
        val candidates = if (bold) {
            listOf("fonts/${spec.slug}_bold.ttf", "fonts/${spec.slug}.ttf")
        } else {
            listOf("fonts/${spec.slug}_regular.ttf", "fonts/${spec.slug}.ttf")
        }
        for (path in candidates) {
            try {
                return Typeface.createFromAsset(context.assets, path)
            } catch (_: Exception) {
                // Fall through to next candidate or system fallback
            }
        }
        return null
    }

    fun appTypeface(context: Context, fontName: String, bold: Boolean = false): Typeface {
        val spec = appFonts.find { it.name == fontName } ?: appFonts.first()
        return typeface(context, spec, bold)
    }

    fun editorTypeface(context: Context, fontName: String): Pair<Typeface, Float> {
        val spec = editorFonts.find { it.name == fontName } ?: editorFonts.first()
        return typeface(context, spec, bold = false) to spec.scaleFactor
    }
}
