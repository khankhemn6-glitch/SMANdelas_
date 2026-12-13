package com.smandelas.batam.cbt.security

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.util.AttributeSet
import android.view.ActionMode
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView

class SecureExamWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.webViewStyle
) : WebView(context, attrs, defStyleAttr) {

    init {
        isLongClickable = false
        isHapticFeedbackEnabled = false
        setOnLongClickListener { true }
    }

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? {
        return null
    }

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? {
        return null
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configureSecureSettings() {
        setWebContentsDebuggingEnabled(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true

            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false

            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            setGeolocationEnabled(false)
            cacheMode = WebSettings.LOAD_NO_CACHE
            @Suppress("DEPRECATION")
            saveFormData = false
            loadWithOverviewMode = true
            useWideViewPort = true
        }
    }

    fun injectAntiCopyScript() {
        val script = """
            (function() {
                if (window.__sman18GuardInstalled) return;
                window.__sman18GuardInstalled = true;
                var style = document.createElement('style');
                style.textContent = '*:not(input):not(textarea):not([contenteditable="true"]) { -webkit-user-select: none !important; user-select: none !important; -webkit-touch-callout: none !important; }';
                (document.head || document.documentElement).appendChild(style);
                var isEditable = function(t) {
                    return t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.isContentEditable);
                };
                document.addEventListener('contextmenu', function(e) { e.preventDefault(); }, true);
                document.addEventListener('copy', function(e) { e.preventDefault(); }, true);
                document.addEventListener('cut', function(e) { if (!isEditable(e.target)) e.preventDefault(); }, true);
                document.addEventListener('paste', function(e) { e.preventDefault(); }, true);
                document.addEventListener('dragstart', function(e) { e.preventDefault(); }, true);
                document.addEventListener('beforeinput', function(e) {
                    if (e.inputType === 'insertFromPaste' || e.inputType === 'insertFromDrop') {
                        e.preventDefault();
                    }
                }, true);
            })();
        """.trimIndent()
        evaluateJavascript(script, null)
    }

    fun wipeAllData() {
        try {
            stopLoading()
            loadUrl("about:blank")
            clearHistory()
            clearFormData()
            clearCache(true)
            WebStorage.getInstance().deleteAllData()
            CookieManager.getInstance().apply {
                removeAllCookies(null)
                flush()
            }
        } catch (_: Exception) {
        }
    }
}
