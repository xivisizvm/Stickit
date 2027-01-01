package com.example.stickerbridge

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import androidx.core.content.ContextCompat
import org.json.JSONObject

/**
 * Loads themes from assets/themes.json, resolves Material You on Android 12+,
 * handles Light / Dark / System mode, and provides styling helpers for Stickit 2.0.0.
 */
object ThemeManager {
    private const val PREFS = "stickit_theme"
    private const val KEY_THEME = "theme_name"
    private const val KEY_FONT = "app_font"
    private const val KEY_DARK_MODE = "dark_mode" // "System", "Light", "Dark"
    private const val KEY_DEFAULT_EXPORT = "default_export" // "Both", "WhatsApp", "Instagram"

    data class ThemeDef(
        val name: String,
        val accent: Int,
        val onAccent: Int,
        val bgStart: Int,
        val bgEnd: Int,
        val dynamic: Boolean = false,
        val minAndroid: Int = 0,
        val fallback: String = "Stickit"
    )

    data class Palette(
        val name: String,
        val accent: Int,
        val onAccent: Int,
        val bg: Int,
        val blob: Int,
        val card: Int,
        val cardStroke: Int,
        val ink: Int,
        val muted: Int,
        val dotOff: Int,
        val pillDark: Int,
        val pillDarkText: Int,
        val dashedBorder: Int,
        val tabBar: Int,
        val isDark: Boolean
    )

    private var cachedThemes: List<ThemeDef>? = null

    fun themes(context: Context): List<ThemeDef> {
        cachedThemes?.let { return it }
        val parsed = mutableListOf<ThemeDef>()
        try {
            val raw = context.assets.open("themes.json").bufferedReader().use { it.readText() }
            val array = JSONObject(raw).getJSONArray("themes")
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                val isDynamic = o.optBoolean("dynamic", false)
                if (isDynamic) {
                    parsed.add(
                        ThemeDef(
                            name = o.getString("name"),
                            accent = Color.parseColor("#6750A4"),
                            onAccent = Color.WHITE,
                            bgStart = Color.parseColor("#EADDFF"),
                            bgEnd = Color.parseColor("#EADDFF"),
                            dynamic = true,
                            minAndroid = o.optInt("minAndroid", 12),
                            fallback = o.optString("fallback", "Stickit")
                        )
                    )
                } else {
                    val accent = Color.parseColor(o.getString("accent"))
                    val onAccent = if (o.has("onAccent")) {
                        Color.parseColor(o.getString("onAccent"))
                    } else {
                        if (Color.luminance(accent) > 0.55f) Color.parseColor("#17130A") else Color.WHITE
                    }
                    parsed.add(
                        ThemeDef(
                            name = o.getString("name"),
                            accent = accent,
                            onAccent = onAccent,
                            bgStart = Color.parseColor(o.getString("bgStart")),
                            bgEnd = Color.parseColor(o.optString("bgEnd", o.getString("bgStart")))
                        )
                    )
                }
            }
        } catch (_: Exception) {
            parsed.add(
                ThemeDef(
                    name = "Stickit",
                    accent = Color.parseColor("#FFC928"),
                    onAccent = Color.parseColor("#17130A"),
                    bgStart = Color.parseColor("#FFF1B8"),
                    bgEnd = Color.parseColor("#FFF1B8")
                )
            )
        }
        cachedThemes = parsed
        return parsed
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun selectedThemeName(context: Context): String = prefs(context).getString(KEY_THEME, "Stickit") ?: "Stickit"
    fun setThemeName(context: Context, name: String) {
        prefs(context).edit().putString(KEY_THEME, name).apply()
    }

    fun selectedFontName(context: Context): String = prefs(context).getString(KEY_FONT, "Poppins") ?: "Poppins"
    fun setFontName(context: Context, name: String) {
        prefs(context).edit().putString(KEY_FONT, name).apply()
    }

    fun darkMode(context: Context): String = prefs(context).getString(KEY_DARK_MODE, "System") ?: "System"
    fun setDarkMode(context: Context, mode: String) {
        prefs(context).edit().putString(KEY_DARK_MODE, mode).apply()
    }

    fun defaultExport(context: Context): String = prefs(context).getString(KEY_DEFAULT_EXPORT, "Both") ?: "Both"
    fun setDefaultExport(context: Context, mode: String) {
        prefs(context).edit().putString(KEY_DEFAULT_EXPORT, mode).apply()
    }

    fun isDarkActive(context: Context): Boolean = when (darkMode(context)) {
        "Dark" -> true
        "Light" -> false
        else -> {
            val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            uiMode == Configuration.UI_MODE_NIGHT_YES
        }
    }

    fun previewSwatch(context: Context, def: ThemeDef): Triple<Int, Int, Int> {
        return if (def.dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val accent = ContextCompat.getColor(context, android.R.color.system_accent1_600)
            val onAccent = if (Color.luminance(accent) > 0.5f) Color.parseColor("#17130A") else Color.WHITE
            val bg = ContextCompat.getColor(context, android.R.color.system_accent1_100)
            Triple(accent, onAccent, bg)
        } else {
            Triple(def.accent, def.onAccent, def.bgStart)
        }
    }

