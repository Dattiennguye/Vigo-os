package com.vigo.themeinstaller

import android.app.Activity
import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.app.NotificationManager
import android.provider.Settings
import android.widget.TextView
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

class MainActivity : Activity() {

    companion object {
        private const val REQ_PICK = 41
        private const val THEMES_PKG = "com.android.thememanager"
        private const val APPLY_ACTIVITY = "com.android.thememanager.ApplyThemeForScreenshot"
        private const val BUNDLED_ASSET = "vigo_ios17.mtz"
        private const val BUNDLED_NAME = "VIGO_iOS17.mtz"
        private const val DOWNLOAD_DIR = "VIGOTheme"
    }

    private val blue = Color.parseColor("#007AFF")
    private val label = Color.parseColor("#1C1C1E")
    private val secondary = Color.parseColor("#6C6C70")

    private lateinit var previewView: ImageView
    private lateinit var titleView: TextView
    private lateinit var metaView: TextView
    private lateinit var statusView: TextView
    private val actionButtons = mutableListOf<Button>()
    private lateinit var islandStatus: TextView

    private lateinit var currentFile: File
    private var currentName: String = BUNDLED_NAME

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#F2F2F7")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        currentFile = File(File(filesDir, "themes").apply { mkdirs() }, "current.mtz")
        setContentView(buildUi())

