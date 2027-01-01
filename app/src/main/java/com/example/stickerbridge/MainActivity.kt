package com.example.stickerbridge

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions

class MainActivity : ComponentActivity() {
    private enum class Tab { WORKBENCH, EXPLORE, MY_STICKERS, PROFILE }
    private enum class Screen { LOGIN, TABS, PACK, EXPORT, SETTINGS, THEMES, SUPPORT }
    private enum class MyStickersSegment { PACKS, ALL, FAVOURITES }

    private data class ExploreTemplate(
        val title: String,
        val category: String,
        val label: String,
        val colorStart: Int,
        val colorEnd: Int,
        val accentText: Int
    )

    private val exploreTemplates = listOf(
        ExploreTemplate("Bold Greeting", "Memes", "HELLO", Color.parseColor("#FFE082"), Color.parseColor("#FFC928"), Color.parseColor("#17130A")),
        ExploreTemplate("Fresh Mood", "Memes", "MOOD", Color.parseColor("#D5C6FF"), Color.parseColor("#A58BFF"), Color.parseColor("#17130A")),
        ExploreTemplate("Snack Time", "Food", "SNACK", Color.parseColor("#FFD2B8"), Color.parseColor("#FF9E75"), Color.parseColor("#17130A")),
        ExploreTemplate("Coffee First", "Food", "BREW", Color.parseColor("#E8D5C4"), Color.parseColor("#C7A78A"), Color.parseColor("#17130A")),
        ExploreTemplate("Paw Tag", "Animals", "PET CLUB", Color.parseColor("#BDF0E6"), Color.parseColor("#6DD3BF"), Color.parseColor("#17130A")),
        ExploreTemplate("Calm Note", "Animals", "CHILL", Color.parseColor("#CDECC5"), Color.parseColor("#8AC97C"), Color.parseColor("#17130A")),
        ExploreTemplate("OK Badge", "Memes", "OK!", Color.parseColor("#BFD9FF"), Color.parseColor("#6FA7FF"), Color.parseColor("#17130A")),
        ExploreTemplate("Yum Stamp", "Food", "YUM", Color.parseColor("#FFC8DD"), Color.parseColor("#FF8FB8"), Color.parseColor("#17130A")),
        ExploreTemplate("Sparkle", "Memes", "GG", Color.parseColor("#DDE1E8"), Color.parseColor("#B5BDC9"), Color.parseColor("#17130A"))
    )

    private lateinit var rootFrame: FrameLayout
    private lateinit var palette: ThemeManager.Palette
    private var currentScreen = Screen.TABS
    private var backStack = ArrayDeque<Screen>()
    private var currentTab = Tab.WORKBENCH
    private var myStickersSegment = MyStickersSegment.PACKS
    private var exploreCategory = "All"
    private var exploreQuery = ""
    private var activePackId: String = StickerStore.DEFAULT_PACK_ID
    private var activeSticker: StickerStore.StickerItem? = null
    private var exportMode: String = "Both"
    private var busyCuttingOut = false
    private var startupPopupChecked = false
    private var supportAmount = "₹50+"