    fun palette(context: Context, overrideThemeName: String? = null): Palette {
        val list = themes(context)
        val wanted = overrideThemeName ?: selectedThemeName(context)
        val base = list.find { it.name == wanted } ?: list.first()
        val resolved = if (base.dynamic && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            list.find { it.name == base.fallback } ?: list.first()
        } else {
            base
        }

        val dark = isDarkActive(context)
        val accent: Int
        val onAccent: Int
        val lightBg: Int
        if (resolved.dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            accent = ContextCompat.getColor(context, if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
            onAccent = if (Color.luminance(accent) > 0.45f) Color.parseColor("#17130A") else Color.WHITE
            lightBg = ContextCompat.getColor(context, android.R.color.system_accent1_50)
        } else {
            accent = resolved.accent
            onAccent = resolved.onAccent
            lightBg = resolved.bgStart
        }

        return if (dark) {
            val bg = blend(Color.parseColor("#14120E"), accent, 0.06f)
            val card = blend(Color.parseColor("#211E17"), accent, 0.05f)
            Palette(
                name = base.name,
                accent = accent,
                onAccent = onAccent,
                bg = bg,
                blob = adjustAlpha(accent, 0.14f),
                card = card,
                cardStroke = Color.argb(38, 255, 255, 255),
                ink = Color.parseColor("#F8F4E8"),
                muted = Color.parseColor("#B8B09A"),
                dotOff = Color.argb(56, 255, 255, 255),
                pillDark = Color.parseColor("#F8F4E8"),
                pillDarkText = Color.parseColor("#17130A"),
                dashedBorder = adjustAlpha(accent, 0.55f),
                tabBar = blend(Color.parseColor("#1F1C15"), accent, 0.04f),
                isDark = true
            )
        } else {
            val isStickit = resolved.name == "Stickit"
            val card = if (isStickit) Color.parseColor("#FFF8E1") else blend(Color.WHITE, lightBg, 0.28f)
            val blob = if (isStickit) Color.argb(140, 255, 229, 138) else adjustAlpha(accent, 0.14f)
            Palette(
                name = base.name,
                accent = accent,
                onAccent = onAccent,
                bg = lightBg,
                blob = blob,
                card = card,
                cardStroke = Color.WHITE,
                ink = Color.parseColor("#17130A"),
                muted = Color.parseColor("#5A5242"),
                dotOff = if (isStickit) Color.parseColor("#DDD2A8") else adjustAlpha(accent, 0.22f),
                pillDark = Color.parseColor("#17130A"),
                pillDarkText = Color.WHITE,
                dashedBorder = if (isStickit) Color.parseColor("#B79A45") else adjustAlpha(accent, 0.5f),
                tabBar = card,
                isDark = false
            )
        }
    }

    fun blend(c1: Int, c2: Int, ratio: Float): Int {
        val inv = 1f - ratio
        val r = (Color.red(c1) * inv + Color.red(c2) * ratio).toInt()
        val g = (Color.green(c1) * inv + Color.green(c2) * ratio).toInt()
        val b = (Color.blue(c1) * inv + Color.blue(c2) * ratio).toInt()
        return Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    fun adjustAlpha(color: Int, alpha: Float): Int =
        Color.argb((alpha * 255).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    fun dp(context: Context, value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    fun cardDrawable(context: Context, p: Palette, radiusDp: Int = 20): GradientDrawable =
        GradientDrawable().apply {
            setColor(p.card)
            cornerRadius = dp(context, radiusDp).toFloat()
            setStroke(maxOf(1, (1.5f * context.resources.displayMetrics.density).toInt()), p.cardStroke)
        }

    fun pillDrawable(context: Context, color: Int, radiusDp: Int = 27, strokeColor: Int = 0, strokeDp: Float = 0f): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(context, radiusDp).toFloat()
            if (strokeColor != 0 && strokeDp > 0f) {
                setStroke(maxOf(1, (strokeDp * context.resources.displayMetrics.density).toInt()), strokeColor)
            }
        }

    fun dashedCardDrawable(context: Context, p: Palette, radiusDp: Int = 22): GradientDrawable =
        GradientDrawable().apply {
            setColor(p.card)
            cornerRadius = dp(context, radiusDp).toFloat()
            setStroke(
                dp(context, 2),
                p.dashedBorder,
                dp(context, 8).toFloat(),
                dp(context, 6).toFloat()
            )
        }

    fun ripple(shape: Drawable?, accent: Int): RippleDrawable {
        val mask = if (shape == null) ColorDrawable(Color.WHITE) else null
        return RippleDrawable(ColorStateList.valueOf(adjustAlpha(accent, 0.25f)), shape, mask)
    }

    /** Soft background with the two translucent decorative blobs shown in the 2.0.0 design screens. */
    fun blobBackground(p: Palette): Drawable = object : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val oval = RectF()

        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            paint.color = p.bg
            canvas.drawRect(bounds, paint)

            paint.color = p.blob
            // Top-right soft organic oval
            canvas.save()
            oval.set(w * 0.62f, h * 0.11f, w * 1.18f, h * 0.30f)
            canvas.rotate(-10f, oval.centerX(), oval.centerY())
            canvas.drawOval(oval, paint)
            canvas.restore()

            // Bottom-left soft organic oval
            canvas.save()
            oval.set(-w * 0.20f, h * 0.68f, w * 0.44f, h * 0.90f)
            canvas.rotate(12f, oval.centerX(), oval.centerY())
            canvas.drawOval(oval, paint)
            canvas.restore()
        }

        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        @Deprecated("Required by Drawable")
        override fun getOpacity() = PixelFormat.OPAQUE
    }
}
