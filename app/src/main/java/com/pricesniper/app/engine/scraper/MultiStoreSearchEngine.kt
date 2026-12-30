package com.pricesniper.app.engine.scraper

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.pricesniper.app.data.model.Store
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

data class SearchCandidate(
    val store: Store,
    val matchedTitle: String,
    val price: Double,
    val productUrl: String
)

enum class StoreSearchStatus {
    PENDING,
    SEARCHING,
    FOUND,
    NO_MATCH,
    ERROR
}

data class StoreSearchResult(
    val store: Store,
    val status: StoreSearchStatus = StoreSearchStatus.PENDING,
    val candidates: List<SearchCandidate> = emptyList(),
    val errorMessage: String = ""
)

/**
 * Runs headless off-screen WebView searches across all 5 supported Indian stores
 * and extracts the top 1-2 matching product results per store.
 */
object MultiStoreSearchEngine {

    private const val STORE_TIMEOUT_MS = 16_000L
    private const val POLL_INTERVAL_MS = 750L
    private const val MAX_POLL_ATTEMPTS = 12

    suspend fun searchAllStores(
        context: Context,
        query: String,
        stores: List<Store> = Store.entries,
        onStoreUpdate: (StoreSearchResult) -> Unit
    ): List<StoreSearchResult> {
        val cleanQuery = query.trim()
        val appContext = context.applicationContext
        val results = mutableListOf<StoreSearchResult>()

        for (store in stores) {
            onStoreUpdate(StoreSearchResult(store = store, status = StoreSearchStatus.SEARCHING))
            val searchUrl = store.buildSearchUrl(cleanQuery)
            val result = withTimeoutOrNull(STORE_TIMEOUT_MS) {
                searchSingleStore(appContext, store, searchUrl, cleanQuery)
            } ?: StoreSearchResult(
                store = store,
                status = StoreSearchStatus.ERROR,
                errorMessage = "Timed out searching ${store.displayName}"
            )
            results.add(result)
            onStoreUpdate(result)
        }
        return results
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun searchSingleStore(
        appContext: Context,
        store: Store,
        searchUrl: String,
        query: String
    ): StoreSearchResult = suspendCancellableCoroutine { cont ->
        val handler = Handler(Looper.getMainLooper())
        var webView: WebView? = null
        var settled = false
        var pollCount = 0
        var pageFinishedOnce = false

        fun destroyWebView() {
            handler.post {
                runCatching {
                    webView?.stopLoading()
                    webView?.loadUrl("about:blank")
                    webView?.destroy()
                }
                webView = null
            }
        }

        fun finish(res: StoreSearchResult) {
            if (settled) return
            settled = true
            destroyWebView()
            if (cont.isActive) cont.resume(res)
        }

        fun poll() {
            if (settled) return
            val wv = webView ?: return
            pollCount++
            val script = buildSearchScript(store, query)
            wv.evaluateJavascript(script) { raw ->
                if (settled) return@evaluateJavascript
                val candidates = parseCandidates(raw, store)
                val ready = candidates.isNotEmpty() && (pageFinishedOnce || pollCount >= 4)
                val exhausted = pollCount >= MAX_POLL_ATTEMPTS

                when {
                    ready -> finish(
                        StoreSearchResult(
                            store = store,
                            status = StoreSearchStatus.FOUND,
                            candidates = candidates
                        )
                    )
                    exhausted -> finish(
                        if (candidates.isNotEmpty()) {
                            StoreSearchResult(
                                store = store,
                                status = StoreSearchStatus.FOUND,
                                candidates = candidates
                            )
                        } else {
                            StoreSearchResult(
                                store = store,
                                status = StoreSearchStatus.NO_MATCH,
                                errorMessage = "No match extracted — add URL manually"
                            )
                        }
                    )
                    else -> handler.postDelayed({ poll() }, POLL_INTERVAL_MS)
                }
            }
        }

        cont.invokeOnCancellation {
            settled = true
            destroyWebView()
        }

        handler.post {
            runCatching {
                val wv = WebView(appContext)
                webView = wv

                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cm.setAcceptThirdPartyCookies(wv, true)

                with(wv.settings) {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    loadsImagesAutomatically = false
                    blockNetworkImage = true
                    userAgentString = PriceScraperEngine.MOBILE_USER_AGENT
                    cacheMode = WebSettings.LOAD_DEFAULT
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    useWideViewPort = true
                    loadWithOverviewMode = true
                }

                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (!pageFinishedOnce) {
                            pageFinishedOnce = true
                            handler.postDelayed({ poll() }, 1000L)
                        }
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        super.onReceivedError(view, request, error)
                        if (request?.isForMainFrame == true && pollCount == 0) {
                            finish(
                                StoreSearchResult(
                                    store = store,
                                    status = StoreSearchStatus.ERROR,
                                    errorMessage = error?.description?.toString() ?: "Network error"
                                )
                            )
                        }
                    }
                }

                wv.loadUrl(searchUrl)
                handler.postDelayed({
                    if (!pageFinishedOnce && !settled) poll()
                }, 4000L)
            }.onFailure { err ->
                finish(
                    StoreSearchResult(
                        store = store,
                        status = StoreSearchStatus.ERROR,
                        errorMessage = err.message ?: "WebView init error"
                    )
                )
            }
        }
    }

    private fun parseCandidates(raw: String?, store: Store): List<SearchCandidate> {
        if (raw.isNullOrBlank() || raw == "null") return emptyList()
        return runCatching {
            val unquoted = if (raw.startsWith("\"") && raw.endsWith("\"")) {
                JSONObject("{\"v\":$raw}").getString("v")
            } else {
                raw
            }
            val arr = JSONArray(unquoted)
            val list = mutableListOf<SearchCandidate>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim()
                val price = obj.optDouble("price", 0.0)
                val url = obj.optString("url", "").trim()
                if (url.startsWith("http") && title.isNotBlank()) {
                    list.add(
                        SearchCandidate(
                            store = store,
                            matchedTitle = title.take(120),
                            price = price,
                            productUrl = url
                        )
                    )
                }
            }
            list.take(2)
        }.getOrElse { emptyList() }
    }

    private fun buildSearchScript(store: Store, query: String): String {
        val safeBase = store.baseUrl.replace("'", "\\'")
        val queryTokens = query.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 2 }
            .distinct()
            .take(6)
        val tokensJson = queryTokens.joinToString(",") { "'$it'" }

        val cardSelectors = when (store) {
            Store.AMAZON_IN -> listOf("[data-component-type='s-search-result']", "div.s-result-item[data-asin]")
            Store.FLIPKART -> listOf("div[data-id]", "div._1AtVbE", "a._1fQZEK", "a.CGtC98", "div.tUxRFH")
            Store.CROMA -> listOf("li.product-item", "div.cp-product", "div.product-info")
            Store.RELIANCE_DIGITAL -> listOf("li.grid", "div.sp", "div.slider-text", "div.card-wrapper")
            Store.MYNTRA -> listOf("li.product-base", "a[href*='/buy']")
        }
        val linkSelectors = when (store) {
            Store.AMAZON_IN -> listOf("h2 a[href]", "a.a-link-normal[href*='/dp/']", "a[href*='/dp/']")
            Store.FLIPKART -> listOf("a[href*='/p/']", "a.CGtC98", "a._1fQZEK", "a.VJA3rP", "a")
            Store.CROMA -> listOf("h3 a[href]", "a[href*='/p/']", "a[href]")
            Store.RELIANCE_DIGITAL -> listOf("a[href*='/p/']", "a[href]")
            Store.MYNTRA -> listOf("a[href*='/buy']", "a[href]")
        }
        val priceSelectors = when (store) {
            Store.AMAZON_IN -> listOf(".a-price .a-offscreen", ".a-price-whole")
            Store.FLIPKART -> listOf("div.Nx9bqj", "div._30jeq3", "span.price")
            Store.CROMA -> listOf("span.amount", ".new-price")
            Store.RELIANCE_DIGITAL -> listOf("span.TextWeb__Text-sc-1cyx778-0", "span.gimCrs", "span[class*='price']")
            Store.MYNTRA -> listOf("span.product-discountedPrice", "div.product-price span", "span.product-price")
        }

        return """
(function() {
  try {
    var base = '$safeBase';
    var tokens = [$tokensJson];
    var cardSelectors = ${toJsArray(cardSelectors)};
    var linkSelectors = ${toJsArray(linkSelectors)};
    var priceSelectors = ${toJsArray(priceSelectors)};

    function absUrl(href) {
      if (!href) return '';
      if (href.indexOf('http://') === 0 || href.indexOf('https://') === 0) return href;
      if (href.indexOf('//') === 0) return 'https:' + href;
      if (href.indexOf('/') === 0) return base + href;
      return base + '/' + href;
    }

    function parsePrice(raw) {
      if (!raw) return 0;
      var cleaned = String(raw).replace(/,/g, '').replace(/\u00a0/g, ' ');
      var m = cleaned.match(/(\d{2,7}(?:\.\d{1,2})?)/);
      if (!m) return 0;
      var val = parseFloat(m[1]);
      return isFinite(val) && val > 10 ? val : 0;
    }

    function scoreTitle(title) {
      if (!title) return -1;
      var low = title.toLowerCase();
      var score = 0;
      for (var i = 0; i < tokens.length; i++) {
        if (low.indexOf(tokens[i]) !== -1) score += 2;
      }
      // Down-rank common accessory mismatches unless query asked for them
      var qStr = tokens.join(' ');
      var penalties = ['case', 'cover', 'pouch', 'earpad', 'cushion', 'cable', 'strap', 'screen guard', 'tempered glass', 'replacement'];
      for (var p = 0; p < penalties.length; p++) {
        if (low.indexOf(penalties[p]) !== -1 && qStr.indexOf(penalties[p]) === -1) {
          score -= 2;
        }
      }
      return score;
    }

    function extractFromCard(card) {
      var linkEl = null;
      if (card.tagName === 'A' && card.getAttribute('href')) {
        linkEl = card;
      } else {
        for (var l = 0; l < linkSelectors.length; l++) {
          var candidate = card.querySelector(linkSelectors[l]);
          if (candidate && candidate.getAttribute('href')) {
            linkEl = candidate;
            break;
          }
        }
      }
      if (!linkEl) return null;
      var url = absUrl(linkEl.getAttribute('href'));
      if (!url || url.indexOf('javascript:') === 0) return null;

      var title = '';
      var hEl = card.querySelector('h2, h3, h4, .product-title, .p__name, div.KzDlHZ, a.wjcEIp, h3.product-brand');
      if (hEl) title = (hEl.innerText || hEl.textContent || '').trim();
      var subEl = card.querySelector('.product-product');
      if (subEl) title = (title + ' ' + (subEl.innerText || '').trim()).trim();
      if (!title) title = (linkEl.getAttribute('title') || linkEl.innerText || '').trim();
      title = title.replace(/\s+/g, ' ').trim();
      if (title.length < 4) return null;

      var price = 0;
      for (var ps = 0; ps < priceSelectors.length; ps++) {
        var pn = card.querySelector(priceSelectors[ps]);
        if (pn) {
          price = parsePrice(pn.innerText || pn.textContent || '');
          if (price > 0) break;
        }
      }
      if (price === 0) {
        var cardText = (card.innerText || '').slice(0, 600);
        var rm = cardText.match(/[\u20B9]\s*([0-9][0-9,]{1,9}(?:\.\d{1,2})?)/);
        if (rm) price = parsePrice(rm[1]);
      }

      return {
        title: title.slice(0, 120),
        price: price,
        url: url,
        score: scoreTitle(title) + (price > 0 ? 1 : 0)
      };
    }

    var results = [];
    var seen = {};
    for (var s = 0; s < cardSelectors.length; s++) {
      var cards = document.querySelectorAll(cardSelectors[s]);
      for (var i = 0; i < cards.length && i < 24; i++) {
        var item = extractFromCard(cards[i]);
        if (!item) continue;
        var key = item.url.split('?')[0];
        if (seen[key]) continue;
        seen[key] = true;
        results.push(item);
      }
      if (results.length >= 4) break;
    }

    results.sort(function(a, b) { return b.score - a.score; });
    return JSON.stringify(results.slice(0, 2));
  } catch (e) {
    return JSON.stringify([]);
  }
})();
        """.trimIndent()
    }

    private fun toJsArray(items: List<String>): String {
        val escaped = items.joinToString(",") { item ->
            "'" + item.replace("\\", "\\\\").replace("'", "\\'") + "'"
        }
        return "[$escaped]"
    }
}
