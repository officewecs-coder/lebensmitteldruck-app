package com.lebensmitteldruck.app

import android.content.Context
import android.content.Intent
import android.webkit.JavascriptInterface

/**
 * Schnittstelle zwischen Shop-Seite und App (window.LDApp im Browser).
 * Der Shop kann damit App-Nutzer erkennen und z. B. App-Bonuspunkte vergeben
 * oder Elemente ausblenden, die in der App doppelt wären.
 */
class AppBridge(private val context: Context) {

    @JavascriptInterface
    fun isApp(): Boolean = true

    @JavascriptInterface
    fun platform(): String = "android"

    @JavascriptInterface
    fun appVersion(): String = BuildConfig.VERSION_NAME

    @JavascriptInterface
    fun share(title: String?, url: String?) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title ?: "")
            putExtra(Intent.EXTRA_TEXT, listOfNotNull(title, url).joinToString("\n"))
        }
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    companion object {
        const val NAME = "LDApp"

        /** Wird nach jedem Seitenaufruf ausgeführt: CSS-Klasse für App-spezifische Anpassungen im Template. */
        const val INJECT_JS = """
            (function(){
              document.documentElement.classList.add('ld-app','ld-app-android');
              window.dispatchEvent(new Event('ldapp:ready'));
            })();
        """
    }
}
