package com.a2.browser

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.*

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var address: EditText
    private lateinit var root: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var status: TextView
    private val signup = "https://www.spotify.com/signup"
    private val tabs = mutableListOf<WebView>()
    private var resetting = false
    private val prefs by lazy { getSharedPreferences("shortcuts", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(25,25,25)) }
        root.setOnApplyWindowInsetsListener { v, i ->
            v.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom)
            i
        }
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        status = TextView(this).apply { textSize = 12f; setTextColor(Color.LTGRAY) }
        root.addView(status)
        address = EditText(this).apply {
            singleLine()
            hint = "HTTPS address"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_GO) { navigate(text.toString()); true } else false
            }
        }
        root.addView(address)
        val nav = LinearLayout(this)
        fun button(label: String, action: () -> Unit) {
            nav.addView(Button(this).apply { text = label; isAllCaps = false; setOnClickListener { if (!resetting) action() } }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        button("‹") { if (web.canGoBack()) web.goBack() }
        button("›") { if (web.canGoForward()) web.goForward() }
        button("↻") { web.reload() }
        button("Tabs") { tabMenu() }
        button("Links") { links() }
        root.addView(nav)
        root.addView(Button(this).apply {
            text = "Clear data & signup"
            setOnClickListener { if (!resetting) AlertDialog.Builder(this@MainActivity)
                .setMessage("Clear this app's browsing data and close all tabs?")
                .setNegativeButton("Cancel", null).setPositiveButton("Clear") { _, _ -> reset() }.show() }
        })
        setContentView(root)
        newTab(signup)
    }
    private fun EditText.singleLine() { setSingleLine(true) }
    private fun newTab(url: String) {
        val view = WebView(this)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean =
                request.url.scheme != "https"
            override fun onPageFinished(v: WebView, url: String) {
                if (v === web && !resetting) { address.setText(url); status.text = "Ready" }
            }
            override fun onReceivedError(v: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame && v === web) status.text = "Page error: " + error.errorCode
            }
        }
        tabs.add(view)
        select(view)
        view.loadUrl(url)
    }
    private fun select(view: WebView) {
        content.removeAllViews()
        web = view
        content.addView(view, FrameLayout.LayoutParams(-1,-1))
        address.setText(view.url ?: "")
    }
    private fun valid(raw: String): String? {
        val s = raw.trim().let { if (it.contains("://")) it else "https://" + it }
        val uri = Uri.parse(s)
        return s.takeIf { uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null }
    }
    private fun navigate(raw: String) {
        if (resetting) return
        val url = valid(raw)
        if (url == null) { status.text = "Enter a valid HTTPS URL"; return }
        web.loadUrl(url)
        (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(address.windowToken, 0)
    }
    private fun tabMenu() {
        val options = tabs.mapIndexed { i, v -> "${i+1}. " + (v.title ?: v.url ?: "New tab") } + "New tab" + "Close current tab"
        AlertDialog.Builder(this).setItems(options.toTypedArray()) { _, i ->
            when {
                i < tabs.size -> select(tabs[i])
                i == tabs.size -> newTab(signup)
                tabs.size > 1 -> { val old = web; content.removeAllViews(); tabs.remove(old); old.destroy(); select(tabs.last()) }
            }
        }.show()
    }
    private fun links() {
        val saved = (1..3).map { prefs.getString("link$it", "") ?: "" }
        val labels = listOf("Spotify signup") + saved.mapIndexed { i, s -> "Link ${i+1}: " + s.ifBlank { "Not set" } } + "Edit shortcuts"
        AlertDialog.Builder(this).setItems(labels.toTypedArray()) { _, i ->
            when (i) {
                0 -> navigate(signup)
                4 -> {
                    val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    val fields = saved.mapIndexed { n, s -> EditText(this).apply { hint = "Link ${n+1}"; setText(s); panel.addView(this) } }
                    AlertDialog.Builder(this).setTitle("Edit shortcuts").setView(panel).setNegativeButton("Cancel", null)
                        .setPositiveButton("Save") { _, _ ->
                            val editor = prefs.edit()
                            fields.forEachIndexed { n, field -> editor.putString("link${n+1}", field.text.toString()) }
                            editor.apply()
                        }.show()
                }
                else -> if (saved[i-1].isNotBlank()) navigate(saved[i-1])
            }
        }.show()
    }
    private fun reset() {
        resetting = true
        status.text = "Clearing local browsing data…"
        content.removeAllViews()
        tabs.forEach { it.stopLoading(); it.clearHistory(); it.clearCache(true); it.clearFormData(); it.destroy() }
        tabs.clear()
        WebStorage.getInstance().deleteAllData()
        WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword()
        CookieManager.getInstance().removeAllCookies {
            CookieManager.getInstance().flush()
            if (!isFinishing && !isDestroyed) {
                resetting = false
                newTab(signup)
                status.text = "Local reset requested"
            }
        }
    }
    override fun onBackPressed() {
        if (resetting) return
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
    override fun onDestroy() {
        content.removeAllViews()
        tabs.forEach { it.destroy() }
        tabs.clear()
        super.onDestroy()
    }
}
