package com.lebensmitteldruck.app

import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Xml
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.text.HtmlCompat
import androidx.core.widget.NestedScrollView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Reiter „Aktuell“: Angebote, Neuheiten, News und Newsletter des Shops.
 * Die Liste kommt aus dem RSS-Feed des JTL-Shops (/rss.xml), alles andere sind Shop-Seiten.
 * Was im Shop veröffentlicht wird, erscheint so automatisch in der App.
 */
class NewsScreen(
    private val context: Context,
    private val openUrl: (String) -> Unit,
    private val onUnreadChanged: (Boolean) -> Unit
) {
    data class Item(val title: String, val link: String, val description: String, val date: Date?)

    private val prefs = context.getSharedPreferences("aktuell", Context.MODE_PRIVATE)
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val loading = ProgressBar(context).apply { isIndeterminate = true }
    private val refresh = SwipeRefreshLayout(context)

    val view: View = refresh.apply {
        setColorSchemeResources(R.color.ld_primary, R.color.ld_orange)
        setBackgroundColor(ContextCompat.getColor(context, R.color.ld_light))
        setOnRefreshListener { load(markRead = true) }
        addView(NestedScrollView(context).apply {
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(24))
                addView(heading(context.getString(R.string.news_title), 22f))
                addView(quickLinks())
                addView(newsletterCard())
                addView(heading(context.getString(R.string.news_latest), 18f).apply {
                    setPadding(0, dp(20), 0, dp(8))
                })
                addView(loading, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(16) })
                addView(list)
            })
        })
    }

    /** Beim Öffnen des Reiters aufrufen. */
    fun show() = load(markRead = true)

    /** Beim App-Start aufrufen: prüft nur, ob es Neues gibt (Punkt am Reiter). */
    fun checkForNew() = load(markRead = false)

    private fun load(markRead: Boolean) {
        io.execute {
            val items = try { fetch() } catch (_: Exception) { null }
            main.post {
                refresh.isRefreshing = false
                loading.visibility = View.GONE
                if (items == null) {
                    if (markRead) showMessage(context.getString(R.string.news_error))
                    return@post
                }
                val newest = items.mapNotNull { it.date?.time }.maxOrNull() ?: 0L
                if (markRead) {
                    render(items)
                    prefs.edit { putLong(KEY_SEEN, newest) }
                    onUnreadChanged(false)
                } else {
                    onUnreadChanged(newest > prefs.getLong(KEY_SEEN, 0L))
                }
            }
        }
    }

    private fun fetch(): List<Item> {
        val conn = URL(ShopConfig.RSS_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("User-Agent", ShopConfig.USER_AGENT_SUFFIX + "/" + BuildConfig.VERSION_NAME)
        try {
            conn.inputStream.use { stream ->
                val parser = Xml.newPullParser()
                parser.setInput(stream, null)
                val result = mutableListOf<Item>()
                var title = ""; var link = ""; var desc = ""; var date: Date? = null
                var inItem = false
                var tag: String? = null
                while (parser.next() != XmlPullParser.END_DOCUMENT) {
                    when (parser.eventType) {
                        XmlPullParser.START_TAG -> {
                            tag = parser.name
                            if (tag == "item") { inItem = true; title = ""; link = ""; desc = ""; date = null }
                        }
                        XmlPullParser.TEXT -> if (inItem) when (tag) {
                            "title" -> title += parser.text
                            "link" -> link += parser.text
                            "description" -> desc += parser.text
                            "pubDate" -> date = parseDate(parser.text.trim()) ?: date
                        }
                        XmlPullParser.END_TAG -> {
                            if (parser.name == "item") {
                                inItem = false
                                if (link.isNotBlank()) result += Item(title.trim(), link.trim(), clean(desc), date)
                            }
                            tag = null
                        }
                    }
                }
                return result.sortedByDescending { it.date?.time ?: 0L }.take(MAX_ITEMS)
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseDate(s: String): Date? = try {
        SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.ENGLISH).parse(s)
    } catch (_: Exception) { null }

    private fun clean(html: String): String =
        HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().replace(Regex("\\s+"), " ").trim()

    // ---------- Darstellung ----------

    private fun render(items: List<Item>) {
        list.removeAllViews()
        if (items.isEmpty()) { showMessage(context.getString(R.string.news_empty)); return }
        val fmt = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY)
        items.forEach { item ->
            list.addView(card {
                addView(TextView(context).apply {
                    text = item.title
                    setTextColor(ContextCompat.getColor(context, R.color.ld_dark))
                    textSize = 16f
                    setTypeface(typeface, Typeface.BOLD)
                    maxLines = 3
                    ellipsize = TextUtils.TruncateAt.END
                })
                if (item.description.isNotBlank()) addView(TextView(context).apply {
                    text = item.description
                    setTextColor(ContextCompat.getColor(context, R.color.ld_text))
                    textSize = 14f
                    maxLines = 3
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(4), 0, 0)
                })
                item.date?.let { d ->
                    addView(TextView(context).apply {
                        text = fmt.format(d)
                        setTextColor(ContextCompat.getColor(context, R.color.ld_primary))
                        textSize = 12f
                        setPadding(0, dp(6), 0, 0)
                    })
                }
            }.apply { setOnClickListener { openUrl(item.link) } })
        }
    }

    private fun showMessage(msg: String) {
        list.removeAllViews()
        list.addView(TextView(context).apply {
            text = msg
            setTextColor(ContextCompat.getColor(context, R.color.ld_text))
            setPadding(0, dp(8), 0, 0)
        })
    }

    private fun heading(text: String, size: Float) = TextView(context).apply {
        this.text = text
        textSize = size
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(ContextCompat.getColor(context, R.color.ld_dark))
    }

    private fun quickLinks() = ChipGroup(context).apply {
        setPadding(0, dp(12), 0, dp(4))
        listOf(
            R.string.news_offers to ShopConfig.OFFERS_URL,
            R.string.news_new_products to ShopConfig.NEW_PRODUCTS_URL,
            R.string.news_top to ShopConfig.TOP_URL,
            R.string.news_shop_news to ShopConfig.NEWS_URL
        ).forEach { (label, url) ->
            addView(Chip(context).apply {
                text = context.getString(label)
                setOnClickListener { openUrl(url) }
            })
        }
    }

    private fun newsletterCard() = card {
        addView(TextView(context).apply {
            text = context.getString(R.string.news_newsletter_title)
            setTextColor(ContextCompat.getColor(context, R.color.white))
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        })
        addView(TextView(context).apply {
            text = context.getString(R.string.news_newsletter_text)
            setTextColor(ContextCompat.getColor(context, R.color.white))
            setPadding(0, dp(4), 0, 0)
        })
    }.apply {
        setCardBackgroundColor(ContextCompat.getColor(context, R.color.ld_primary))
        setOnClickListener { openUrl(ShopConfig.NEWSLETTER_URL) }
    }

    private fun card(content: LinearLayout.() -> Unit) = MaterialCardView(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }
        radius = dp(12).toFloat()
        cardElevation = 0f
        strokeWidth = 0
        isClickable = true
        isFocusable = true
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            content()
        })
    }

    companion object {
        private const val KEY_SEEN = "newest_seen"
        private const val MAX_ITEMS = 30
    }
}
