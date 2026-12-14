package com.lebensmitteldruck.app

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var progress: LinearProgressIndicator
    private lateinit var bottomNav: BottomNavigationView
    private lateinit var offlineView: View
    private lateinit var popupContainer: FrameLayout
    private lateinit var newsContainer: FrameLayout
    private lateinit var news: NewsScreen

    private var popupWebView: WebView? = null
    private var mainFrameError = false
    private var suppressNavSelection = false

    // Datei-Upload (Konfigurator: eigenes Foto für den Tortenaufleger)
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraImageUri: Uri? = null

    private val takePicture =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            val uri = cameraImageUri
            deliverFiles(if (ok && uri != null) arrayOf(uri) else null)
        }

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            deliverFiles(uri?.let { arrayOf(it) })
        }

    private val pickImages =
        registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
            deliverFiles(if (uris.isNullOrEmpty()) null else uris.toTypedArray())
        }

    private val pickDocument =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            deliverFiles(if (uris.isNullOrEmpty()) null else uris.toTypedArray())
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        progress = findViewById(R.id.progress)
        bottomNav = findViewById(R.id.bottomNav)
        offlineView = findViewById(R.id.offlineView)
        popupContainer = findViewById(R.id.popupContainer)
        newsContainer = findViewById(R.id.newsContainer)
        news = NewsScreen(this, openUrl = { url -> hideNews(); webView.loadUrl(url) }, onUnreadChanged = ::setNewsBadge)
        newsContainer.addView(news.view)

        applyWindowInsets()
        setupWebView(webView)
        setupBottomNav()
        setupBackHandling()

        swipeRefresh.setColorSchemeResources(R.color.ld_primary, R.color.ld_orange)
        swipeRefresh.setOnRefreshListener { webView.reload() }
        // Pull-to-refresh nur ganz oben auf der Seite, damit es das Scrollen nicht stört
        swipeRefresh.setOnChildScrollUpCallback { _, _ -> webView.scrollY > 0 }

        findViewById<View>(R.id.retryButton).setOnClickListener {
            offlineView.visibility = View.GONE
            mainFrameError = false
            webView.reload()
        }

        news.checkForNew()

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            webView.loadUrl(ShopConfig.urlFromIntent(intent) ?: ShopConfig.HOME_URL)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        ShopConfig.urlFromIntent(intent)?.let { webView.loadUrl(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        // Login-Sitzung und Warenkorb dauerhaft speichern
        CookieManager.getInstance().flush()
    }

    private fun applyWindowInsets() {
        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            // Bei offener Tastatur die untere Navigation ausblenden
            val keyboardOpen = ime.bottom > bars.bottom
            bottomNav.visibility = if (keyboardOpen) View.GONE else View.VISIBLE
            v.updatePadding(bottom = if (keyboardOpen) ime.bottom else 0)
            bottomNav.updatePadding(bottom = if (keyboardOpen) 0 else bars.bottom)
            insets
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView(view: WebView) {
        with(view.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = true
            allowFileAccess = false
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            // Kennung, damit der Shop App-Aufrufe erkennen kann (z. B. für App-Bonuspunkte)
            userAgentString = "$userAgentString ${ShopConfig.USER_AGENT_SUFFIX}/${BuildConfig.VERSION_NAME}"
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            // PayPal und Mollie brauchen Drittanbieter-Cookies im Checkout
            setAcceptThirdPartyCookies(view, true)
        }
        view.addJavascriptInterface(AppBridge(this), AppBridge.NAME)
        view.webViewClient = ShopWebViewClient()
        view.webChromeClient = ShopChromeClient()
        view.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            startDownload(url, userAgent, contentDisposition, mimeType)
        }
    }

    private fun setupBottomNav() {
        bottomNav.setOnItemSelectedListener { item ->
            if (suppressNavSelection) return@setOnItemSelectedListener true
            if (item.itemId != R.id.nav_news && item.itemId != R.id.nav_search) hideNews()
            when (item.itemId) {
                R.id.nav_home -> webView.loadUrl(ShopConfig.HOME_URL)
                R.id.nav_search -> { showSearchDialog(); return@setOnItemSelectedListener false }
                R.id.nav_news -> showNews()
                R.id.nav_cart -> webView.loadUrl(ShopConfig.CART_URL)
                R.id.nav_account -> webView.loadUrl(ShopConfig.ACCOUNT_URL)
            }
            true
        }
        bottomNav.setOnItemReselectedListener { item ->
            when (item.itemId) {
                R.id.nav_search -> showSearchDialog()
                R.id.nav_home -> webView.loadUrl(ShopConfig.HOME_URL)
                R.id.nav_news -> news.show()
                else -> webView.reload()
            }
        }
    }

    /** Markiert den passenden Reiter, wenn der Kunde innerhalb des Shops navigiert. */
    private fun syncBottomNav(url: String?) {
        val target = ShopConfig.tabForUrl(url) ?: return
        if (bottomNav.selectedItemId == target) return
        suppressNavSelection = true
        bottomNav.selectedItemId = target
        suppressNavSelection = false
    }

    private fun showNews() {
        newsContainer.visibility = View.VISIBLE
        news.show()
    }

    private fun hideNews() {
        newsContainer.visibility = View.GONE
    }

    private fun setNewsBadge(unread: Boolean) {
        if (unread) {
            bottomNav.getOrCreateBadge(R.id.nav_news).apply {
                backgroundColor = getColor(R.color.ld_orange)
                isVisible = true
            }
        } else {
            bottomNav.removeBadge(R.id.nav_news)
        }
    }

    private fun showSearchDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.search_hint)
            isSingleLine = true
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        }
        val container = FrameLayout(this).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.search_title)
            .setView(container)
            .setPositiveButton(R.string.search_go) { _, _ -> runSearch(input.text.toString()) }
            .setNegativeButton(R.string.cancel, null)
            .create()
        input.setOnEditorActionListener { _, _, _ ->
            runSearch(input.text.toString()); dialog.dismiss(); true
        }
        dialog.show()
        input.requestFocus()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    private fun runSearch(term: String) {
        if (term.isBlank()) return
        hideNews()
        webView.loadUrl(ShopConfig.searchUrl(term))
    }

    private fun setupBackHandling() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val popup = popupWebView
                when {
                    popup != null && popup.canGoBack() -> popup.goBack()
                    popup != null -> closePopup()
                    newsContainer.visibility == View.VISIBLE -> {
                        hideNews()
                        suppressNavSelection = true
                        bottomNav.selectedItemId = ShopConfig.tabForUrl(webView.url) ?: R.id.nav_home
                        suppressNavSelection = false
                    }
                    webView.canGoBack() -> webView.goBack()
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        })
    }

    // ---------- Links ----------

    private fun handleUrl(view: WebView, uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase()
        if (scheme == "http" || scheme == "https") {
            if (ShopConfig.isInAppHost(uri.host)) return false // in der WebView laden
            openExternal(uri)
            return true
        }
        if (scheme == "intent") {
            try {
                val intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                intent.addCategory(Intent.CATEGORY_BROWSABLE)
                intent.component = null
                intent.selector = null
                startActivity(intent)
            } catch (e: Exception) {
                val fallback = try {
                    Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                        .getStringExtra("browser_fallback_url")
                } catch (_: Exception) { null }
                if (fallback != null) view.loadUrl(fallback) else toast(R.string.no_app_for_link)
            }
            return true
        }
        // mailto:, tel:, whatsapp: usw.
        openExternal(uri)
        return true
    }

    private fun openExternal(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            toast(R.string.no_app_for_link)
        }
    }

    private inner class ShopWebViewClient : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            handleUrl(view, request.url)

        override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
            if (view === webView) {
                mainFrameError = false
                syncBottomNav(url)
            }
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (view !== webView) return
            swipeRefresh.isRefreshing = false
            if (!mainFrameError) offlineView.visibility = View.GONE
            view.evaluateJavascript(AppBridge.INJECT_JS, null)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame && view === webView) {
                mainFrameError = true
                swipeRefresh.isRefreshing = false
                offlineView.visibility = View.VISIBLE
            }
        }
    }

    private inner class ShopChromeClient : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            if (view !== webView) return
            progress.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
            progress.setProgressCompat(newProgress, true)
        }

        // Popups (z. B. PayPal-Fenster) in einer eigenen WebView über der Seite öffnen
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            closePopup()
            val popup = WebView(this@MainActivity)
            setupWebView(popup)
            popup.layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            popupContainer.addView(popup)
            popupContainer.visibility = View.VISIBLE
            popupWebView = popup
            val transport = resultMsg.obj as WebView.WebViewTransport
            transport.webView = popup
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView) {
            if (window === popupWebView) closePopup()
        }

        override fun onShowFileChooser(
            view: WebView,
            callback: ValueCallback<Array<Uri>>,
            params: FileChooserParams
        ): Boolean {
            filePathCallback?.onReceiveValue(null)
            filePathCallback = callback
            showUploadChooser(params)
            return true
        }
    }

    private fun closePopup() {
        popupWebView?.let {
            popupContainer.removeView(it)
            it.destroy()
        }
        popupWebView = null
        popupContainer.visibility = View.GONE
    }

    // ---------- Foto-Upload ----------

    private fun showUploadChooser(params: WebChromeClient.FileChooserParams) {
        val accept = params.acceptTypes.filter { it.isNotBlank() }
        val imagesOnly = accept.isNotEmpty() && accept.all { it.startsWith("image/") || it.matches(Regex("\\.(jpe?g|png|gif|webp|heic)", RegexOption.IGNORE_CASE)) }
        val multiple = params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE

        val options = mutableListOf(getString(R.string.upload_camera), getString(R.string.upload_gallery))
        if (!imagesOnly) options += getString(R.string.upload_files)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.upload_title)
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> launchCamera()
                    1 -> {
                        val req = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        if (multiple) pickImages.launch(req) else pickImage.launch(req)
                    }
                    2 -> pickDocument.launch(if (accept.isEmpty()) arrayOf("*/*") else accept.map { mimeFor(it) }.toTypedArray())
                }
            }
            .setOnCancelListener { deliverFiles(null) }
            .show()
    }

    private fun mimeFor(type: String): String = when {
        type.contains('/') -> type
        type.equals(".pdf", true) -> "application/pdf"
        type.matches(Regex("\\.(jpe?g|png|gif|webp|heic)", RegexOption.IGNORE_CASE)) -> "image/*"
        else -> "*/*"
    }

    private fun launchCamera() {
        try {
            val dir = File(cacheDir, "camera").apply { mkdirs() }
            val file = File.createTempFile("foto_", ".jpg", dir)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            cameraImageUri = uri
            takePicture.launch(uri)
        } catch (e: Exception) {
            toast(R.string.no_app_for_link)
            deliverFiles(null)
        }
    }

    private fun deliverFiles(uris: Array<Uri>?) {
        filePathCallback?.onReceiveValue(uris)
        filePathCallback = null
    }

    // ---------- Downloads (z. B. GRATIS-Download-Vorlagen) ----------

    private fun startDownload(url: String, userAgent: String, contentDisposition: String?, mimeType: String?) {
        try {
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType)
                addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url))
                addRequestHeader("User-Agent", userAgent)
                setTitle(fileName)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            }
            (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
            toast(R.string.download_started)
        } catch (_: Exception) {
            openExternal(Uri.parse(url))
        }
    }

    private fun toast(res: Int) = Toast.makeText(this, res, Toast.LENGTH_SHORT).show()
}
