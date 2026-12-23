package vn.lichviet.offline

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.io.File
import java.util.Locale

class MainActivity : AppCompatActivity() {

    companion object {
        private const val ASSET_DOMAIN = "appassets.androidplatform.net"
        private const val START_URL = "https://$ASSET_DOMAIN/assets/index.html"
        private const val EXIT_CONFIRM_MS = 2000L
        private const val MAX_FILE_BYTES = 10 * 1024 * 1024
    }

    private data class PendingSaveRequest(
        val fileName: String,
        val bytes: ByteArray
    )

    private lateinit var webView: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private val pendingSaveQueue = ArrayDeque<PendingSaveRequest>()
    private var lastInsetsKey: String = ""
    private var lastInsetsJs: String? = null
    private var pageReady = false
    private var renderProcessCrashed = false
    private var lastBackPressMs = 0L

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = parseFileChooserResult(result.resultCode, result.data)
        filePathCallback?.onReceiveValue(uris)
        filePathCallback = null
    }

    private val createDocLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val req = pendingSaveQueue.removeFirstOrNull()
        if (uri == null || req == null) {
            dispatchJsEvent("saveResult", JSONObject().put("ok", false).put("cancelled", true))
            return@registerForActivityResult
        }
        try {
            contentResolver.openOutputStream(uri)?.use { it.write(req.bytes) }
                ?: error("Không thể mở luồng ghi tệp")
            dispatchJsEvent("saveResult", JSONObject().put("ok", true).put("name", req.fileName))
        } catch (e: Exception) {
            dispatchJsEvent(
                "saveResult",
                JSONObject().put("ok", false).put("error", e.message ?: "Không thể lưu tệp")
            )
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val msg = if (granted) "Đã bật quyền thông báo nhắc lịch" else "Bạn chưa cấp quyền thông báo"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        if (granted) {
            ReminderScheduler.scheduleAll(this)
        }
        dispatchJsEvent("nativeStatusChanged", buildNativeStatusJson())
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        ReminderScheduler.ensureChannels(this)

        val initialBg = ContextCompat.getColor(this, R.color.app_bg)
        val assetLoader = WebViewAssetLoader.Builder()
            .setDomain(ASSET_DOMAIN)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(initialBg)
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = WebSettings.LOAD_DEFAULT
                mediaPlaybackRequiresUserGesture = true
                setSupportZoom(false)
                builtInZoomControls = false
                displayZoomControls = false
                textZoom = 100
                if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                    WebSettingsCompat.setAlgorithmicDarkeningAllowed(this, false)
                }
            }

            addJavascriptInterface(AndroidBridge(), "AndroidBridge")

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? = assetLoader.shouldInterceptRequest(request.url)

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    val uri = request.url
                    if (uri.host == ASSET_DOMAIN) return false
                    return handleExternalUri(uri)
                }

                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    pageReady = true
                    pushInsetsToWeb(force = true)
                    dispatchJsEvent("nativeStatusChanged", buildNativeStatusJson())
                }

                override fun onRenderProcessGone(
                    view: WebView,
                    detail: RenderProcessGoneDetail
                ): Boolean {
                    if (view === webView) {
                        renderProcessCrashed = true
                        pageReady = false
                        (view.parent as? ViewGroup)?.removeView(view)
                        view.destroy()
                        recreate()
                        return true
                    }
                    return false
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    view: WebView,
                    callback: ValueCallback<Array<Uri>>,
                    params: FileChooserParams
                ): Boolean {
                    filePathCallback?.onReceiveValue(null)
                    filePathCallback = callback
                    return try {
                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                            if (params.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                            }
                        }
                        fileChooserLauncher.launch(intent)
                        true
                    } catch (_: ActivityNotFoundException) {
                        filePathCallback?.onReceiveValue(null)
                        filePathCallback = null
                        Toast.makeText(
                            this@MainActivity,
                            "Không tìm thấy trình chọn tệp trên máy",
                            Toast.LENGTH_SHORT
                        ).show()
                        false
                    }
                }
            }
        }

        setContentView(webView)
        setupInsetsListener()
        setupBackNavigation()

        if (savedInstanceState == null) {
            webView.loadUrl(START_URL)
        } else {
            webView.restoreState(savedInstanceState)
        }

        ReminderScheduler.scheduleAll(this)
    }

    private fun setupInsetsListener() {
        ViewCompat.setOnApplyWindowInsetsListener(webView) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val density = resources.displayMetrics.density.coerceAtLeast(1f)

            val topPx = String.format(Locale.US, "%.2f", bars.top / density)
            val bottomPx = String.format(Locale.US, "%.2f", bars.bottom / density)
            val leftPx = String.format(Locale.US, "%.2f", bars.left / density)
            val rightPx = String.format(Locale.US, "%.2f", bars.right / density)
            val imePx = String.format(Locale.US, "%.2f", ime.bottom / density)

            val key = "$topPx|$bottomPx|$leftPx|$rightPx|$imePx"
            if (key != lastInsetsKey) {
                lastInsetsKey = key
                lastInsetsJs = """
                    (function(){
                      var r = document.documentElement.style;
                      r.setProperty('--safe-top', '${topPx}px');
                      r.setProperty('--safe-bottom', '${bottomPx}px');
                      r.setProperty('--safe-left', '${leftPx}px');
                      r.setProperty('--safe-right', '${rightPx}px');
                      r.setProperty('--ime-height', '${imePx}px');
                    })();
                """.trimIndent()
                pushInsetsToWeb(force = false)
            }
            insets
        }
    }

    private fun pushInsetsToWeb(force: Boolean) {
        if (!pageReady || isFinishing || isDestroyed) return
        val js = lastInsetsJs ?: return
        if (force || js.isNotEmpty()) {
            runOnUiThread {
                if (pageReady && !isFinishing && !isDestroyed) {
                    webView.evaluateJavascript(js, null)
                }
            }
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                if (!pageReady || isFinishing || isDestroyed) return
                val p = String.format(Locale.US, "%.3f", backEvent.progress.coerceIn(0f, 1f))
                webView.evaluateJavascript(
                    "if(typeof window.__onBackProgress==='function'){window.__onBackProgress($p);}",
                    null
                )
            }

            override fun handleOnBackCancelled() {
                if (!pageReady || isFinishing || isDestroyed) return
                webView.evaluateJavascript(
                    "if(typeof window.__onBackCancelled==='function'){window.__onBackCancelled();}",
                    null
                )
            }

            override fun handleOnBackPressed() {
                if (!pageReady || isFinishing || isDestroyed) {
                    finish()
                    return
                }
                webView.evaluateJavascript(
                    "typeof window.__handleAndroidBack === 'function' ? window.__handleAndroidBack() : false"
                ) { result ->
                    if (result == "true") return@evaluateJavascript
                    if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        val now = System.currentTimeMillis()
                        if (now - lastBackPressMs < EXIT_CONFIRM_MS) {
                            finish()
                        } else {
                            lastBackPressMs = now
                            Toast.makeText(
                                this@MainActivity,
                                "Chạm lại lần nữa để thoát",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }
        })
    }

    private fun parseFileChooserResult(resultCode: Int, data: Intent?): Array<Uri>? {
        if (resultCode != Activity.RESULT_OK || data == null) return null
        val clip = data.clipData
        if (clip != null && clip.itemCount > 0) {
            return Array(clip.itemCount) { i -> clip.getItemAt(i).uri }
        }
        val single = data.data
        if (single != null) return arrayOf(single)
        return WebChromeClient.FileChooserParams.parseResult(resultCode, data)
    }

    private fun handleExternalUri(uri: Uri): Boolean {
        val allowed = setOf("http", "https", "tel", "mailto")
        if (uri.scheme?.lowercase(Locale.US) !in allowed) return true
        return try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Không có ứng dụng hỗ trợ mở liên kết này", Toast.LENGTH_SHORT).show()
            true
        }
    }

    private fun dispatchJsEvent(eventName: String, payload: JSONObject) {
        val safeEvent = JSONObject.quote(eventName)
        val safeJson = JSONObject.quote(payload.toString())
        runOnUiThread {
            if (pageReady && !isFinishing && !isDestroyed) {
                webView.evaluateJavascript(
                    "window.dispatchEvent(new CustomEvent($safeEvent, { detail: JSON.parse($safeJson) }));",
                    null
                )
            }
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim()
        return cleaned.ifBlank { "lich-viet-backup.json" }.take(120)
    }

    private fun cleanOldSharedCache(dir: File) {
        val now = System.currentTimeMillis()
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        files.forEachIndexed { idx, file ->
            if (idx >= 5 || now - file.lastModified() > 10 * 60 * 1000L) {
                file.delete()
            }
        }
    }

    private fun buildNativeStatusJson(): JSONObject {
        val notifOk = NotificationManagerCompat.from(this).areNotificationsEnabled()
        val exactOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.canScheduleExactAlarms()
        } else {
            true
        }
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val batteryUnrestricted = pm.isIgnoringBatteryOptimizations(packageName)

        return JSONObject()
            .put("isNative", true)
            .put("versionName", BuildConfig.VERSION_NAME)
            .put("versionCode", BuildConfig.VERSION_CODE)
            .put("notificationsEnabled", notifOk)
            .put("exactAlarmsEnabled", exactOk)
            .put("batteryUnrestricted", batteryUnrestricted)
            .put("canPinWidget", try { AppWidgetManager.getInstance(applicationContext).isRequestPinAppWidgetSupported } catch (_: Exception) { false })
    }

    inner class AndroidBridge {

        @JavascriptInterface
        fun showToast(message: String) {
            runOnUiThread {
                Toast.makeText(this@MainActivity, message.take(200), Toast.LENGTH_SHORT).show()
            }
        }

        @JavascriptInterface
        fun haptic(type: String) {
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val code = when (type) {
                    "CONFIRM" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        HapticFeedbackConstants.CONFIRM
                    } else {
                        HapticFeedbackConstants.VIRTUAL_KEY
                    }
                    "REJECT" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        HapticFeedbackConstants.REJECT
                    } else {
                        HapticFeedbackConstants.LONG_PRESS
                    }
                    "SEGMENT_TICK" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
                    } else {
                        HapticFeedbackConstants.CLOCK_TICK
                    }
                    else -> HapticFeedbackConstants.CLOCK_TICK
                }
                webView.performHapticFeedback(code)
            }
        }

        @JavascriptInterface
        fun syncTheme(isDark: Boolean, bgHex: String) {
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                try {
                    val parsed = Color.parseColor(bgHex)
                    webView.setBackgroundColor(parsed)
                } catch (_: IllegalArgumentException) {
                }
                val controller = WindowCompat.getInsetsController(window, webView)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }

        @JavascriptInterface
        fun syncRemindersAndWidget(payloadJson: String) {
            if (payloadJson.length > 2_000_000) return
            try {
                JSONObject(payloadJson)
                ReminderScheduler.saveSyncPayload(applicationContext, payloadJson)
                WidgetUpdater.updateAllWidgets(applicationContext)
                ReminderScheduler.scheduleAll(applicationContext)
            } catch (_: Exception) {
            }
        }

        @JavascriptInterface
        fun getNativeStatus(): String = buildNativeStatusJson().toString()

        @JavascriptInterface
        fun requestNotificationPermission() {
            runOnUiThread {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        Toast.makeText(this@MainActivity, "Quyền thông báo đã được bật", Toast.LENGTH_SHORT).show()
                        dispatchJsEvent("nativeStatusChanged", buildNativeStatusJson())
                    } else {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                } else {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    }
                    try {
                        startActivity(intent)
                    } catch (_: ActivityNotFoundException) {
                        startActivity(Intent(Settings.ACTION_SETTINGS))
                    }
                }
            }
        }

        @JavascriptInterface
        fun openExactAlarmSettings() {
            runOnUiThread {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    try {
                        startActivity(intent)
                    } catch (_: ActivityNotFoundException) {
                        startActivity(Intent(Settings.ACTION_SETTINGS))
                    }
                } else {
                    Toast.makeText(this@MainActivity, "Thiết bị đã hỗ trợ sẵn nhắc lịch chính xác", Toast.LENGTH_SHORT).show()
                }
            }
        }

        @JavascriptInterface
        fun openBatterySettings() {
            runOnUiThread {
                val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                try {
                    startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
        }

        @JavascriptInterface
        fun canPinWidget(): Boolean {
            return try {
                AppWidgetManager.getInstance(applicationContext).isRequestPinAppWidgetSupported
            } catch (_: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun pinWidget(widgetType: String) {
            runOnUiThread {
                val awm = AppWidgetManager.getInstance(applicationContext)
                if (!awm.isRequestPinAppWidgetSupported) {
                    Toast.makeText(
                        this@MainActivity,
                        "Màn hình chính máy này không hỗ trợ ghim nhanh. Hãy nhấn giữ màn hình chính → Tiện ích → mục Tiện ích Android (cuối danh sách) → Lịch Việt.",
                        Toast.LENGTH_LONG
                    ).show()
                    return@runOnUiThread
                }
                val providerClass = when (widgetType) {
                    "4x1" -> LichVietWidget4x1::class.java
                    "2x1" -> LichVietWidget2x1::class.java
                    "2x2" -> LichVietWidget2x2::class.java
                    "4x3" -> LichVietWidget4x3::class.java
                    else -> LichVietWidget4x2::class.java
                }
                try {
                    val provider = ComponentName(applicationContext, providerClass)
                    val ok = awm.requestPinAppWidget(provider, null, null)
                    if (!ok) {
                        Toast.makeText(
                            this@MainActivity,
                            "Vui lòng thêm thủ công từ mục Tiện ích Android trên màn hình chính",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } catch (_: Exception) {
                    Toast.makeText(
                        this@MainActivity,
                        "Không thể mở hộp thoại ghim Widget trên trình khởi chạy này",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        @JavascriptInterface
        fun testReminderNotification() {
            runOnUiThread {
                ReminderScheduler.postDailyReminderNotification(applicationContext)
                Toast.makeText(
                    this@MainActivity,
                    "Đã kiểm tra thông báo nhắc lịch hôm nay",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        @JavascriptInterface
        fun saveBase64File(fileName: String, mimeType: String, base64Data: String) {
            val cleanName = sanitizeFileName(fileName)
            val cleanBase64 = base64Data.substringAfter("base64,", base64Data)
            val bytes = try {
                Base64.decode(cleanBase64, Base64.DEFAULT)
            } catch (_: IllegalArgumentException) {
                dispatchJsEvent("saveResult", JSONObject().put("ok", false).put("error", "Dữ liệu tệp không hợp lệ"))
                return
            }

            if (bytes.size > MAX_FILE_BYTES) {
                dispatchJsEvent("saveResult", JSONObject().put("ok", false).put("error", "Tệp vượt quá giới hạn 10 MB"))
                return
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                var insertedUri: Uri? = null
                try {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, cleanName)
                        put(MediaStore.Downloads.MIME_TYPE, mimeType.ifBlank { "application/json" })
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    insertedUri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("Không thể tạo tệp trong thư mục Tải xuống")
                    contentResolver.openOutputStream(insertedUri)?.use { it.write(bytes) }
                        ?: error("Không thể ghi dữ liệu tệp")
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    contentResolver.update(insertedUri, values, null, null)
                    dispatchJsEvent("saveResult", JSONObject().put("ok", true).put("name", cleanName))
                } catch (e: Exception) {
                    insertedUri?.let { contentResolver.delete(it, null, null) }
                    dispatchJsEvent("saveResult", JSONObject().put("ok", false).put("error", e.message ?: "Lỗi lưu tệp"))
                }
            } else {
                runOnUiThread {
                    pendingSaveQueue.addLast(PendingSaveRequest(cleanName, bytes))
                    createDocLauncher.launch(cleanName)
                }
            }
        }

        @JavascriptInterface
        fun shareBase64File(fileName: String, mimeType: String, base64Data: String) {
            val cleanName = sanitizeFileName(fileName)
            val cleanBase64 = base64Data.substringAfter("base64,", base64Data)
            val bytes = try {
                Base64.decode(cleanBase64, Base64.DEFAULT)
            } catch (_: IllegalArgumentException) {
                dispatchJsEvent("shareResult", JSONObject().put("ok", false).put("error", "Dữ liệu chia sẻ không hợp lệ"))
                return
            }
            if (bytes.size > MAX_FILE_BYTES) {
                dispatchJsEvent("shareResult", JSONObject().put("ok", false).put("error", "Tệp vượt quá giới hạn 10 MB"))
                return
            }

            try {
                val shareDir = File(cacheDir, "shared").apply { mkdirs() }
                cleanOldSharedCache(shareDir)
                val outFile = File(shareDir, cleanName)
                outFile.writeBytes(bytes)

                val uri = FileProvider.getUriForFile(
                    this@MainActivity,
                    "${packageName}.fileprovider",
                    outFile
                )
                runOnUiThread {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = mimeType.ifBlank { "application/json" }
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, "Sao lưu dữ liệu Lịch Việt")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        startActivity(Intent.createChooser(shareIntent, "Chia sẻ tệp sao lưu Lịch Việt"))
                        dispatchJsEvent("shareResult", JSONObject().put("ok", true).put("name", cleanName))
                    } catch (_: ActivityNotFoundException) {
                        dispatchJsEvent("shareResult", JSONObject().put("ok", false).put("error", "Không có ứng dụng hỗ trợ chia sẻ"))
                    }
                }
            } catch (e: Exception) {
                dispatchJsEvent("shareResult", JSONObject().put("ok", false).put("error", e.message ?: "Lỗi chia sẻ tệp"))
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!renderProcessCrashed) {
            webView.saveState(outState)
        }
    }

    override fun onPause() {
        super.onPause()
        if (pageReady && !isFinishing && !isDestroyed) {
            webView.evaluateJavascript("if(typeof window.__onAppLifecycle==='function'){window.__onAppLifecycle('pause');}", null)
        }
    }

    override fun onResume() {
        super.onResume()
        if (pageReady && !isFinishing && !isDestroyed) {
            webView.evaluateJavascript("if(typeof window.__onAppLifecycle==='function'){window.__onAppLifecycle('resume');}", null)
            dispatchJsEvent("nativeStatusChanged", buildNativeStatusJson())
        }
        WidgetUpdater.updateAllWidgets(applicationContext)
    }

    override fun onDestroy() {
        pageReady = false
        filePathCallback?.onReceiveValue(null)
        filePathCallback = null
        pendingSaveQueue.clear()
        if (!renderProcessCrashed) {
            webView.removeJavascriptInterface("AndroidBridge")
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }
}