        if (!handleIncoming(intent)) loadBundled()
        if (!isThemesAppPresent()) {
            setStatus("Không tìm thấy ứng dụng Giao diện của Xiaomi trên máy này. Bạn vẫn có thể dùng nút \"Chỉ đặt hình nền\".", true)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::islandStatus.isInitialized) refreshIslandStatus()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncoming(intent)
    }

    @Deprecated("Framework Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK && resultCode == RESULT_OK) {
            data?.data?.let { importUri(it) }
        }
    }

    // ---------------------------------------------------------------- theme source

    private fun handleIncoming(intent: Intent?): Boolean {
        if (intent == null) return false
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
            }
            else -> null
        }
        if (uri == null) return false
        importUri(uri)
        return true
    }

    private fun loadBundled() {
        runInBackground("Đang chuẩn bị theme VIGO iOS17…") {
            assets.open(BUNDLED_ASSET).use { input ->
                currentFile.outputStream().use { input.copyTo(it) }
            }
            currentName = BUNDLED_NAME
            refreshInfo()
            "Sẵn sàng. Bấm \"Cài theme\" để áp dụng."
        }
    }

    private fun importUri(uri: Uri) {
        runInBackground("Đang đọc file theme…") {
            val name = queryDisplayName(uri) ?: "theme.mtz"
            val tmp = File(currentFile.parentFile, "incoming.tmp")
            val input = contentResolver.openInputStream(uri) ?: throw IOException("Không mở được file")
            input.use { inp -> tmp.outputStream().use { inp.copyTo(it) } }
            if (!looksLikeTheme(tmp)) {
                tmp.delete()
                throw IOException("File này không phải theme .mtz hợp lệ")
            }
            tmp.copyTo(currentFile, overwrite = true)
            tmp.delete()
            currentName = sanitize(if (name.endsWith(".mtz", true)) name else "$name.mtz")
            refreshInfo()
            "Đã nạp \"$currentName\". Bấm \"Cài theme\" để áp dụng."
        }
    }

    private fun looksLikeTheme(file: File): Boolean = try {
        ZipFile(file).use { zip ->
            zip.getEntry("description.xml") != null || zip.getEntry("icons") != null ||
                zip.entries().asSequence().any { it.name.startsWith("wallpaper/") }
        }
    } catch (e: Exception) {
        false
    }

    private fun refreshInfo() {
        var title = currentName.removeSuffix(".mtz")
        var designer = ""
        val parts = mutableListOf<String>()
        var preview: Bitmap? = null
        ZipFile(currentFile).use { zip ->
            zip.getEntry("description.xml")?.let { e ->
                val xml = zip.getInputStream(e).bufferedReader().readText()
                tag(xml, "title")?.let { title = it }
                designer = tag(xml, "designer") ?: tag(xml, "author") ?: ""
            }
            val names = zip.entries().asSequence().map { it.name }.toList()
            if ("icons" in names) parts += "Icon"
            if (names.any { it.startsWith("wallpaper/") }) parts += "Hình nền"
            if ("lockscreen" in names) parts += "Màn hình khoá"
            if ("com.android.systemui" in names) parts += "Thanh trạng thái"
            if (names.any { it.startsWith("fonts") }) parts += "Phông chữ"
            val previewEntry = listOf("preview/preview_cover_0.jpg", "preview/preview_icons_0.jpg", "preview/preview_lockscreen_0.jpg")
                .firstNotNullOfOrNull { zip.getEntry(it) }
                ?: zip.entries().asSequence().firstOrNull { it.name.startsWith("preview/") && it.name.endsWith(".jpg") }
            previewEntry?.let { e ->
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                preview = zip.getInputStream(e).use { BitmapFactory.decodeStream(it, null, opts) }
            }
        }
        runOnUiThread {
            titleView.text = title
            val who = if (designer.isNotBlank()) "Thiết kế: $designer\n" else ""
            metaView.text = who + "Gồm: " + (if (parts.isEmpty()) "không rõ" else parts.joinToString(" · "))
            if (preview != null) {
                previewView.setImageBitmap(preview)
                previewView.visibility = View.VISIBLE
            } else {
                previewView.visibility = View.GONE
            }
        }
    }

    // ---------------------------------------------------------------- actions

    private fun applyTheme(alternative: Boolean) {
        runInBackground("Đang chép theme vào thư mục Download…") {
            val path = exportToDownloads(currentFile, currentName)
            val intent = Intent().apply {
                component = ComponentName(THEMES_PKG, APPLY_ACTIVITY)
                putExtra("theme_file_path", path)
                putExtra("api_called_from", THEMES_PKG)
                if (alternative) {
                    action = Intent.ACTION_VIEW
                    putExtra("RestorFromConfigurationChange", "false")
                } else {
                    putExtra("ver2_step", "ver2_step_apply")
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            var result = ""
            runOnUiThread {
                result = try {
                    startActivity(intent)
                    "Đã mở ứng dụng Giao diện. Nếu nó hỏi, hãy bấm \"Áp dụng\" ở đó."
                } catch (e: ActivityNotFoundException) {
                    "Ứng dụng Giao diện trên máy không còn màn hình nạp theme này (có thể Xiaomi đã gỡ trong bản cập nhật). Hãy thử \"Cách khác\" hoặc chỉ đặt hình nền."
                } catch (e: SecurityException) {
                    "Ứng dụng Giao diện đã chặn yêu cầu này. Hãy thử \"Cách khác\" hoặc chỉ đặt hình nền."
                }
                setStatus(result, !result.startsWith("Đã mở"))
            }
            null
        }
    }

    private fun setWallpapersOnly() {
        runInBackground("Đang đặt hình nền…") {
            val wm = WallpaperManager.getInstance(this)
            var done = 0
            ZipFile(currentFile).use { zip ->
                val home = zip.getEntry("wallpaper/default_wallpaper.jpg")
                    ?: zip.getEntry("wallpaper/default_wallpaper.png")
                val lock = zip.getEntry("wallpaper/default_lock_wallpaper.jpg")
                    ?: zip.getEntry("wallpaper/default_lock_wallpaper.png")
                    ?: home
                home?.let { e ->
                    zip.getInputStream(e).use { wm.setStream(it, null, true, WallpaperManager.FLAG_SYSTEM) }
                    done++
                }
                lock?.let { e ->
                    zip.getInputStream(e).use { wm.setStream(it, null, true, WallpaperManager.FLAG_LOCK) }
                    done++
                }
            }
            if (done == 0) throw IOException("Theme này không có hình nền") else "Đã đặt hình nền màn hình chính và màn hình khoá."
        }
    }

    private fun pickFile() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        @Suppress("DEPRECATION")
        startActivityForResult(i, REQ_PICK)
    }

    // ---------------------------------------------------------------- storage

    /** Copies the theme to Download/VIGOTheme/ (a path the Themes app can read) and returns its absolute path. */
    private fun exportToDownloads(src: File, displayName: String): String {
        val resolver = contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val relative = Environment.DIRECTORY_DOWNLOADS + "/" + DOWNLOAD_DIR + "/"

        // Remove earlier copies this app created, so the file name stays the same.
        resolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME}=?",
            arrayOf(relative, displayName),
            null
        )?.use { c ->
            while (c.moveToNext()) {
                runCatching { resolver.delete(ContentUris.withAppendedId(collection, c.getLong(0)), null, null) }
            }
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("Không tạo được file trong thư mục Download")
        val out = resolver.openOutputStream(uri) ?: throw IOException("Không ghi được file trong thư mục Download")
        out.use { o -> src.inputStream().use { it.copyTo(o) } }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)

        @Suppress("DEPRECATION")
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val p = c.getString(0)
                if (!p.isNullOrBlank()) return p
            }
        }
        @Suppress("DEPRECATION")
        return Environment.getExternalStorageDirectory().absolutePath + "/" + relative + displayName
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    private fun sanitize(name: String) = name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "_")

    private fun tag(xml: String, name: String): String? =
        Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)?.trim()

    private fun isThemesAppPresent(): Boolean = try {
        packageManager.getPackageInfo(THEMES_PKG, 0); true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    // ---------------------------------------------------------------- threading

    /** Runs [work] off the UI thread; its returned text (if any) becomes the status line. */
    private fun runInBackground(busyText: String, work: () -> String?) {
        setBusy(true)
        setStatus(busyText, false)
        Thread {
            try {
                val msg = work()
                runOnUiThread {
                    setBusy(false)
                    if (msg != null) setStatus(msg, false)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setBusy(false)
                    setStatus("Lỗi: " + (e.message ?: e.javaClass.simpleName), true)
                }
            }
        }.start()
    }

    private fun setBusy(busy: Boolean) {
        actionButtons.forEach {
            it.isEnabled = !busy
            it.animate().alpha(if (busy) 0.5f else 1f).setDuration(180).start()
        }
    }

    private fun setStatus(text: String, isError: Boolean) {
        statusView.text = text
        statusView.setTextColor(if (isError) Color.parseColor("#FF3B30") else secondary)
        statusView.alpha = 0f
        statusView.animate().alpha(1f).setDuration(220).start()
    }

    // ---------------------------------------------------------------- Dynamic Island

    private fun islandPrefs() = getSharedPreferences(IslandService.PREFS, MODE_PRIVATE)

    private fun hasNotificationAccess(): Boolean =
        getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(this, IslandService::class.java))

    private fun refreshIslandStatus() {
        val overlay = Settings.canDrawOverlays(this)
        val notif = hasNotificationAccess()
        val running = IslandService.instance?.isOverlayActive() == true
        islandStatus.text =
            (if (overlay) "✓" else "✗") + " Hiển thị trên ứng dụng khác\n" +
            (if (notif) "✓" else "✗") + " Truy cập thông báo\n" +
            (if (running) "● Đang chạy" else "○ Chưa chạy")
        islandStatus.setTextColor(if (overlay && notif) Color.parseColor("#248A3D") else secondary)
        IslandService.instance?.refresh()
    }

    private fun switchRow(label: String, key: String, def: Boolean): View = Switch(this).apply {
        text = label
        textSize = 16f
        setTextColor(this@MainActivity.label)
        isChecked = islandPrefs().getBoolean(key, def)
        setPadding(dp(16), dp(12), dp(12), dp(12))
        background = rounded(Color.WHITE, 14)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(10) }
        setOnCheckedChangeListener { _, on ->
            islandPrefs().edit().putBoolean(key, on).apply()
            IslandService.instance?.refresh()
            postDelayed({ refreshIslandStatus() }, 300)
        }
    }

    private fun buildIslandSection(root: LinearLayout) {
        root.addView(text("Dynamic Island", 24f, label, bold = true).apply { setPadding(0, dp(30), 0, 0) })
        root.addView(text("Thông báo và sạc pin hiện quanh camera nốt ruồi, tự căn theo màn hình Xiaomi 13.", 14f, secondary)
            .apply { setPadding(0, dp(2), 0, dp(6)) })

        islandStatus = text("", 14f, secondary).apply {
            background = rounded(Color.WHITE, 14)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setLineSpacing(dp(3).toFloat(), 1f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) }
        }
        root.addView(islandStatus)

        root.addView(button("1. Cho phép hiển thị trên ứng dụng khác", false) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        root.addView(button("2. Cho phép truy cập thông báo", false) {
            val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(this, IslandService::class.java).flattenToString())
            try { startActivity(detail) } catch (e: ActivityNotFoundException) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        })
        root.addView(button("Mở thông tin ứng dụng", false) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        root.addView(text(
            "Nếu mục 2 bị khoá (\"Cài đặt bị hạn chế\"): mở Thông tin ứng dụng → ⋮ góc trên → Cho phép cài đặt bị hạn chế, rồi làm lại mục 2. " +
                "Nên bật thêm Tự khởi chạy và đặt Tiết kiệm pin là Không hạn chế để HyperOS không tắt Dynamic Island.",
            13f, secondary
        ).apply { setPadding(dp(4), dp(8), dp(4), 0) })

        root.addView(switchRow("Bật Dynamic Island", IslandService.KEY_ENABLED, true))
        root.addView(switchRow("Hiện viên đen quanh camera khi rảnh", IslandService.KEY_IDLE, true))
        root.addView(switchRow("Hiệu ứng khi cắm sạc", IslandService.KEY_CHARGE, true))

        root.addView(button("Xem thử hiệu ứng", true) {
            val svc = IslandService.instance
            if (svc == null || !svc.isOverlayActive()) {
                setStatus("Dynamic Island chưa chạy: hãy cấp đủ 2 quyền ở trên và bật công tắc.", true)
            } else {
                svc.showTest()
                setStatus("Nhìn lên quanh camera nhé.", false)
            }
        })
        refreshIslandStatus()
    }

    // ---------------------------------------------------------------- UI

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }

    private fun text(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private fun button(t: String, primary: Boolean, onClick: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        textSize = 16f
        setTextColor(if (primary) Color.WHITE else blue)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        stateListAnimator = null
        background = RippleDrawable(
            ColorStateList.valueOf(Color.parseColor("#33000000")),
            rounded(if (primary) blue else Color.WHITE, 14),
            null
        )
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(10) }
        setOnClickListener { onClick() }
        actionButtons += this
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(32))
        }
        root.addView(text("VIGO Theme", 34f, label, bold = true))
        root.addView(text("Cài theme .mtz cho Xiaomi HyperOS", 15f, secondary).apply { setPadding(0, dp(2), 0, dp(18)) })

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.WHITE, 22)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            gravity = Gravity.CENTER_HORIZONTAL
        }
        previewView = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            clipToOutline = true
            background = rounded(Color.parseColor("#E5E5EA"), 16)
            layoutParams = LinearLayout.LayoutParams(dp(190), ViewGroup.LayoutParams.WRAP_CONTENT)
            visibility = View.GONE
        }
        card.addView(previewView)
        titleView = text("…", 20f, label, bold = true).apply { setPadding(0, dp(14), 0, 0); gravity = Gravity.CENTER }
        metaView = text("", 14f, secondary).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) }
        card.addView(titleView); card.addView(metaView)
        root.addView(card)

        root.addView(button("Cài theme", true) { applyTheme(alternative = false) }.apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(18)
        })
        root.addView(button("Cách khác (nếu cách trên không chạy)", false) { applyTheme(alternative = true) })
        root.addView(button("Chỉ đặt hình nền", false) { setWallpapersOnly() })
        root.addView(button("Chọn file .mtz khác", false) { pickFile() })
        root.addView(button("Dùng lại theme VIGO iOS17", false) { loadBundled() })

        statusView = text("", 14f, secondary).apply { setPadding(dp(4), dp(16), dp(4), 0) }
        root.addView(statusView)

        buildIslandSection(root)

        root.addView(text(
            "Lưu ý\n" +
                "• Trên ROM Global, theme nạp từ file có thể tự trở về mặc định sau một thời gian. Khi đó mở app và bấm \"Cài theme\" lại.\n" +
                "• Màn hình khoá tuỳ chỉnh có thể không hiện trên HyperOS 2 trở lên; icon và hình nền vẫn áp dụng.\n" +
                "• App không dùng Internet và không thu thập dữ liệu.",
            13f, secondary
        ).apply {
            background = rounded(Color.parseColor("#E9E9EE"), 16)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(20) }
        })

        return ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F2F2F7"))
            isFillViewport = true
            addView(root)
        }
    }
}
