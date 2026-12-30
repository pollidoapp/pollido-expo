package com.pollido.sdk

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Sunucunun ürettiği popup HTML'ini (utils/popup/app.js) uygulamanın üstünde şeffaf bir WebView'da gösterir.
 *
 * Güvenlik: popup içindeki hiçbir link WebView'da açılmaz. Buton ve kapatma tıklamaları
 * (`data-mh-action`) uygulamaya iletilir; link LinkPolicy kuralından geçer.
 */
internal class PopupPresenter : PopupPresenting {
    private var dialog: Dialog? = null
    private var webView: WebView? = null

    override val isShowing: Boolean get() = dialog != null

    @SuppressLint("SetJavaScriptEnabled")
    override fun show(html: String, onLoad: () -> Unit, onAction: (PollidoLinkAction, String?) -> Unit): Boolean {
        if (isShowing) return false
        val activity = ActivityTracker.current ?: run {
            Log.warn("Popup gösterilemedi: açık bir ekran yok")
            return false
        }
        var acted = false
        fun act(action: PollidoLinkAction, url: String?) {
            if (acted) return
            acted = true
            onAction(action, url)
        }

        val dialog = Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar)
        val web = try {
            WebView(activity)
        } catch (e: RuntimeException) { // WebView güncelleniyor veya cihazda yok
            Log.warn("Popup gösterilemedi: ${e.message}")
            return false
        }
        web.setBackgroundColor(Color.TRANSPARENT)
        web.isVerticalScrollBarEnabled = false
        web.isHorizontalScrollBarEnabled = false
        web.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = false
            textZoom = 100 // telefonun yazı boyutu ayarı popup düzenini bozmasın
        }
        web.addJavascriptInterface(Bridge { action, url -> act(action, url) }, BRIDGE)
        web.webViewClient = object : WebViewClient() {
            private var loaded = false

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun onPageFinished(view: WebView, url: String?) {
                if (loaded || !isShowing) return
                loaded = true
                view.evaluateJavascript(BRIDGE_SCRIPT, null)
                onLoad()
            }

            // WebView süreci çökerse uygulama da çökmesin
            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                Log.warn("Popup kapandı: WebView süreci durdu")
                dismiss()
                return true
            }
        }

        dialog.setContentView(web, ViewGroup.LayoutParams(MATCH, MATCH))
        dialog.setOnCancelListener { act(PollidoLinkAction.CLOSE, null) } // geri tuşu
        dialog.setCanceledOnTouchOutside(false)
        dialog.window?.apply {
            setLayout(MATCH, MATCH)
            addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                attributes = attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        try {
            dialog.show()
        } catch (e: WindowManager.BadTokenException) { // activity bu sırada kapandı
            Log.warn("Popup gösterilemedi: ${e.message}")
            web.destroy()
            return false
        }
        this.dialog = dialog
        webView = web
        showing = this
        owner = activity
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
        return true
    }

    override fun dismiss() {
        val dialog = dialog ?: return
        val web = webView
        this.dialog = null
        webView = null
        showing = null
        owner = null
        dialog.setOnCancelListener(null)
        try {
            dialog.dismiss()
        } catch (e: IllegalArgumentException) { // penceresi activity ile birlikte kapanmış
            Log.debug("Popup zaten kapanmış")
        }
        web?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            it.destroy()
        }
    }

    private class Bridge(private val onAction: (PollidoLinkAction, String?) -> Unit) {
        @JavascriptInterface
        fun post(action: String?, url: String?) {
            val value = when (action) {
                "click" -> PollidoLinkAction.CLICK
                "close" -> PollidoLinkAction.CLOSE
                else -> return
            }
            MainExecutor.execute { onAction(value, url) } // WebView kendi thread'inden çağırır
        }
    }

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val BRIDGE = "PollidoBridge"

        // Aynı adlar sunucuda (utils/popup/shared.js), web ve iOS SDK'larında da kullanılır
        private const val BRIDGE_SCRIPT = """
            document.addEventListener('click', function (event) {
              var el = event.target && event.target.closest ? event.target.closest('[data-mh-action]') : null;
              if (!el) return;
              event.preventDefault();
              event.stopPropagation();
              PollidoBridge.post(el.getAttribute('data-mh-action'), el.getAttribute('data-mh-url'));
            }, true);
        """

        private var showing: PopupPresenter? = null
        private var owner: Activity? = null

        /** Popup'ın üstünde durduğu ekran kapandı */
        fun activityDestroyed(activity: Activity) {
            if (owner === activity) showing?.dismiss()
        }
    }
}
