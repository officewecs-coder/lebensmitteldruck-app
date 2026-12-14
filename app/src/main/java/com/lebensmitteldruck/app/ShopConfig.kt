package com.lebensmitteldruck.app

import android.content.Intent
import android.net.Uri

/** Zentrale Einstellungen: Shop-Adressen und erlaubte Domains. */
object ShopConfig {
    const val BASE_URL = "https://www.lebensmitteldruck.com"
    const val HOME_URL = "$BASE_URL/"
    const val CART_URL = "$BASE_URL/Warenkorb"
    const val WISHLIST_URL = "$BASE_URL/Wunschliste"
    const val ACCOUNT_URL = "$BASE_URL/jtl.php"
    const val OFFERS_URL = "$BASE_URL/Sonderangebote"
    const val NEW_PRODUCTS_URL = "$BASE_URL/Neu-im-Sortiment"
    const val TOP_URL = "$BASE_URL/Top-Angebote"
    const val NEWS_URL = "$BASE_URL/Neues-bei-Lebensmitteldruckcom"
    const val NEWSLETTER_URL = "$BASE_URL/Newsletter"
    const val RSS_URL = "$BASE_URL/rss.xml"
    const val USER_AGENT_SUFFIX = "LebensmitteldruckApp"

    fun searchUrl(term: String) = "$BASE_URL/?qs=" + Uri.encode(term.trim())

    /**
     * Domains, die in der App bleiben: der Shop selbst und die Zahlungsanbieter,
     * damit der Checkout nach der Zahlung in die App zurückkehrt.
     */
    private val inAppHosts = listOf(
        "lebensmitteldruck.com",
        "paypal.com", "paypalobjects.com", "paypal.me",
        "mollie.com",
        "pay.google.com",
        "klarna.com", "sofort.com"
    )

    fun isInAppHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return inAppHosts.any { d -> h == d || h.endsWith(".$d") }
    }

    fun urlFromIntent(intent: Intent?): String? {
        val data = intent?.data ?: return null
        if (intent.action != Intent.ACTION_VIEW) return null
        return if (data.scheme == "https" && data.host?.endsWith("lebensmitteldruck.com") == true) data.toString() else null
    }

    fun tabForUrl(url: String?): Int? {
        val u = url?.lowercase() ?: return null
        if (!u.contains("lebensmitteldruck.com")) return null
        val path = Uri.parse(u).path?.trimEnd('/') ?: ""
        return when {
            u.contains("qs=") || path.startsWith("/search") -> R.id.nav_search
            path.isEmpty() || path == "/index.php" -> R.id.nav_home
            path.contains("warenkorb") -> R.id.nav_cart
            path.contains("jtl.php") || path.contains("anmeldung") || path.contains("konto") || path.contains("registrieren") -> R.id.nav_account
            else -> null
        }
    }
}
