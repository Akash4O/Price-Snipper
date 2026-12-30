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
import org.json.JSONObject
import kotlin.coroutines.resume

object PriceScraperEngine {

    const val MOBILE_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/129.0.6668.100 Mobile Safari/537.36"

    private const val SCRAPE_TIMEOUT_MS = 22_000L
    private const val POLL_INTERVAL_MS = 700L
    private const val MAX_POLL_ATTEMPTS = 18

    suspend fun scrapeProduct(
        context: Context,
        url: String,
        store: Store = Store.detectFromUrl(url) ?: Store.AMAZON_IN
    ): ScrapeResult {
        val adapter = SiteAdapterRegistry.forStore(store)
        val result = withTimeoutOrNull(SCRAPE_TIMEOUT_MS) {
            scrapeWithOffscreenWebView(context.applicationContext, url, adapter)
        }
        return result ?: ScrapeResult(
            success = false,
            store = store,
            url = url,
            errorMessage = "Timed out while loading product page"
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun scrapeWithOffscreenWebView(
        appContext: Context,
        url: String,
        adapter: SiteAdapter
    ): ScrapeResult = suspendCancellableCoroutine { cont ->
        val mainHandler = Handler(Looper.getMainLooper())
        var webView: WebView? = null
        var settled = false
        var pollCount = 0
        var pageFinishedOnce = false

        fun destroyWebView() {
            mainHandler.post {
                runCatching {
                    webView?.stopLoading()
                    webView?.loadUrl("about:blank")
                    webView?.destroy()
                }
                webView = null
            }
        }

        fun finish(result: ScrapeResult) {
            if (settled) return
            settled = true
            destroyWebView()
            if (cont.isActive) {
                cont.resume(result)
            }
        }

        fun pollExtraction() {
            if (settled) return
            val wv = webView ?: return
            pollCount++
            wv.evaluateJavascript(adapter.buildExtractionScript()) { raw ->
                if (settled) return@evaluateJavascript
                val parsed = parseJsResult(raw, adapter.store, url)
                val shouldAccept = parsed.currentPrice > 0.0 && (pageFinishedOnce || pollCount >= 4)
                val outOfAttempts = pollCount >= MAX_POLL_ATTEMPTS
                when {
                    shouldAccept -> finish(parsed.copy(success = true))
                    outOfAttempts -> {
                        if (parsed.currentPrice > 0.0) {
                            finish(parsed.copy(success = true))
                        } else {
                            finish(
                                parsed.copy(
                                    success = false,
                                    errorMessage = "Could not detect price on ${adapter.store.displayName}"
                                )
                            )
                        }
                    }
                    else -> mainHandler.postDelayed({ pollExtraction() }, POLL_INTERVAL_MS)
                }
            }
        }

        cont.invokeOnCancellation {
            settled = true
            destroyWebView()
        }

        mainHandler.post {
            runCatching {
                val wv = WebView(appContext)
                webView = wv

                val cookieManager = CookieManager.getInstance()
                cookieManager.setAcceptCookie(true)
                cookieManager.setAcceptThirdPartyCookies(wv, true)

                with(wv.settings) {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    loadsImagesAutomatically = false
                    blockNetworkImage = true
                    userAgentString = MOBILE_USER_AGENT
                    cacheMode = WebSettings.LOAD_DEFAULT
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    useWideViewPort = true
                    loadWithOverviewMode = true
                }

                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                        super.onPageFinished(view, loadedUrl)
                        if (!pageFinishedOnce) {
                            pageFinishedOnce = true
                            mainHandler.postDelayed({ pollExtraction() }, 900L)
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
                                ScrapeResult(
                                    success = false,
                                    store = adapter.store,
                                    url = url,
                                    errorMessage = error?.description?.toString() ?: "Network error"
                                )
                            )
                        }
                    }
                }

                wv.loadUrl(url)
                // Also start checking early in case subresources delay onPageFinished
                mainHandler.postDelayed({
                    if (!pageFinishedOnce && !settled) {
                        pollExtraction()
                    }
                }, 4_500L)
            }.onFailure { err ->
                finish(
                    ScrapeResult(
                        success = false,
                        store = adapter.store,
                        url = url,
                        errorMessage = err.message ?: "WebView init failed"
                    )
                )
            }
        }
    }

    private fun parseJsResult(raw: String?, store: Store, url: String): ScrapeResult {
        if (raw.isNullOrBlank() || raw == "null") {
            return ScrapeResult(success = false, store = store, url = url)
        }
        return runCatching {
            // WebView.evaluateJavascript wraps returned strings in JSON quotes
            val unquoted = if (raw.startsWith("\"") && raw.endsWith("\"")) {
                JSONObject("{\"v\":$raw}").getString("v")
            } else {
                raw
            }
            val json = JSONObject(unquoted)
            ScrapeResult(
                success = json.optDouble("price", 0.0) > 0.0,
                store = store,
                url = json.optString("url", url).ifBlank { url },
                currentPrice = json.optDouble("price", 0.0),
                inStock = json.optBoolean("inStock", true),
                sellerName = json.optString("sellerName", ""),
                sellerRating = json.optDouble("sellerRating", 0.0).toFloat(),
                productTitle = json.optString("title", ""),
                errorMessage = json.optString("error", "")
            )
        }.getOrElse { err ->
            ScrapeResult(
                success = false,
                store = store,
                url = url,
                errorMessage = err.message ?: "JSON parse error"
            )
        }
    }
}
