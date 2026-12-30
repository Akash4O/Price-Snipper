package com.pricesniper.app.engine.scraper

import com.pricesniper.app.data.model.Store

data class ScrapeResult(
    val success: Boolean,
    val store: Store,
    val url: String,
    val currentPrice: Double = 0.0,
    val inStock: Boolean = false,
    val sellerName: String = "",
    val sellerRating: Float = 0f,
    val productTitle: String = "",
    val errorMessage: String = ""
)

/**
 * Modular per-site scraping adapter.
 * CSS selectors are grouped at the top of each adapter so updating selectors
 * when an e-commerce site redesigns its product page is fast and isolated.
 */
interface SiteAdapter {
    val store: Store
    val titleSelectors: List<String>
    val priceSelectors: List<String>
    val sellerSelectors: List<String>
    val sellerRatingSelectors: List<String>
    val outOfStockIndicators: List<String>
    val inStockButtonSelectors: List<String>

    fun matches(url: String): Boolean = Store.detectFromUrl(url) == store

    fun buildExtractionScript(): String {
        val titlesJson = toJsArray(titleSelectors)
        val pricesJson = toJsArray(priceSelectors)
        val sellersJson = toJsArray(sellerSelectors)
        val ratingsJson = toJsArray(sellerRatingSelectors)
        val oosJson = toJsArray(outOfStockIndicators)
        val buyBtnJson = toJsArray(inStockButtonSelectors)

        return """
(function() {
  try {
    function firstText(selectors) {
      for (var i = 0; i < selectors.length; i++) {
        var nodes = document.querySelectorAll(selectors[i]);
        for (var j = 0; j < nodes.length; j++) {
          var txt = (nodes[j].innerText || nodes[j].textContent || '').trim();
          if (txt.length > 0) return txt;
        }
      }
      return '';
    }

    function parsePrice(raw) {
      if (!raw) return 0;
      var cleaned = String(raw).replace(/,/g, '').replace(/\u00a0/g, ' ');
      var match = cleaned.match(/(\d{2,7}(?:\.\d{1,2})?)/);
      if (!match) return 0;
      var val = parseFloat(match[1]);
      return isFinite(val) && val > 0 ? val : 0;
    }

    function parseRating(raw) {
      if (!raw) return 0;
      var match = String(raw).match(/([1-5](?:\.\d{1,2})?)/);
      if (!match) return 0;
      var val = parseFloat(match[1]);
      return isFinite(val) && val >= 0 && val <= 5 ? val : 0;
    }

    function readJsonLd() {
      var res = { price: 0, title: '', inStock: null, seller: '' };
      var scripts = document.querySelectorAll('script[type="application/ld+json"]');
      for (var i = 0; i < scripts.length; i++) {
        try {
          var parsed = JSON.parse(scripts[i].textContent || '{}');
          var items = Array.isArray(parsed) ? parsed : (parsed['@graph'] || [parsed]);
          for (var j = 0; j < items.length; j++) {
            var item = items[j];
            if (!item) continue;
            var type = String(item['@type'] || '').toLowerCase();
            if (type.indexOf('product') !== -1) {
              if (!res.title && item.name) res.title = String(item.name).trim();
              var offers = item.offers;
              if (offers) {
                var offer = Array.isArray(offers) ? offers[0] : offers;
                if (offer) {
                  var op = parsePrice(offer.price || offer.lowPrice || '');
                  if (op > 0 && res.price === 0) res.price = op;
                  var avail = String(offer.availability || '').toLowerCase();
                  if (avail.indexOf('outofstock') !== -1 || avail.indexOf('soldout') !== -1) {
                    res.inStock = false;
                  } else if (avail.indexOf('instock') !== -1) {
                    res.inStock = true;
                  }
                  if (offer.seller && offer.seller.name) {
                    res.seller = String(offer.seller.name).trim();
                  }
                }
              }
            }
          }
        } catch (ignored) {}
      }
      return res;
    }

    var ld = readJsonLd();

    var title = firstText($titlesJson) || ld.title || '';
    if (!title) {
      var ogTitle = document.querySelector('meta[property="og:title"]');
      if (ogTitle && ogTitle.content) title = ogTitle.content.trim();
    }
    if (!title) title = (document.title || '').trim();

    var price = 0;
    var priceSelectors = $pricesJson;
    for (var p = 0; p < priceSelectors.length; p++) {
      var pNodes = document.querySelectorAll(priceSelectors[p]);
      for (var pn = 0; pn < pNodes.length; pn++) {
        var pt = (pNodes[pn].innerText || pNodes[pn].textContent || pNodes[pn].value || '').trim();
        var pv = parsePrice(pt);
        if (pv > 0) {
          price = pv;
          break;
        }
      }
      if (price > 0) break;
    }

    if (price === 0 && ld.price > 0) {
      price = ld.price;
    }
    if (price === 0) {
      var metaPrice = document.querySelector('meta[property="product:price:amount"], meta[itemprop="price"]');
      if (metaPrice && metaPrice.content) {
        price = parsePrice(metaPrice.content);
      }
    }
    if (price === 0) {
      var bodyText = (document.body && document.body.innerText) ? document.body.innerText.slice(0, 6000) : '';
      var rupeeMatch = bodyText.match(/[\u20B9]\s*([0-9][0-9,]{1,9}(?:\.\d{1,2})?)/);
      if (rupeeMatch) price = parsePrice(rupeeMatch[1]);
    }

    var seller = firstText($sellersJson) || ld.seller || '';
    var rating = parseRating(firstText($ratingsJson));

    var pageTextLower = ((document.body && document.body.innerText) ? document.body.innerText.slice(0, 12000) : '').toLowerCase();
    var oosList = $oosJson;
    var outOfStock = false;
    for (var o = 0; o < oosList.length; o++) {
      if (pageTextLower.indexOf(oosList[o].toLowerCase()) !== -1) {
        outOfStock = true;
        break;
      }
    }

    var buySelectors = $buyBtnJson;
    var hasBuyButton = false;
    for (var b = 0; b < buySelectors.length; b++) {
      var btn = document.querySelector(buySelectors[b]);
      if (btn && !btn.disabled) {
        hasBuyButton = true;
        break;
      }
    }

    var inStock = true;
    if (hasBuyButton) {
      inStock = true;
    } else if (outOfStock) {
      inStock = false;
    } else if (ld.inStock !== null) {
      inStock = ld.inStock;
    }

    return JSON.stringify({
      price: price,
      inStock: inStock,
      sellerName: seller.slice(0, 80),
      sellerRating: rating,
      title: title.slice(0, 160),
      url: location.href
    });
  } catch (err) {
    return JSON.stringify({
      price: 0,
      inStock: false,
      sellerName: '',
      sellerRating: 0,
      title: '',
      error: String(err)
    });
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

object AmazonInAdapter : SiteAdapter {
    override val store = Store.AMAZON_IN
    override val titleSelectors = listOf(
        "#productTitle",
        "#title",
        "h1.a-size-large",
        "h1"
    )
    override val priceSelectors = listOf(
        "#corePriceDisplay_desktop_feature_div .a-price-whole",
        "#corePrice_feature_div .a-price-whole",
        "#corePriceDisplay_mobile_feature_div .a-price-whole",
        ".a-price.priceToPay .a-offscreen",
        ".a-price .a-offscreen",
        "#priceblock_dealprice",
        "#priceblock_ourprice",
        ".a-price-whole"
    )
    override val sellerSelectors = listOf(
        "#merchantInfoFeature_feature_div .offer-display-feature-text-message",
        "#sellerProfileTriggerId",
        "#merchant-info a",
        "#tabular-buybox .tabular-buybox-text"
    )
    override val sellerRatingSelectors = listOf(
        "#acrPopover span.a-size-base.a-color-base",
        ".a-icon-star .a-icon-alt"
    )
    override val outOfStockIndicators = listOf(
        "currently unavailable",
        "we don't know when or if this item will be back in stock",
        "temporarily out of stock"
    )
    override val inStockButtonSelectors = listOf(
        "#buy-now-button",
        "#add-to-cart-button",
        "input[name='submit.buy-now']"
    )
}

object FlipkartAdapter : SiteAdapter {
    override val store = Store.FLIPKART
    override val titleSelectors = listOf(
        "span.VU-ZEz",
        "h1._6EBuvT span",
        "span.B_NuCI",
        "h1"
    )
    override val priceSelectors = listOf(
        "div.Nx9bqj.CxhGGd",
        "div.Nx9bqj",
        "div._30jeq3._16Jk6d",
        "div._30jeq3",
        "div.hl05eU div.Nx9bqj"
    )
    override val sellerSelectors = listOf(
        "#sellerName span span",
        "div.yeLeBC span",
        "div._1RLviY span span"
    )
    override val sellerRatingSelectors = listOf(
        "div._3LWZlK",
        "div.XQDdHH",
        "#sellerName .XQDdHH"
    )
    override val outOfStockIndicators = listOf(
        "sold out",
        "currently out of stock",
        "notify me"
    )
    override val inStockButtonSelectors = listOf(
        "button._2KpZ6l._2U9uOA.ihZ75k._3AWRsL",
        "button._2KpZ6l._2U9uOA._3v1-ww",
        "button.QqFHMw.vslbG+.In9uk2"
    )
}

object CromaAdapter : SiteAdapter {
    override val store = Store.CROMA
    override val titleSelectors = listOf(
        "h1.pd-title",
        "h1.product-title",
        "h1"
    )
    override val priceSelectors = listOf(
        "span.amount[data-testid='new-price']",
        "span.pdp-price",
        ".new-price .amount",
        "span.amount"
    )
    override val sellerSelectors = listOf(
        ".seller-name",
        ".pdp-seller-info"
    )
    override val sellerRatingSelectors = listOf(
        ".rating-value",
        ".cp-rating span"
    )
    override val outOfStockIndicators = listOf(
        "out of stock",
        "notify me",
        "currently unavailable"
    )
    override val inStockButtonSelectors = listOf(
        "button#buyNowButton",
        "button.buy-now-btn",
        "button.add-to-cart"
    )
}

object RelianceDigitalAdapter : SiteAdapter {
    override val store = Store.RELIANCE_DIGITAL
    override val titleSelectors = listOf(
        "h1.pdp__title",
        "h1.product-name",
        "h1"
    )
    override val priceSelectors = listOf(
        "span.pdp__offerPrice",
        "li.pdp__priceSection__priceListText span",
        "span.TextWeb__Text-sc-1cyx778-0.gimCrs",
        ".pdp__priceSection span"
    )
    override val sellerSelectors = listOf(
        ".pdp__sellerName",
        ".seller-details"
    )
    override val sellerRatingSelectors = listOf(
        ".pdp__rating",
        ".rating-count"
    )
    override val outOfStockIndicators = listOf(
        "out of stock",
        "sold out",
        "currently unavailable"
    )
    override val inStockButtonSelectors = listOf(
        "button#buy_now_main_btn",
        "button#add_to_cart_main_btn",
        "button.pdp__buyNowBtn"
    )
}

object MyntraAdapter : SiteAdapter {
    override val store = Store.MYNTRA
    override val titleSelectors = listOf(
        "h1.pdp-name",
        "h1.pdp-title",
        "h1"
    )
    override val priceSelectors = listOf(
        "span.pdp-price strong",
        "span.pdp-price",
        ".pdp-discount-container span.pdp-price"
    )
    override val sellerSelectors = listOf(
        "span.supplier-productSellerName",
        ".supplier-name"
    )
    override val sellerRatingSelectors = listOf(
        ".index-overallRating div",
        ".index-overallRating"
    )
    override val outOfStockIndicators = listOf(
        "out of stock",
        "sold out",
        "notify me"
    )
    override val inStockButtonSelectors = listOf(
        ".pdp-add-to-bag",
        "button.pdp-add-to-bag"
    )
}

object SiteAdapterRegistry {
    private val adapters: List<SiteAdapter> = listOf(
        AmazonInAdapter,
        FlipkartAdapter,
        CromaAdapter,
        RelianceDigitalAdapter,
        MyntraAdapter
    )

    fun forStore(store: Store): SiteAdapter =
        adapters.firstOrNull { it.store == store } ?: AmazonInAdapter

    fun forUrl(url: String): SiteAdapter =
        adapters.firstOrNull { it.matches(url) } ?: AmazonInAdapter
}
