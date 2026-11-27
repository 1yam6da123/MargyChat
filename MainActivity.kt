package com.lyambda123.margychat

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.view.View
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private lateinit var progress: ProgressBar
    private lateinit var errorPanel: View
    private val iconLayoutScript by lazy {
        resources.openRawResource(R.raw.icon_layout).bufferedReader().use { it.readText() }
    }
    private var popup: WebView? = null
    private var failedUrl: String? = null
    private var pendingFiles: ValueCallback<Array<Uri>>? = null
    private val historyBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            web.goBack()
        }
    }
    private val chooseFiles = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        val files = if (result.resultCode == RESULT_OK && data != null) {
            val items = data.clipData
            val uris = if (items == null) listOfNotNull(data.data) else
                (0 until items.itemCount).mapNotNull { items.getItemAt(it).uri }
            uris.distinct().filter { it.scheme == "content" }.toTypedArray().takeIf { it.isNotEmpty() }
        } else null
        pendingFiles?.onReceiveValue(files)
        pendingFiles = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }

        web = findViewById(R.id.web)
        progress = findViewById(R.id.progress)
        errorPanel = findViewById(R.id.error_panel)
        onBackPressedDispatcher.addCallback(this, historyBack)
        findViewById<View>(R.id.retry).setOnClickListener { reload() }
        findViewById<View>(R.id.more).setOnClickListener { showMenu(it) }

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportMultipleWindows(true)
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            useWideViewPort = true
            loadWithOverviewMode = true
            if (Build.VERSION.SDK_INT >= 33) isAlgorithmicDarkeningAllowed = false
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false)
        web.setBackgroundColor(getColor(R.color.surface))
        web.webViewClient = SiteNavigation()
        web.webChromeClient = SiteChrome()

        val session = savedInstanceState?.getBundle(WEB_STATE)
        val retryUrl = savedInstanceState?.getString(FAILED_URL)
        if (retryUrl != null && isSite(Uri.parse(retryUrl))) {
            web.loadUrl(retryUrl)
        } else if (session == null || web.restoreState(session) == null) {
            web.loadUrl(HOME)
        }
        updateHistory()
    }

    private fun isSite(uri: Uri) = uri.scheme.equals("https", true) &&
        uri.host.equals(HOST, true) && uri.port in listOf(-1, 443) && uri.encodedUserInfo == null

    private fun openExternal(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            val username = if (uri.scheme == "tg" && uri.host == "resolve")
                uri.getQueryParameter("domain") else null
            if (username != null && username.matches(Regex("[A-Za-z0-9_]+"))) {
                val link = Uri.Builder().scheme("https").authority("t.me").appendPath(username)
                for (key in uri.queryParameterNames - "domain") {
                    for (value in uri.getQueryParameters(key)) link.appendQueryParameter(key, value)
                }
                openExternal(link.build())
            } else {
                Toast.makeText(this, R.string.no_handler, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun reload() {
        val retryUrl = failedUrl
        if (retryUrl != null) web.loadUrl(retryUrl) else web.reload()
    }

    private fun showMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menuInflater.inflate(R.menu.actions, popup.menu)
        popup.setOnMenuItemClickListener {
            when (it.itemId) {
                R.id.refresh -> reload()
                R.id.browser -> {
                    val uri = Uri.parse(failedUrl ?: web.url ?: HOME)
                    openExternal(if (isSite(uri)) uri else Uri.parse(HOME))
                }
                R.id.about -> android.app.AlertDialog.Builder(this)
                    .setTitle(R.string.app_name).setMessage(R.string.about_text)
                    .setPositiveButton(android.R.string.ok, null).show()
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
        popup.show()
    }

    private fun updateHistory() {
        historyBack.isEnabled = web.canGoBack()
    }

    private fun showLoadError(uri: Uri) {
        failedUrl = if (isSite(uri)) uri.toString() else HOME
        web.visibility = View.INVISIBLE
        errorPanel.visibility = View.VISIBLE
        progress.visibility = View.INVISIBLE
        updateHistory()
    }

    private inner class SiteNavigation : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            val uri = request.url
            if (isSite(uri)) return false
            if (request.hasGesture() && uri.scheme?.lowercase() in setOf("https", "http", "mailto", "tel", "tg")) {
                openExternal(uri)
            }
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            failedUrl = null
            errorPanel.visibility = View.GONE
            web.visibility = View.VISIBLE
            updateHistory()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) = updateHistory()
        override fun onPageFinished(view: WebView, url: String?) {
            if (failedUrl == null && url != null && isSite(Uri.parse(url))) {
                view.evaluateJavascript(iconLayoutScript, null)
            }
            updateHistory()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) showLoadError(request.url)
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (request.isForMainFrame && response.statusCode >= 500) showLoadError(request.url)
        }
    }

    private inner class SiteChrome : WebChromeClient() {
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            if (!isUserGesture || view !== web || !isSite(Uri.parse(view.url ?: return false))) return false
            val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
            closePopup()
            val child = WebView(this@MainActivity)
            val navigation = PopupNavigation { address -> openExternal(Uri.parse(address)) }
            child.settings.allowFileAccess = false
            child.settings.allowContentAccess = false
            child.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                    !request.isForMainFrame || navigation.intercept(request.url.toString())

                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    if (url != null && navigation.intercept(url)) view.stopLoading()
                }
            }
            child.webChromeClient = this
            popup = child
            transport.webView = child
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView) {
            if (window === popup) web.post { if (window === popup) closePopup() }
        }

        override fun onProgressChanged(view: WebView, newProgress: Int) {
            if (view !== web) return
            progress.progress = newProgress
            progress.visibility = if (newProgress in 1..99 && failedUrl == null) View.VISIBLE else View.INVISIBLE
        }

        override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>,
                                       params: FileChooserParams): Boolean {
            if (view !== web) return false
            pendingFiles?.onReceiveValue(null)
            pendingFiles = callback
            val allowed = params.acceptTypes.flatMap { it.split(',') }
                .map { it.trim() }.filter { '/' in it }.distinct()
            val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = allowed.singleOrNull() ?: "*/*"
                if (allowed.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, allowed.toTypedArray())
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
            }
            try {
                chooseFiles.launch(picker)
            } catch (_: ActivityNotFoundException) {
                pendingFiles = null
                callback.onReceiveValue(null)
                Toast.makeText(this@MainActivity, R.string.no_handler, Toast.LENGTH_SHORT).show()
            }
            return true
        }
    }

    private fun closePopup() {
        val child = popup ?: return
        popup = null
        child.stopLoading()
        child.destroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        val session = Bundle()
        web.saveState(session)
        outState.putBundle(WEB_STATE, session)
        outState.putString(FAILED_URL, failedUrl)
        super.onSaveInstanceState(outState)
    }

    override fun onPause() {
        web.onPause()
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
    }

    override fun onDestroy() {
        pendingFiles?.onReceiveValue(null)
        pendingFiles = null
        closePopup()
        (web.parent as? android.view.ViewGroup)?.removeView(web)
        web.destroy()
        super.onDestroy()
    }

    private companion object {
        const val HOST = "chat.narez.xyz"
        const val HOME = "https://$HOST/"
        const val WEB_STATE = "web_state"
        const val FAILED_URL = "failed_url"
    }
}