    private val picker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) makeSticker(uri)
    }

    private val restorePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val count = DriveBackupManager.restoreFromUri(this, uri)
                toast("Restored $count files.")
                render()
            } catch (e: Exception) {
                toast("Restore failed: ${e.message}")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = ThemeManager.palette(this)
        exportMode = ThemeManager.defaultExport(this)

        rootFrame = FrameLayout(this).apply {
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        setContentView(rootFrame)
        applySystemBars()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (backStack.isNotEmpty()) {
                    currentScreen = backStack.removeLast()
                    render()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        // Handle shared image intent from another app
        val sharedUri = if (savedInstanceState == null && intent?.action == Intent.ACTION_SEND) {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        } else null

        currentScreen = if (sharedUri != null) {
            Screen.TABS
        } else if (AuthManager.shouldShowLoginOnStart(this)) {
            Screen.LOGIN
        } else {
            Screen.TABS
        }
        render()

        if (sharedUri != null) {
            makeSticker(sharedUri)
        } else if (currentScreen == Screen.TABS) {
            runStartupPopups()
        }
    }

    private fun applySystemBars() {
        val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (palette.isDark) 0 else lightBars, lightBars)
    }

    private fun navigateTo(screen: Screen, pushBack: Boolean = true) {
        if (pushBack && currentScreen != screen) {
            backStack.addLast(currentScreen)
        }
        currentScreen = screen
        render()
    }

    private fun goBack() {
        if (backStack.isNotEmpty()) {
            currentScreen = backStack.removeLast()
        } else {
            currentScreen = Screen.TABS
        }
        render()
    }

    private fun render() {
        palette = ThemeManager.palette(this)
        applySystemBars()
        rootFrame.background = ThemeManager.blobBackground(palette)
        rootFrame.removeAllViews()

        val view = when (currentScreen) {
            Screen.LOGIN -> buildLoginScreen()
            Screen.TABS -> buildTabShell()
            Screen.PACK -> buildPackScreen(activePackId)
            Screen.EXPORT -> buildExportScreen()
            Screen.SETTINGS -> buildSettingsScreen()
            Screen.THEMES -> buildThemesScreen()
            Screen.SUPPORT -> buildSupportScreen()
        }
        rootFrame.addView(view, FrameLayout.LayoutParams(-1, -1))
    }

    // -------------------------------------------------------------------------
    // Startup Pop-ups (Strictly max 1 per app open; Update > Announcement > Support)
    // -------------------------------------------------------------------------

    private fun runStartupPopups() {
        if (startupPopupChecked) return
        startupPopupChecked = true
        UpdateChecker.check(this) { result ->
            if (isFinishing || isDestroyed) return@check
            when (result) {
                is UpdateChecker.CheckResult.UpdateAvailable -> showUpdateDialog(result)
                is UpdateChecker.CheckResult.Announcement -> showAnnouncementDialog(result)
                UpdateChecker.CheckResult.None -> {
                    // Per SPEC.md: Support pop-up only for signed-in users, after update check
                    if (AuthManager.shouldShowSupportPopup(this)) {
                        navigateTo(Screen.SUPPORT, pushBack = true)
                    }
                }
            }
        }
    }

    private fun showUpdateDialog(update: UpdateChecker.CheckResult.UpdateAvailable) {
        AlertDialog.Builder(this)
            .setTitle("Update available (${update.versionName})")
            .setMessage(update.message)
            .setNegativeButton("Later", null)
            .setPositiveButton("Update") { _, _ -> openUrl(update.url) }
            .show()
    }

    private fun showAnnouncementDialog(ann: UpdateChecker.CheckResult.Announcement) {
        UpdateChecker.markAnnouncementSeen(this, ann.id)
        AlertDialog.Builder(this)
            .setTitle("Stickit news")
            .setMessage(ann.message)
            .setPositiveButton("Got it", null)
            .show()
    }

    // -------------------------------------------------------------------------
    // Login Screen (Login.png)
    // -------------------------------------------------------------------------

    private fun buildLoginScreen(): View {
        val page = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(26), dp(32), dp(26), dp(36))
        }
        page.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1.1f))

        page.addView(logoView(96), LinearLayout.LayoutParams(dp(96), dp(96)))
        page.addView(label("Stickit", 34f, palette.ink, true).apply {
            gravity = Gravity.CENTER
        }, row(18))
        page.addView(label("Turn photos into stickers", 15f, palette.muted).apply {
            gravity = Gravity.CENTER
        }, row(6))

        page.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))

        page.addView(pillButton("Continue with Google", palette.pillDark, palette.pillDarkText) {
            handleGoogleSignInClick()
        }, row(12, dp(56)))

        val skip = label("Skip for now", 15f, palette.ink, false).apply {
            gravity = Gravity.CENTER
            paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener {
                AuthManager.markSkipped(this@MainActivity)
                backStack.clear()
                currentScreen = Screen.TABS
                currentTab = Tab.WORKBENCH
                render()
                runStartupPopups()
            }
        }
        page.addView(skip, row(12))
        return page
    }

    private fun handleGoogleSignInClick() {
        if (!AuthManager.hasOAuthConfig(this)) {
            AlertDialog.Builder(this)
                .setTitle("Google Sign-In setup")
                .setMessage(
                    "To enable live Google Sign-In and Drive backup, add your OAuth 2.0 client ID " +
                        "to strings.xml (google_oauth_client_id) with your package name " +
                        "($packageName) and release SHA-1."
                )
                .setPositiveButton("Got it", null)
                .show()
            return
        }
        toast("OAuth client configured. Connect Play Services Auth / Credential Manager to complete login.")
    }

    // -------------------------------------------------------------------------
    // Main 4-Tab Shell + Floating Pill Bottom Bar
    // -------------------------------------------------------------------------

    private fun buildTabShell(): View {
        val shell = column()
        val contentHolder = FrameLayout(this)
        val tabContent = when (currentTab) {
            Tab.WORKBENCH -> buildWorkbenchTab()
            Tab.EXPLORE -> buildExploreTab()
            Tab.MY_STICKERS -> buildMyStickersTab()
            Tab.PROFILE -> buildProfileTab()
        }
        contentHolder.addView(tabContent, FrameLayout.LayoutParams(-1, -1))
        shell.addView(contentHolder, LinearLayout.LayoutParams(-1, 0, 1f))
        shell.addView(buildBottomTabBar(), LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(12), dp(4), dp(12), dp(12))
        })
        return shell
    }

    private fun buildBottomTabBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = ThemeManager.cardDrawable(this@MainActivity, palette, 26)
            elevation = dp(8).toFloat()
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val items = listOf(
            Triple(Tab.WORKBENCH, "Workbench", Icons.Kind.HOME),
            Triple(Tab.EXPLORE, "Explore", Icons.Kind.SEARCH),
            Triple(Tab.MY_STICKERS, "My Stickers", Icons.Kind.BOOKMARK),
            Triple(Tab.PROFILE, "Profile", Icons.Kind.PERSON)
        )
        items.forEach { (tab, title, iconKind) ->
            val selected = tab == currentTab
            val fg = if (selected) palette.onAccent else palette.ink
            val item = column().apply {
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                background = if (selected) {
                    ThemeManager.pillDrawable(this@MainActivity, palette.accent, 20)
                } else {
                    ThemeManager.ripple(null, palette.accent)
                }
                addView(ImageView(this@MainActivity).apply {
                    setImageDrawable(Icons.stroke(iconKind, fg, 2.1f))
                }, LinearLayout.LayoutParams(dp(22), dp(22)))
                addView(label(title, 10.5f, fg, true).apply {
                    maxLines = 1
                    setPadding(0, dp(2), 0, 0)
                })
                setOnClickListener {
                    if (currentTab != tab) {
                        currentTab = tab
                        render()
                    }
                }
            }
            bar.addView(item, LinearLayout.LayoutParams(0, dp(56), 1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            })
        }
        return bar
    }

    // -------------------------------------------------------------------------
    // Tab 1: Workbench (Main.png)
    // -------------------------------------------------------------------------

    private fun buildWorkbenchTab(): View {
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val page = column().apply { setPadding(dp(20), dp(18), dp(20), dp(16)) }

        // Header: logo + Workbench + Gear
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(logoView(40), LinearLayout.LayoutParams(dp(40), dp(40)))
        header.addView(label("Workbench", 23f, palette.ink, true).apply {
            setPadding(dp(12), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(circleIconButton(Icons.Kind.GEAR, "Settings") {
            navigateTo(Screen.SETTINGS)
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        page.addView(header)

        // Dashed hero card
        val hero = column().apply {
            gravity = Gravity.CENTER
            background = ThemeManager.dashedCardDrawable(this@MainActivity, palette, 22)
            elevation = dp(2).toFloat()
            setPadding(dp(20), dp(26), dp(20), dp(26))
        }
        if (busyCuttingOut) {
            hero.addView(ProgressBar(this).apply {
                indeterminateTintList = ColorStateList.valueOf(palette.accent)
            }, LinearLayout.LayoutParams(dp(40), dp(40)))
            hero.addView(label("Cutting out subject...", 15f, palette.muted).apply {
                gravity = Gravity.CENTER
            }, row(12))
        } else {
            hero.addView(ImageView(this).apply {
                setImageDrawable(Icons.stroke(Icons.Kind.IMAGE, palette.ink, 2.0f))
            }, LinearLayout.LayoutParams(dp(42), dp(42)))
            hero.addView(label("Pick a photo to start", 15f, palette.muted).apply {
                gravity = Gravity.CENTER
            }, row(10))
            hero.addView(pillButton("Create sticker", palette.accent, palette.onAccent) {
                pickPhoto()
            }, LinearLayout.LayoutParams(dp(220), dp(54)).apply { topMargin = dp(16) })
        }
        page.addView(hero, row(16))

        // Export to pills
        page.addView(label("Export to", 14f, palette.ink, true), row(20))
        val modesRow = LinearLayout(this).apply { setPadding(0, dp(10), 0, 0) }
        listOf("Both", "WhatsApp", "Instagram").forEach { mode ->
            val selected = mode == exportMode
            val pill = label(mode, 13f, if (selected) palette.pillDarkText else palette.ink, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(18), 0, dp(18), 0)
                background = if (selected) {
                    ThemeManager.pillDrawable(this@MainActivity, palette.pillDark, 22)
                } else {
                    ThemeManager.cardDrawable(this@MainActivity, palette, 22)
                }
                elevation = dp(2).toFloat()
                setOnClickListener {
                    exportMode = mode
                    ThemeManager.setDefaultExport(this@MainActivity, mode)
                    render()
                }
            }
            modesRow.addView(pill, LinearLayout.LayoutParams(-2, dp(42)).apply { marginEnd = dp(8) })
        }
        page.addView(modesRow)

        // Recent 3-column grid
        page.addView(label("Recent", 14f, palette.ink, true), row(20))
        val recent = StickerStore.recent(this, 3)
        val recentRow = LinearLayout(this).apply { setPadding(0, dp(10), 0, 0) }
        for (i in 0 until 3) {
            val item = recent.getOrNull(i)
            val card = stickerTile(item, dp(106)) {
                if (item != null) openExport(item) else pickPhoto()
            }
            recentRow.addView(card, LinearLayout.LayoutParams(0, dp(106), 1f).apply {
                marginStart = if (i == 0) 0 else dp(5)
                marginEnd = if (i == 2) 0 else dp(5)
            })
        }
        page.addView(recentRow)

        scroll.addView(page)
        return scroll
    }

    // -------------------------------------------------------------------------
    // Tab 2: Explore (Explore.png) — no animal art, clean starter templates
    // -------------------------------------------------------------------------

    private fun buildExploreTab(): View {
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val page = column().apply { setPadding(dp(20), dp(18), dp(20), dp(16)) }

        page.addView(label("Explore", 24f, palette.ink, true))

        val searchBox = EditText(this).apply {
            hint = "Search stickers..."
            setText(exploreQuery)
            setTextColor(palette.ink)
            setHintTextColor(palette.muted)
            textSize = 14f
            isSingleLine = true
            setPadding(dp(18), dp(12), dp(18), dp(12))
            background = ThemeManager.cardDrawable(this@MainActivity, palette, 24)
            elevation = dp(3).toFloat()
            typeface = FontManager.appTypeface(this@MainActivity, ThemeManager.selectedFontName(this@MainActivity))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    exploreQuery = s?.toString()?.trim() ?: ""
                    refreshExploreGrid(page)
                }
            })
        }
        page.addView(searchBox, row(14, dp(48)))

        val categories = listOf("All", "Animals", "Food", "Memes")
        val catRow = LinearLayout(this).apply { setPadding(0, dp(12), 0, dp(6)) }
        categories.forEach { cat ->
            val selected = cat == exploreCategory
            val chip = label(cat, 13f, if (selected) palette.pillDarkText else palette.ink, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(16), 0, dp(16), 0)
                background = if (selected) {
                    ThemeManager.pillDrawable(this@MainActivity, palette.pillDark, 22)
                } else {
                    ThemeManager.cardDrawable(this@MainActivity, palette, 22)
                }
                elevation = dp(2).toFloat()
                setOnClickListener {
                    exploreCategory = cat
                    render()
                }
            }
            catRow.addView(chip, LinearLayout.LayoutParams(-2, dp(40)).apply { marginEnd = dp(8) })
        }
        page.addView(catRow)

        val gridHolder = column().apply { tag = "explore_grid" }
        page.addView(gridHolder, row(8))
        refreshExploreGrid(page)

        page.addView(
            label("Starter templates ready for text. Add your own photos in assets later.", 11.5f, palette.muted).apply {
                gravity = Gravity.CENTER
            },
            row(14)
        )

        scroll.addView(page)
        return scroll
    }

    private fun refreshExploreGrid(page: LinearLayout) {
        val holder = page.findViewWithTag<LinearLayout>("explore_grid") ?: return
        holder.removeAllViews()
        val filtered = exploreTemplates.filter { tpl ->
            (exploreCategory == "All" || tpl.category.equals(exploreCategory, true)) &&
                (exploreQuery.isEmpty() || tpl.title.contains(exploreQuery, true) || tpl.label.contains(exploreQuery, true))
        }
        if (filtered.isEmpty()) {
            holder.addView(label("No matching templates.", 14f, palette.muted).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(32), 0, dp(32))
            })
            return
        }
        // First 6 in 2-column cards, remaining in 3-column row (matching Explore.png)
        val topRows = filtered.take(6).chunked(2)
        topRows.forEach { pair ->
            val r = LinearLayout(this)
            pair.forEachIndexed { idx, tpl ->
                r.addView(exploreCard(tpl, dp(124)), LinearLayout.LayoutParams(0, dp(124), 1f).apply {
                    marginStart = if (idx == 0) 0 else dp(5)
                    marginEnd = if (idx == 1) 0 else dp(5)
                    bottomMargin = dp(10)
                })
            }
            if (pair.size == 1) r.addView(View(this), LinearLayout.LayoutParams(0, dp(124), 1f).apply { marginStart = dp(5) })
            holder.addView(r)
        }
        val tail = filtered.drop(6).chunked(3)
        tail.forEach { trio ->
            val r = LinearLayout(this)
            for (i in 0 until 3) {
                val tpl = trio.getOrNull(i)
                if (tpl != null) {
                    r.addView(exploreCard(tpl, dp(96)), LinearLayout.LayoutParams(0, dp(96), 1f).apply {
                        marginStart = if (i == 0) 0 else dp(4)
                        marginEnd = if (i == 2) 0 else dp(4)
                        bottomMargin = dp(10)
                    })
                } else {
                    r.addView(View(this), LinearLayout.LayoutParams(0, dp(96), 1f))
                }
            }
            holder.addView(r)
        }
    }

    private fun exploreCard(tpl: ExploreTemplate, heightPx: Int): View =
        column().apply {
            gravity = Gravity.CENTER
            background = ThemeManager.cardDrawable(this@MainActivity, palette, 20)
            elevation = dp(3).toFloat()
            isClickable = true
            isFocusable = true
            setPadding(dp(12), dp(10), dp(12), dp(10))
            val badge = label(tpl.label, 16f, tpl.accentText, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(8), dp(14), dp(8))
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(tpl.colorStart, tpl.colorEnd)
                ).apply { cornerRadius = dp(16).toFloat() }
            }
            addView(badge)
            addView(label(tpl.title, 11f, palette.muted).apply { setPadding(0, dp(8), 0, 0) })
            setOnClickListener {
                val bmp = renderTemplateBitmap(tpl)
                openEditorWithBitmap(bmp, initialCaption = tpl.label, startOnTextStep = true)
            }
        }

    private fun renderTemplateBitmap(tpl: ExploreTemplate): Bitmap {
        val size = 480
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), tpl.colorStart, tpl.colorEnd, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(RectF(40f, 110f, size - 40f, size - 110f), 72f, 72f, paint)
        return bmp
    }

    // -------------------------------------------------------------------------
    // Tab 3: My Stickers (MyStickers.png)
    // -------------------------------------------------------------------------

    private fun buildMyStickersTab(): View {
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val page = column().apply { setPadding(dp(20), dp(18), dp(20), dp(16)) }

        page.addView(label("My Stickers", 24f, palette.ink, true))

        // Segmented pill (Packs | All | Favourites)
        val segBar = LinearLayout(this).apply {
            background = ThemeManager.cardDrawable(this@MainActivity, palette, 26)
            elevation = dp(3).toFloat()
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        listOf(
            MyStickersSegment.PACKS to "Packs",
            MyStickersSegment.ALL to "All",
            MyStickersSegment.FAVOURITES to "Favourites"
        ).forEach { (seg, title) ->
            val selected = seg == myStickersSegment
            val btn = label(title, 13f, if (selected) palette.pillDarkText else palette.ink, true).apply {
                gravity = Gravity.CENTER
                background = if (selected) ThemeManager.pillDrawable(this@MainActivity, palette.pillDark, 22) else null
                setOnClickListener {
                    myStickersSegment = seg
                    render()
                }
            }
            segBar.addView(btn, LinearLayout.LayoutParams(0, dp(42), 1f))
        }
        page.addView(segBar, row(14))

        when (myStickersSegment) {
            MyStickersSegment.PACKS -> {
                StickerStore.packs(this).forEach { pack ->
                    val count = StickerStore.list(this, pack.id).size
                    val card = LinearLayout(this).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        background = ThemeManager.ripple(ThemeManager.cardDrawable(this@MainActivity, palette, 20), palette.accent)
                        elevation = dp(3).toFloat()
                        setPadding(dp(16), dp(14), dp(16), dp(14))
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            activePackId = pack.id
                            navigateTo(Screen.PACK)
                        }
                        setOnLongClickListener {
                            showPackOptions(pack)
                            true
                        }
                    }
                    val badge = label(pack.number.toString(), 20f, palette.accent, true).apply {
                        gravity = Gravity.CENTER
                        background = ThemeManager.pillDrawable(this@MainActivity, palette.pillDark, 16)
                    }
                    card.addView(badge, LinearLayout.LayoutParams(dp(56), dp(56)))

                    val words = column().apply { setPadding(dp(16), 0, dp(8), 0) }
                    words.addView(label(pack.name, 16f, palette.ink, true))
                    words.addView(label("$count of ${StickerStore.MAX} stickers", 12.5f, palette.muted))
                    card.addView(words, LinearLayout.LayoutParams(0, -2, 1f))

                    card.addView(ImageView(this).apply {
                        setImageDrawable(Icons.stroke(Icons.Kind.CHEVRON_RIGHT, palette.ink))
                    }, LinearLayout.LayoutParams(dp(22), dp(22)))

                    page.addView(card, row(12))
                }
                page.addView(pillButton("+ New pack", palette.accent, palette.onAccent) {
                    val created = StickerStore.createPack(this)
                    toast("Created ${created.name}")
                    render()
                }, row(18, dp(54)))
            }
            MyStickersSegment.ALL -> {
                val items = StickerStore.listAll(this).asReversed()
                page.addView(buildStickerGrid(items, "No stickers yet. Tap Create sticker on Workbench."), row(14))
            }
            MyStickersSegment.FAVOURITES -> {
                val items = StickerStore.favourites(this)
                page.addView(buildStickerGrid(items, "Long-press any sticker to add it to Favourites."), row(14))
            }
        }

        scroll.addView(page)
        return scroll
    }

    private fun showPackOptions(pack: StickerStore.PackInfo) {
        val options = mutableListOf("Rename pack", "Add sticker to pack")
        if (pack.id != StickerStore.DEFAULT_PACK_ID) options.add("Delete pack")
        AlertDialog.Builder(this)
            .setTitle(pack.name)
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    "Rename pack" -> {
                        val input = EditText(this).apply { setText(pack.name) }
                        AlertDialog.Builder(this)
                            .setTitle("Rename pack")
                            .setView(input)
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Save") { _, _ ->
                                StickerStore.renamePack(this, pack.id, input.text.toString())
                                render()
                            }.show()
                    }
                    "Add sticker to pack" -> {
                        activePackId = pack.id
                        pickPhoto()
                    }
                    "Delete pack" -> {
                        AlertDialog.Builder(this)
                            .setTitle("Delete ${pack.name}?")
                            .setMessage("All stickers in this pack will be removed.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Delete") { _, _ ->
                                StickerStore.deletePack(this, pack.id)
                                if (activePackId == pack.id) activePackId = StickerStore.DEFAULT_PACK_ID
                                render()
                            }.show()
                    }
                }
            }.show()
    }

    // -------------------------------------------------------------------------
    // Tab 4: Profile (Profile.png)
    // -------------------------------------------------------------------------

    private fun buildProfileTab(): View {
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val page = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(18), dp(20), dp(16))
        }

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("Profile", 24f, palette.ink, true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(circleIconButton(Icons.Kind.GEAR, "Settings") {
            navigateTo(Screen.SETTINGS)
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        page.addView(header, row(0))

        // Avatar + edit badge
        val avatarBox = FrameLayout(this)
        val avatar = label(AuthManager.initial(this), 48f, palette.onAccent, true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(palette.accent)
                setStroke(dp(4), palette.cardStroke)
            }
        }
        avatarBox.addView(avatar, FrameLayout.LayoutParams(dp(120), dp(120), Gravity.CENTER))
        val editDot = ImageView(this).apply {
            background = ThemeManager.cardDrawable(this@MainActivity, palette, 20)
            elevation = dp(4).toFloat()
            setPadding(dp(9), dp(9), dp(9), dp(9))
            setImageDrawable(Icons.stroke(Icons.Kind.EDIT, palette.ink, 2f))
            setOnClickListener {
                if (AuthManager.isSignedIn(this@MainActivity)) {
                    navigateTo(Screen.SETTINGS)
                } else {
                    navigateTo(Screen.LOGIN)
                }
            }
        }
        avatarBox.addView(editDot, FrameLayout.LayoutParams(dp(38), dp(38), Gravity.BOTTOM or Gravity.END))
        page.addView(avatarBox, LinearLayout.LayoutParams(dp(126), dp(126)).apply { topMargin = dp(24) })

        val signedIn = AuthManager.isSignedIn(this)
        page.addView(label(if (signedIn) AuthManager.displayName(this) else "Guest", 22f, palette.ink, true).apply {
            gravity = Gravity.CENTER
        }, row(16))
        page.addView(
            label(
                if (signedIn) "Signed in with Google" else "Using Stickit locally",
                13.5f, palette.muted
            ).apply { gravity = Gravity.CENTER },
            row(4)
        )

        if (!signedIn) {
            page.addView(pillButton("Sign in with Google", palette.pillDark, palette.pillDarkText) {
                navigateTo(Screen.LOGIN)
            }, LinearLayout.LayoutParams(dp(230), dp(48)).apply { topMargin = dp(18) })
        }

        // Quick stats card
        val stats = LinearLayout(this).apply {
            background = ThemeManager.cardDrawable(this@MainActivity, palette, 20)
            elevation = dp(3).toFloat()
            setPadding(dp(16), dp(18), dp(16), dp(18))
        }
        fun statCell(count: String, caption: String) = column().apply {
            gravity = Gravity.CENTER
            addView(label(count, 22f, palette.ink, true))
            addView(label(caption, 12f, palette.muted))
        }
        stats.addView(statCell(StickerStore.totalStickers(this).toString(), "Stickers"), LinearLayout.LayoutParams(0, -2, 1f))
        stats.addView(statCell(StickerStore.packs(this).size.toString(), "Packs"), LinearLayout.LayoutParams(0, -2, 1f))
        stats.addView(statCell(StickerStore.favourites(this).size.toString(), "Favourites"), LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(stats, row(28))

        scroll.addView(page)
        return scroll
    }

    // -------------------------------------------------------------------------
    // Pack Detail Screen (Pack.png)
    // -------------------------------------------------------------------------

    private fun buildPackScreen(packId: String): View {
        val pack = StickerStore.pack(this, packId) ?: StickerStore.packs(this).first()
        val files = StickerStore.list(this, pack.id)
        val items = files.map { StickerStore.StickerItem(pack.id, it) }

        val root = column().apply { setPadding(dp(20), dp(16), dp(20), dp(20)) }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(circleIconButton(Icons.Kind.BACK, "Back") { goBack() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        top.addView(circleIconButton(Icons.Kind.PLUS, "Add sticker") {
            activePackId = pack.id
            pickPhoto()
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        root.addView(top)

        root.addView(label(pack.name, 26f, palette.ink, true).apply { gravity = Gravity.CENTER }, row(8))
        root.addView(
            label("${items.size} of ${StickerStore.MAX} stickers. Add more any time.", 13f, palette.muted).apply {
                gravity = Gravity.CENTER
            },
            row(4)
        )

        val scroll = ScrollView(this)
        scroll.addView(buildStickerGrid(items.asReversed(), "Tap + to add your first sticker to ${pack.name}."), LinearLayout.LayoutParams(-1, -2))
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(18) })

        root.addView(pillButton("Send to WhatsApp or Instagram", palette.accent, palette.onAccent) {
            val target = items.lastOrNull()
            if (target != null) {
                openExport(target)
            } else {
                activePackId = pack.id
                pickPhoto()
            }
        }, row(12, dp(54)))
        return root
    }

    // -------------------------------------------------------------------------
    // Export / Send to Screen (Export.png) — keeps original logic + 6x5 dot grids
    // -------------------------------------------------------------------------

    private fun openExport(item: StickerStore.StickerItem) {
        activeSticker = item
        activePackId = item.packId
        navigateTo(Screen.EXPORT)
    }

    private fun buildExportScreen(): View {
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val page = column().apply { setPadding(dp(20), dp(16), dp(20), dp(24)) }

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(circleIconButton(Icons.Kind.BACK, "Back") { goBack() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        header.addView(label("Send to", 22f, palette.ink, true).apply {
            setPadding(dp(14), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        if (activeSticker != null) {
            val item = activeSticker!!
            val fav = StickerStore.isFavourite(this, item)
            header.addView(
                circleIconButton(
                    if (fav) Icons.Kind.HEART_FILLED else Icons.Kind.HEART,
                    "Favourite",
                    tint = if (fav) palette.accent else palette.ink
                ) {
                    val nowFav = StickerStore.toggleFavourite(this, item)
                    toast(if (nowFav) "Added to Favourites" else "Removed from Favourites")
                    render()
                },
                LinearLayout.LayoutParams(dp(44), dp(44))
            )
        }
        page.addView(header)

        // Large sticker preview card
        val previewCard = FrameLayout(this).apply {
            background = ThemeManager.cardDrawable(this@MainActivity, palette, 22)
            elevation = dp(4).toFloat()
        }
        val sticker = activeSticker
        if (sticker != null && sticker.png.exists()) {
            previewCard.addView(ImageView(this).apply {
                setImageBitmap(BitmapFactory.decodeFile(sticker.png.path))
                setPadding(dp(18), dp(18), dp(18), dp(18))
            }, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        } else {
            previewCard.addView(ImageView(this).apply {
                setImageDrawable(Icons.stroke(Icons.Kind.STICKER, palette.dashedBorder))
            }, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER))
        }
        page.addView(previewCard, row(16, dp(196)))

        val packCount = StickerStore.list(this, activePackId).size
        page.addView(label("$packCount of ${StickerStore.MAX} stickers", 13f, palette.muted).apply {
            gravity = Gravity.CENTER
        }, row(10))

        // Export rows with signature 6x5 dot grids
        page.addView(exportRow("WhatsApp", "Add your sticker pack", packCount) { addToWhatsApp(activePackId) }, row(14))
        page.addView(exportRow("Story", "Open it in Instagram Stories", 18) { addToStory() }, row(12))
        page.addView(exportRow("DM", "Copy it, then paste (beta)", 12) { copyToClipboard() }, row(12))
        page.addView(exportRow("Save", "For Instagram's sticker maker", 6) { saveToGallery() }, row(12))

        scroll.addView(page)
        return scroll
    }

    private fun exportRow(title: String, detail: String, dotsFilled: Int, action: () -> Unit): View {
        val card = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = ThemeManager.ripple(ThemeManager.cardDrawable(this@MainActivity, palette, 20), palette.accent)
            elevation = dp(3).toFloat()
            setPadding(dp(18), dp(16), dp(18), dp(16))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                try {
                    action()
                } catch (e: Exception) {
                    toast(e.message ?: "Something went wrong")
                }
            }
        }
        val dotView = ImageView(this).apply {
            setImageDrawable(Icons.dots(dotsFilled, palette.ink, palette.dotOff))
        }
        card.addView(dotView, LinearLayout.LayoutParams(dp(46), dp(54)))

        val words = column().apply { setPadding(dp(18), 0, dp(8), 0) }
        words.addView(label(title, 19f, palette.ink, true))
        words.addView(label(detail, 12.5f, palette.muted))
        card.addView(words, LinearLayout.LayoutParams(0, -2, 1f))

        card.addView(ImageView(this).apply {
            setImageDrawable(Icons.stroke(Icons.Kind.CHEVRON_RIGHT, palette.ink))
        }, LinearLayout.LayoutParams(dp(22), dp(22)))
        return card
    }

    // -------------------------------------------------------------------------
    // Settings Screen (Settings.png)
    // -------------------------------------------------------------------------

    private fun buildSettingsScreen(): View {
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val page = column().apply { setPadding(dp(20), dp(16), dp(20), dp(28)) }

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(circleIconButton(Icons.Kind.BACK, "Back") { goBack() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        header.addView(label("Settings", 22f, palette.ink, true).apply {
            setPadding(dp(14), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(header)

        // Look
        page.addView(label("Look", 14f, palette.ink, true), row(18))
        page.addView(settingsCard(listOf(
            Triple("Themes", ThemeManager.selectedThemeName(this)) { navigateTo(Screen.THEMES) },
            Triple("Light / dark", ThemeManager.darkMode(this)) { pickDarkMode() }
        )), row(8))

        // Stickers
        val (stickersBytes, cacheBytes) = DriveBackupManager.storageSummary(this)
        page.addView(label("Stickers", 14f, palette.ink, true), row(18))
        page.addView(settingsCard(listOf(
            Triple("Default export", exportMode) { pickDefaultExport() },
            Triple("Backup and restore", "Drive") { showBackupDialog() },
            Triple("Storage", DriveBackupManager.formatBytes(stickersBytes + cacheBytes)) { showStorageDialog(stickersBytes, cacheBytes) }
        )), row(8))

        // Support
        page.addView(label("Support", 14f, palette.ink, true), row(18))
        page.addView(settingsCard(listOf(
            Triple("Join our Discord", "") { openConfiguredUrl(R.string.discord_invite_url, "Discord invite") },
            Triple("Share Stickit", "") { shareApp() },
            Triple("Send feedback", "") { sendFeedback() }
        )), row(8))

        // About and account
        page.addView(label("About and account", 14f, palette.ink, true), row(18))
        val accountAction = if (AuthManager.isSignedIn(this)) {
            Triple("Sign out", "") {
                AuthManager.signOut(this)
                toast("Signed out")
                render()
            }
        } else {
            Triple("Sign in", "") { navigateTo(Screen.LOGIN) }
        }
        page.addView(settingsCard(listOf(
            Triple("Version and updates", UpdateChecker.installedVersionName(this)) { checkForUpdatesManually() },
            Triple("What's new", "") { showWhatsNewDialog() },
            Triple("Privacy policy", "") { openConfiguredUrl(R.string.privacy_policy_url, "Privacy policy") },
            accountAction,
            Triple("Delete backup", "") { confirmDeleteBackup() }
        )), row(8))

        scroll.addView(page)
        return scroll
    }

    private fun settingsCard(items: List<Triple<String, String, () -> Unit>>): View {
        val card = column().apply {
            background = ThemeManager.cardDrawable(this@MainActivity, palette, 20)
            elevation = dp(3).toFloat()
        }
        items.forEachIndexed { idx, (title, value, onClick) ->
            if (idx > 0) {
                card.addView(View(this).apply {
                    setBackgroundColor(ThemeManager.adjustAlpha(palette.ink, 0.08f))
                }, LinearLayout.LayoutParams(-1, maxOf(1, dp(1))).apply {
                    marginStart = dp(18); marginEnd = dp(18)
                })
            }
            val rowView = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18), dp(15), dp(16), dp(15))
                background = ThemeManager.ripple(null, palette.accent)
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }
            rowView.addView(label(title, 15f, palette.ink, true), LinearLayout.LayoutParams(0, -2, 1f))
            if (value.isNotEmpty()) {
                rowView.addView(label(value, 13f, palette.muted).apply {
                    setPadding(0, 0, dp(6), 0)
                })
            }
            rowView.addView(ImageView(this).apply {
                setImageDrawable(Icons.stroke(Icons.Kind.CHEVRON_RIGHT, palette.muted, 2f))
            }, LinearLayout.LayoutParams(dp(16), dp(16)))
            card.addView(rowView)
        }
        return card
    }

    // -------------------------------------------------------------------------
    // Themes Screen (Themes.dc.html)
    // -------------------------------------------------------------------------

    private fun buildThemesScreen(): View {
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val page = column().apply { setPadding(dp(20), dp(16), dp(20), dp(28)) }

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(circleIconButton(Icons.Kind.BACK, "Back") { goBack() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        header.addView(label("Themes", 22f, palette.ink, true).apply {
            setPadding(dp(14), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(header)

        // Live preview card
        val previewCard = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            background = ThemeManager.cardDrawable(this@MainActivity, palette, 24).apply {
                setColor(palette.bg)
                setStroke(dp(5), palette.card)
            }
            elevation = dp(4).toFloat()
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        previewCard.addView(logoView(62), LinearLayout.LayoutParams(dp(62), dp(62)))
        previewCard.addView(label("Stickit", 24f, palette.ink, true), row(8).apply {
            width = -2
        })
        val note = if (palette.name == "Material You") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "Follows your Android wallpaper" else "Android 12+ required (using Stickit)"
        } else "Preview of your app"
        previewCard.addView(label(note, 12.5f, palette.muted), row(2).apply { width = -2 })
        previewCard.addView(pillButton("Create sticker", palette.accent, palette.onAccent) {
            toast("Theme preview: ${palette.name}")
        }, row(12, dp(52)))
        page.addView(previewCard, row(16))

        // Colour swatches (5 x 2 grid for all 10 themes)
        page.addView(label("Colour", 14f, palette.ink, true), row(18))
        val themes = ThemeManager.themes(this)
        val grid = GridLayout(this).apply { columnCount = 5 }
        val currentTheme = ThemeManager.selectedThemeName(this)
        val cellW = (resources.displayMetrics.widthPixels - dp(40)) / 5
        themes.forEach { def ->
            val (accent, _, _) = ThemeManager.previewSwatch(this, def)
            val selected = def.name == currentTheme
            val cell = FrameLayout(this)
            val swatch = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(accent)
                    setStroke(dp(3), if (selected) palette.ink else palette.cardStroke)
                }
                elevation = dp(2).toFloat()
                contentDescription = def.name
                setOnClickListener {
                    ThemeManager.setThemeName(this@MainActivity, def.name)
                    render()
                }
            }
            cell.addView(swatch, FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER))
            grid.addView(cell, GridLayout.LayoutParams().apply {
                width = cellW
                height = dp(58)
            })
        }
        page.addView(grid, row(10))
        page.addView(label(currentTheme, 13f, palette.muted, true).apply { gravity = Gravity.CENTER }, row(4))

        // App font (2 x 2 grid for 4 fonts)
        page.addView(label("App font", 14f, palette.ink, true), row(18))
        val currentFont = ThemeManager.selectedFontName(this)
        val fontGrid = GridLayout(this).apply { columnCount = 2 }
        val fontColW = (resources.displayMetrics.widthPixels - dp(50)) / 2
        FontManager.appFonts.forEachIndexed { idx, spec ->
            val selected = spec.name == currentFont
            val btn = TextView(this).apply {
                text = spec.name
                textSize = 14f
                setTextColor(palette.ink)
                typeface = FontManager.typeface(this@MainActivity, spec, true)
                gravity = Gravity.CENTER
                background = ThemeManager.cardDrawable(this@MainActivity, palette, 16).apply {
                    if (selected) setStroke(dp(2), palette.ink)
                }
                elevation = dp(2).toFloat()
                setOnClickListener {
                    ThemeManager.setFontName(this@MainActivity, spec.name)
                    render()
                }
            }
            fontGrid.addView(btn, GridLayout.LayoutParams().apply {
                width = fontColW
                height = dp(48)
                setMargins(if (idx % 2 == 1) dp(5) else 0, dp(5), if (idx % 2 == 0) dp(5) else 0, dp(5))
            })
        }
        page.addView(fontGrid, row(8))

        scroll.addView(page)
        return scroll
    }

    // -------------------------------------------------------------------------
    // Support Pop-up Screen (Support.png)
    // -------------------------------------------------------------------------

    private fun buildSupportScreen(): View {
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val page = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(16), dp(20), dp(24))
        }

        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(circleIconButton(Icons.Kind.BACK, "Back") { goBack() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        top.addView(circleIconButton(Icons.Kind.CLOSE, "Close") { goBack() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        page.addView(top, row(0))

        page.addView(logoView(84), LinearLayout.LayoutParams(dp(84), dp(84)).apply { topMargin = dp(12) })
        page.addView(label("Support Stickit", 24f, palette.ink, true).apply { gravity = Gravity.CENTER }, row(14))
        page.addView(label("Free stickers, made by a student", 13.5f, palette.muted).apply { gravity = Gravity.CENTER }, row(4))

        // Amount chips: ₹20+, ₹50+, ₹100+
        val amounts = LinearLayout(this).apply { gravity = Gravity.CENTER }
        listOf("₹20+", "₹50+", "₹100+").forEach { amt ->
            val selected = amt == supportAmount
            val chip = label(amt, 14f, if (selected) palette.onAccent else palette.ink, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(12), dp(20), dp(12))
                background = if (selected) {
                    ThemeManager.pillDrawable(this@MainActivity, palette.accent, 22)
                } else {
                    ThemeManager.cardDrawable(this@MainActivity, palette, 22)
                }
                elevation = dp(2).toFloat()
                setOnClickListener {
                    supportAmount = amt
                    render()
                }
            }
            amounts.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(5), 0, dp(5), 0) })
        }
        page.addView(amounts, row(18))

        // UPI card with Show QR button
        val upiCard = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = ThemeManager.cardDrawable(this@MainActivity, palette, 20)
            elevation = dp(3).toFloat()
            setPadding(dp(18), dp(14), dp(14), dp(14))
        }
        val upiWords = column()
        upiWords.addView(label("UPI", 16f, palette.ink, true))
        upiWords.addView(label("For India", 12.5f, palette.muted))
        upiCard.addView(upiWords, LinearLayout.LayoutParams(0, -2, 1f))
        upiCard.addView(label("Show QR", 13f, palette.ink, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = ThemeManager.cardDrawable(this@MainActivity, palette, 16)
            elevation = dp(2).toFloat()
            setOnClickListener { showUpiDialog() }
        })
        page.addView(upiCard, row(16))

        page.addView(supportLinkCard("GitHub Sponsors", "Cards, worldwide") {
            openConfiguredUrl(R.string.github_sponsors_url, "GitHub Sponsors")
        }, row(12))
        page.addView(supportLinkCard("Polar", "Cards, worldwide") {
            openConfiguredUrl(R.string.polar_url, "Polar")
        }, row(12))

        page.addView(pillButton("I have already supported", palette.accent, palette.onAccent) {
            AuthManager.markAlreadySupported(this)
            toast("Thank you so much for supporting Stickit!")
            goBack()
        }, row(18, dp(52)))

        page.addView(pillButton("Not now", palette.card, palette.ink) {
            AuthManager.snoozeSupport24h(this)
            goBack()
        }, row(10, dp(52)))

        page.addView(label("Hidden for 24 hours, never shown to supporters", 11.5f, palette.muted).apply {
            gravity = Gravity.CENTER
        }, row(10))

        scroll.addView(page)
        return scroll
    }

    private fun supportLinkCard(title: String, subtitle: String, onClick: () -> Unit): View =
        column().apply {
            background = ThemeManager.ripple(ThemeManager.cardDrawable(this@MainActivity, palette, 20), palette.accent)
            elevation = dp(3).toFloat()
            setPadding(dp(18), dp(15), dp(18), dp(15))
            isClickable = true
            isFocusable = true
            addView(label(title, 16f, palette.ink, true))
            addView(label(subtitle, 12.5f, palette.muted))
            setOnClickListener { onClick() }
        }

    private fun showUpiDialog() {
        val upiId = getString(R.string.upi_id).trim()
        if (upiId.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("UPI setup")
                .setMessage("Add your UPI ID in strings.xml (upi_id) before publishing 2.0.0.")
                .setPositiveButton("Got it", null)
                .show()
            return
        }
        val payee = Uri.encode(getString(R.string.upi_payee_name))
        val amtNumber = supportAmount.filter { it.isDigit() }
        val upiUri = "upi://pay?pa=$upiId&pn=$payee&am=$amtNumber&cu=INR"
        AlertDialog.Builder(this)
            .setTitle("Support via UPI ($supportAmount)")
            .setMessage("UPI ID: $upiId")
            .setNegativeButton("Copy ID") { _, _ ->
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("UPI ID", upiId))
                toast("UPI ID copied")
            }
            .setPositiveButton("Open UPI app") { _, _ -> openUrl(upiUri) }
            .show()
    }

    // -------------------------------------------------------------------------
    // Settings Dialog Helpers
    // -------------------------------------------------------------------------

    private fun pickDarkMode() {
        val modes = arrayOf("System", "Light", "Dark")
        val current = modes.indexOf(ThemeManager.darkMode(this)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Light / dark")
            .setSingleChoiceItems(modes, current) { dialog, which ->
                ThemeManager.setDarkMode(this, modes[which])
                dialog.dismiss()
                render()
            }.show()
    }

    private fun pickDefaultExport() {
        val modes = arrayOf("Both", "WhatsApp", "Instagram")
        val current = modes.indexOf(exportMode).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Default export")
            .setSingleChoiceItems(modes, current) { dialog, which ->
                exportMode = modes[which]
                ThemeManager.setDefaultExport(this, modes[which])
                dialog.dismiss()
                render()
            }.show()
    }

    private fun showBackupDialog() {
        val msg = "${AuthManager.lastBackupLabel(this)}\n\n" +
            if (AuthManager.hasOAuthConfig(this)) {
                "Export a backup archive locally or restore an existing ZIP backup."
            } else {
                "Google Drive appDataFolder backup activates once google_oauth_client_id is added. " +
                    "You can also export/restore a local ZIP backup now."
            }
        AlertDialog.Builder(this)
            .setTitle("Backup and restore")
            .setMessage(msg)
            .setNeutralButton("Restore ZIP") { _, _ ->
                restorePicker.launch(arrayOf("application/zip", "application/octet-stream"))
            }
            .setPositiveButton("Export backup") { _, _ ->
                try {
                    val zip = DriveBackupManager.createBackupZip(this)
                    val uri = DriveBackupManager.backupUri(this, zip)
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("application/zip")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivity(Intent.createChooser(send, "Save Stickit backup"))
                } catch (e: Exception) {
                    toast("Backup failed: ${e.message}")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showStorageDialog(stickersBytes: Long, cacheBytes: Long) {
        val msg = "Stickers: ${DriveBackupManager.formatBytes(stickersBytes)}\n" +
            "Cache: ${DriveBackupManager.formatBytes(cacheBytes)}"
        AlertDialog.Builder(this)
            .setTitle("Storage")
            .setMessage(msg)
            .setNegativeButton("Close", null)
            .setPositiveButton("Clear cache") { _, _ ->
                val freed = DriveBackupManager.clearCache(this)
                toast("Cleared ${DriveBackupManager.formatBytes(freed)}")
                render()
            }.show()
    }

    private fun confirmDeleteBackup() {
        AlertDialog.Builder(this)
            .setTitle("Delete backup?")
            .setMessage("Removes any local backup archive created by Stickit.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                DriveBackupManager.deleteLocalBackup(this)
                toast("Backup deleted")
            }.show()
    }

    private fun checkForUpdatesManually() {
        toast("Checking for updates...")
        UpdateChecker.check(this, ignoreSeenAnnouncement = false) { result ->
            when (result) {
                is UpdateChecker.CheckResult.UpdateAvailable -> showUpdateDialog(result)
                is UpdateChecker.CheckResult.Announcement -> showAnnouncementDialog(result)
                UpdateChecker.CheckResult.None -> toast("You're on Stickit ${UpdateChecker.installedVersionName(this)}")
            }
        }
    }

    private fun showWhatsNewDialog() {
        val notes = listOf(
            "• Fresh yellow and black look with a rounded tab bar",
            "• Sticker packs of 30 you can keep updating",
            "• Add text with 10 fonts",
            "• 10 themes, including Material You (Android 12+)",
            "• Optional Google sign-in to back up your stickers",
            "• Explore built-in starter templates",
            "• New settings, feedback, sharing and Discord",
            "• Option to support the creator"
        ).joinToString("\n")
        AlertDialog.Builder(this)
            .setTitle("What's new in 2.0.0")
            .setMessage(notes)
            .setPositiveButton("Nice!", null)
            .show()
    }

    private fun shareApp() {
        val url = getString(R.string.share_app_url)
        val intent = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Make stickers once for WhatsApp & Instagram with Stickit: $url")
        startActivity(Intent.createChooser(intent, "Share Stickit"))
    }

    private fun sendFeedback() {
        val email = getString(R.string.feedback_email).trim()
        if (email.isNotEmpty()) {
            openUrl("mailto:$email?subject=${Uri.encode("Stickit 2.0.0 feedback")}")
        } else {
            openUrl("https://github.com/xivisizvm/Stickit/issues")
        }
    }

    private fun openConfiguredUrl(resId: Int, label: String) {
        val url = getString(resId).trim()
        if (url.isEmpty()) {
            toast("Add your $label URL in strings.xml before publishing.")
        } else {
            openUrl(url)
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            toast("No app found to open link")
        }
    }

    // -------------------------------------------------------------------------
    // Sticker Creation, Cutout & Original Export Logic (preserved from 1.0.0)
    // -------------------------------------------------------------------------

    private fun pickPhoto() {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    private fun makeSticker(uri: Uri) {
        busyCuttingOut = true
        render()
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
                    if (cutout == null) {
                        toast("No subject found. Try another photo.")
                    } else {
                        openEditorWithBitmap(cutout)
                    }
                }
                .addOnFailureListener {
                    toast("Cutout failed. The model may still be downloading, so try again shortly.")
                }
                .addOnCompleteListener {
                    busyCuttingOut = false
                    segmenter.close()
                    render()
                }
        } catch (e: Exception) {
            busyCuttingOut = false
            toast("Could not open photo: ${e.message}")
            render()
        }
    }

    private fun openEditorWithBitmap(
        cutout: Bitmap,
        initialCaption: String = "",
        startOnTextStep: Boolean = false
    ) {
        StickerEditor(this, cutout, initialCaption, startOnTextStep) { edited ->
            try {
                val targetPack = StickerStore.findOrCreateAvailablePack(this, activePackId)
                val savedFile = StickerStore.save(this, edited, targetPack.id)
                val item = StickerStore.StickerItem(targetPack.id, savedFile)
                rootFrame.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                openExport(item)
            } catch (e: Exception) {
                toast(e.message ?: "Could not save sticker")
            }
        }.show()
    }

    private fun pngUri(): Uri {
        val item = checkNotNull(activeSticker) { "Make a sticker first" }
        return FileProvider.getUriForFile(this, "$packageName.files", item.png)
    }

    private fun addToWhatsApp(packId: String) {
        val pack = StickerStore.pack(this, packId) ?: StickerStore.packs(this).first()
        check(StickerStore.list(this, pack.id).size >= 3) { "Make at least 3 stickers in ${pack.name} first" }
        val intent = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK")
            .putExtra("sticker_pack_id", pack.id)
            .putExtra("sticker_pack_authority", "$packageName.stickers")
            .putExtra("sticker_pack_name", "${getString(R.string.app_name)} · ${pack.name}")
        @Suppress("DEPRECATION")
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

    private fun copyToClipboard() {
        val clip = ClipData.newUri(contentResolver, "sticker", pngUri())
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        toast("Copied. Open an Instagram DM, long-press the message box and look for Paste.")
    }

    private fun saveToGallery() {
        val item = checkNotNull(activeSticker) { "Make a sticker first" }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, item.file.nameWithoutExtension + ".png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/StickerBridge")
        }
        val target = checkNotNull(contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        checkNotNull(contentResolver.openOutputStream(target)).use { out ->
            item.png.inputStream().use { it.copyTo(out) }
        }
        toast("Saved to Pictures/StickerBridge. Now pick it in Instagram's sticker maker.")
    }

    @Deprecated("Kept simple for the starter")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1 && resultCode != RESULT_OK) {
            toast(data?.getStringExtra("validation_error") ?: "WhatsApp did not add the pack.")
        }
    }

    // -------------------------------------------------------------------------
    // Shared UI Builders
    // -------------------------------------------------------------------------

    private fun buildStickerGrid(items: List<StickerStore.StickerItem>, emptyMessage: String): View {
        if (items.isEmpty()) {
            return label(emptyMessage, 13.5f, palette.muted).apply {
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(36), dp(16), dp(36))
            }
        }
        val grid = GridLayout(this).apply { columnCount = 3 }
        val gap = dp(8)
        val cell = (resources.displayMetrics.widthPixels - dp(40) - gap * 2) / 3
        items.forEachIndexed { idx, item ->
            val tile = stickerTile(item, cell) { openExport(item) }
            tile.setOnLongClickListener {
                showStickerActions(item)
                true
            }
            grid.addView(tile, GridLayout.LayoutParams().apply {
                width = cell
                height = cell
                setMargins(if (idx % 3 == 0) 0 else gap / 2, 0, if (idx % 3 == 2) 0 else gap / 2, gap)
            })
        }
        return grid
    }

    private fun showStickerActions(item: StickerStore.StickerItem) {
        val isFav = StickerStore.isFavourite(this, item)
        val options = arrayOf(
            "Send to WhatsApp / Instagram",
            if (isFav) "Remove from Favourites" else "Add to Favourites",
            "Delete sticker"
        )
        AlertDialog.Builder(this)
            .setTitle("Sticker options")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openExport(item)
                    1 -> {
                        val fav = StickerStore.toggleFavourite(this, item)
                        toast(if (fav) "Added to Favourites" else "Removed from Favourites")
                        render()
                    }
                    2 -> {
                        AlertDialog.Builder(this)
                            .setTitle("Delete this sticker?")
                            .setMessage("A WhatsApp pack needs at least 3 stickers.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Delete") { _, _ ->
                                StickerStore.delete(this, item)
                                if (activeSticker?.key == item.key) activeSticker = null
                                render()
                            }.show()
                    }
                }
            }.show()
    }

    private fun stickerTile(item: StickerStore.StickerItem?, heightPx: Int, onClick: () -> Unit): FrameLayout {
        val card = FrameLayout(this).apply {
            background = ThemeManager.ripple(ThemeManager.cardDrawable(this@MainActivity, palette, 20), palette.accent)
            elevation = dp(3).toFloat()
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        if (item != null && item.png.exists()) {
            card.addView(ImageView(this).apply {
                setImageBitmap(BitmapFactory.decodeFile(item.png.path))
                setPadding(dp(10), dp(10), dp(10), dp(10))
            }, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            if (StickerStore.isFavourite(this, item)) {
                card.addView(ImageView(this).apply {
                    setImageDrawable(Icons.stroke(Icons.Kind.HEART_FILLED, palette.accent))
                }, FrameLayout.LayoutParams(dp(16), dp(16), Gravity.TOP or Gravity.END).apply {
                    topMargin = dp(8); marginEnd = dp(8)
                })
            }
        } else {
            card.addView(ImageView(this).apply {
                setImageDrawable(Icons.stroke(Icons.Kind.STICKER, palette.dashedBorder, 2.0f))
            }, FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER))
        }
        return card
    }

    private fun logoView(sizeDp: Int): ImageView = ImageView(this).apply {
        setImageResource(R.drawable.stickit_logo)
        clipToOutline = true
        background = GradientDrawable().apply { cornerRadius = dp(sizeDp / 4).toFloat() }
        elevation = dp(3).toFloat()
    }

    private fun circleIconButton(kind: Icons.Kind, desc: String, tint: Int = palette.ink, onClick: () -> Unit): ImageView =
        ImageView(this).apply {
            background = ThemeManager.ripple(ThemeManager.cardDrawable(this@MainActivity, palette, 22), palette.accent)
            elevation = dp(3).toFloat()
            setImageDrawable(Icons.stroke(kind, tint, 2.2f))
            setPadding(dp(11), dp(11), dp(11), dp(11))
            contentDescription = desc
            setOnClickListener { onClick() }
        }

    private fun pillButton(text: String, bg: Int, fg: Int, onClick: () -> Unit): TextView =
        label(text, 15.5f, fg, true).apply {
            gravity = Gravity.CENTER
            background = ThemeManager.ripple(ThemeManager.pillDrawable(this@MainActivity, bg, 27), palette.accent)
            elevation = dp(4).toFloat()
            setOnClickListener { onClick() }
        }

    private fun dp(value: Int) = ThemeManager.dp(this, value)

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = FontManager.appTypeface(this@MainActivity, ThemeManager.selectedFontName(this@MainActivity), bold)
        }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun row(top: Int, height: Int = LinearLayout.LayoutParams.WRAP_CONTENT) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height).apply {
            topMargin = dp(top)
        }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
