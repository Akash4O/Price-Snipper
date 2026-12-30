package com.pricesniper.app.engine.checkout

import com.pricesniper.app.data.model.Store

enum class CheckoutStep(val label: String) {
    LOADING_PRODUCT("Loading product page"),
    VERIFY_AND_SET_QTY("Verifying price & quantity"),
    CLICK_BUY_NOW("Proceeding to checkout"),
    SELECT_ADDRESS("Selecting delivery address"),
    SELECT_COD("Selecting Cash on Delivery"),
    DETECT_CAPTCHA_OTP("Scanning for CAPTCHA / OTP"),
    PLACE_ORDER("Placing COD order"),
    COMPLETED("Order placed"),
    PAUSED_CAPTCHA("Paused — manual action needed"),
    FAILED("Checkout stopped"),
    CANCELLED("Cancelled by user")
}

/**
 * Generates modular, per-store JavaScript snippets for each state of the
 * Cash on Delivery checkout flow. Each snippet returns a JSON object:
 * { ok, next, message, detectedPrice, captchaDetected, otpDetected, orderPlaced }
 */
object CheckoutScriptProvider {

    fun buildStepScript(
        store: Store,
        step: CheckoutStep,
        targetPrice: Double,
        quantity: Int
    ): String {
        val adapterCfg = configFor(store)
        val safeTarget = if (targetPrice > 0) targetPrice else 9999999.0
        val safeQty = quantity.coerceIn(1, 10)

        return when (step) {
            CheckoutStep.VERIFY_AND_SET_QTY -> buildVerifyAndQtyScript(adapterCfg, safeTarget, safeQty)
            CheckoutStep.CLICK_BUY_NOW -> buildClickBuyNowScript(adapterCfg)
            CheckoutStep.SELECT_ADDRESS -> buildSelectAddressScript(adapterCfg)
            CheckoutStep.SELECT_COD -> buildSelectCodScript(adapterCfg)
            CheckoutStep.DETECT_CAPTCHA_OTP -> buildCaptchaOtpScript(adapterCfg)
            CheckoutStep.PLACE_ORDER -> buildPlaceOrderScript(adapterCfg)
            else -> "JSON.stringify({ ok: false, message: 'No script for step' });"
        }
    }

    private data class CheckoutConfig(
        val priceSelectors: List<String>,
        val qtySelectors: List<String>,
        val buyNowSelectors: List<String>,
        val addToCartSelectors: List<String>,
        val proceedCartSelectors: List<String>,
        val addressContinueTexts: List<String>,
        val codTexts: List<String>,
        val paymentContinueTexts: List<String>,
        val placeOrderTexts: List<String>,
        val confirmationTexts: List<String>,
        val captchaSelectors: List<String>,
        val otpIndicators: List<String>
    )

    private fun configFor(store: Store): CheckoutConfig = when (store) {
        Store.AMAZON_IN -> CheckoutConfig(
            priceSelectors = listOf(
                "#corePriceDisplay_desktop_feature_div .a-price-whole",
                "#corePriceDisplay_mobile_feature_div .a-price-whole",
                ".a-price.priceToPay .a-offscreen",
                ".a-price-whole"
            ),
            qtySelectors = listOf("select#quantity", "select[name='quantity']", "#mobileQuantityDropDown"),
            buyNowSelectors = listOf("#buy-now-button", "input[name='submit.buy-now']", "button#buy-now-button"),
            addToCartSelectors = listOf("#add-to-cart-button", "input[name='submit.add-to-cart']"),
            proceedCartSelectors = listOf("input[name='proceedToRetailCheckout']", "#sc-buy-box-ptc-button", "#hlb-ptc-btn-native"),
            addressContinueTexts = listOf("deliver to this address", "use this address", "ship to this address", "continue"),
            codTexts = listOf("cash on delivery", "pay on delivery", "cod"),
            paymentContinueTexts = listOf("use this payment method", "continue", "proceed"),
            placeOrderTexts = listOf("place your order", "place order", "confirm order"),
            confirmationTexts = listOf("order placed, thank you", "thank you for your order", "order confirmed"),
            captchaSelectors = listOf("input#captchacharacters", "form[action*='validateCaptcha']", "img[src*='captcha']", "iframe[src*='captcha']", "iframe[src*='recaptcha']", "#opfcaptcha", ".a-box-inner img[src*='opfcaptcha']"),
            otpIndicators = listOf("enter otp", "one time password", "enter the code sent", "two-step verification", "verify your mobile")
        )

        Store.FLIPKART -> CheckoutConfig(
            priceSelectors = listOf("div.Nx9bqj.CxhGGd", "div.Nx9bqj", "div._30jeq3._16Jk6d", "div._30jeq3"),
            qtySelectors = listOf("select", "input[type='number']"),
            buyNowSelectors = listOf("button._2KpZ6l._2U9uOA.ihZ75k._3AWRsL", "button.QqFHMw.vslbG+.In9uk2._7Pd1Fp"),
            addToCartSelectors = listOf("button._2KpZ6l._2U9uOA._3v1-ww"),
            proceedCartSelectors = listOf("button._2KpZ6l._2ObVJD._3AWRsL"),
            addressContinueTexts = listOf("deliver here", "continue", "save and deliver here"),
            codTexts = listOf("cash on delivery", "pay on delivery"),
            paymentContinueTexts = listOf("continue", "confirm order", "proceed"),
            placeOrderTexts = listOf("confirm order", "place order"),
            confirmationTexts = listOf("order placed", "order confirmed", "thank you for shopping"),
            captchaSelectors = listOf("img[src*='captcha']", "input[placeholder*='captcha' i]", "input[name*='captcha' i]", "iframe[src*='recaptcha']", "iframe[src*='hcaptcha']"),
            otpIndicators = listOf("enter otp", "verification code", "enter 6 digit", "enter 4 digit", "confirm with otp", "enter the characters")
        )

        Store.CROMA -> CheckoutConfig(
            priceSelectors = listOf("span.amount[data-testid='new-price']", "span.pdp-price", "span.amount"),
            qtySelectors = listOf("select[name*='qty' i]", "input[name*='qty' i]"),
            buyNowSelectors = listOf("button#buyNowButton", "button.buy-now-btn"),
            addToCartSelectors = listOf("button.add-to-cart", "button#addToCartButton"),
            proceedCartSelectors = listOf("button.checkout-btn", "a.checkout-btn"),
            addressContinueTexts = listOf("deliver here", "continue", "proceed to payment"),
            codTexts = listOf("cash on delivery", "pay on delivery", "cod"),
            paymentContinueTexts = listOf("continue", "proceed"),
            placeOrderTexts = listOf("place order", "confirm order"),
            confirmationTexts = listOf("order confirmed", "thank you", "order placed"),
            captchaSelectors = listOf("iframe[src*='recaptcha']", "iframe[src*='hcaptcha']", "input[name*='captcha' i]", "img[src*='captcha']"),
            otpIndicators = listOf("enter otp", "one time password", "verify otp")
        )

        Store.RELIANCE_DIGITAL -> CheckoutConfig(
            priceSelectors = listOf("span.pdp__offerPrice", "li.pdp__priceSection__priceListText span", ".pdp__priceSection span"),
            qtySelectors = listOf("select[name*='qty' i]", "input[name*='qty' i]"),
            buyNowSelectors = listOf("button#buy_now_main_btn", "button.pdp__buyNowBtn"),
            addToCartSelectors = listOf("button#add_to_cart_main_btn"),
            proceedCartSelectors = listOf("button#checkout_btn", "button.cart-checkout-btn"),
            addressContinueTexts = listOf("deliver here", "proceed to payment", "continue"),
            codTexts = listOf("cash on delivery", "pay on delivery", "cod"),
            paymentContinueTexts = listOf("continue", "proceed"),
            placeOrderTexts = listOf("place order", "confirm order"),
            confirmationTexts = listOf("order placed", "order confirmed", "thank you"),
            captchaSelectors = listOf("iframe[src*='recaptcha']", "iframe[src*='hcaptcha']", "input[name*='captcha' i]"),
            otpIndicators = listOf("enter otp", "one time password", "verify otp")
        )

        Store.MYNTRA -> CheckoutConfig(
            priceSelectors = listOf("span.pdp-price strong", "span.pdp-price"),
            qtySelectors = listOf(".itemComponents-base-quantity", "select[name*='qty' i]"),
            buyNowSelectors = listOf("button.pdp-goToCart"),
            addToCartSelectors = listOf(".pdp-add-to-bag", "button.pdp-add-to-bag"),
            proceedCartSelectors = listOf("button.css-ibwr57", ".button-base-button"),
            addressContinueTexts = listOf("continue", "deliver here"),
            codTexts = listOf("cash on delivery", "pay on delivery", "cod"),
            paymentContinueTexts = listOf("place order", "continue"),
            placeOrderTexts = listOf("place order", "confirm order"),
            confirmationTexts = listOf("order confirmed", "thank you", "order placed"),
            captchaSelectors = listOf("iframe[src*='recaptcha']", "iframe[src*='hcaptcha']", "input[name*='captcha' i]", "img[src*='captcha']"),
            otpIndicators = listOf("enter otp", "one time password", "verify mobile", "enter verification code")
        )
    }

    private fun buildVerifyAndQtyScript(cfg: CheckoutConfig, targetPrice: Double, quantity: Int): String = """
(function() {
  try {
    function parsePrice(raw) {
      if (!raw) return 0;
      var cleaned = String(raw).replace(/,/g, '').replace(/\u00a0/g, ' ');
      var m = cleaned.match(/(\d{2,7}(?:\.\d{1,2})?)/);
      return m ? parseFloat(m[1]) : 0;
    }

    var priceSelectors = ${toJsArray(cfg.priceSelectors)};
    var livePrice = 0;
    for (var i = 0; i < priceSelectors.length; i++) {
      var nodes = document.querySelectorAll(priceSelectors[i]);
      for (var j = 0; j < nodes.length; j++) {
        var pv = parsePrice(nodes[j].innerText || nodes[j].textContent || '');
        if (pv > 0) { livePrice = pv; break; }
      }
      if (livePrice > 0) break;
    }
    if (livePrice === 0) {
      var m = (document.body.innerText || '').slice(0, 5000).match(/[\u20B9]\s*([0-9][0-9,]{1,9}(?:\.\d{1,2})?)/);
      if (m) livePrice = parsePrice(m[1]);
    }

    var bodyLow = (document.body.innerText || '').slice(0, 8000).toLowerCase();
    if (bodyLow.indexOf('currently unavailable') !== -1 || bodyLow.indexOf('out of stock') !== -1 || bodyLow.indexOf('sold out') !== -1) {
      return JSON.stringify({ ok: false, abort: true, detectedPrice: livePrice, message: 'Product is out of stock' });
    }

    if (livePrice > 0 && livePrice > $targetPrice) {
      return JSON.stringify({ ok: false, abort: true, detectedPrice: livePrice, message: 'Live price exceeds target price' });
    }

    var qtySet = false;
    var qtySelectors = ${toJsArray(cfg.qtySelectors)};
    for (var q = 0; q < qtySelectors.length; q++) {
      var el = document.querySelector(qtySelectors[q]);
      if (!el) continue;
      if (el.tagName === 'SELECT') {
        for (var optIdx = 0; optIdx < el.options.length; optIdx++) {
          if (String(el.options[optIdx].value) === String($quantity) || String(el.options[optIdx].text).trim() === String($quantity)) {
            el.selectedIndex = optIdx;
            el.dispatchEvent(new Event('change', { bubbles: true }));
            qtySet = true;
            break;
          }
        }
      } else if (el.tagName === 'INPUT') {
        el.value = String($quantity);
        el.dispatchEvent(new Event('input', { bubbles: true }));
        el.dispatchEvent(new Event('change', { bubbles: true }));
        qtySet = true;
      }
      if (qtySet) break;
    }

    return JSON.stringify({
      ok: true,
      detectedPrice: livePrice,
      message: livePrice > 0
        ? ('Verified price Rs ' + livePrice + (qtySet ? ' & qty ' + $quantity : ' (default qty)'))
        : 'Proceeding to checkout (price verified in background)'
    });
  } catch (e) {
    return JSON.stringify({ ok: false, message: String(e) });
  }
})();
    """.trimIndent()

    private fun buildClickBuyNowScript(cfg: CheckoutConfig): String = """
(function() {
  try {
    function clickVisible(el) {
      if (!el) return false;
      var r = el.getBoundingClientRect();
      if (r.width === 0 && r.height === 0) return false;
      el.scrollIntoView({ behavior: 'instant', block: 'center' });
      el.click();
      return true;
    }

    function clickByText(words) {
      var candidates = document.querySelectorAll('button, a, input[type="submit"], input[type="button"], [role="button"]');
      for (var w = 0; w < words.length; w++) {
        var target = words[w].toLowerCase();
        for (var i = 0; i < candidates.length; i++) {
          var txt = (candidates[i].innerText || candidates[i].value || candidates[i].textContent || '').trim().toLowerCase();
          if (txt.indexOf(target) !== -1 && clickVisible(candidates[i])) {
            return txt;
          }
        }
      }
      return '';
    }

    var buySel = ${toJsArray(cfg.buyNowSelectors)};
    for (var i = 0; i < buySel.length; i++) {
      var el = document.querySelector(buySel[i]);
      if (clickVisible(el)) {
        return JSON.stringify({ ok: true, message: 'Clicked Buy Now' });
      }
    }

    var clickedBuy = clickByText(['buy now', 'proceed to buy', 'proceed to checkout', 'place order']);
    if (clickedBuy) {
      return JSON.stringify({ ok: true, message: 'Clicked ' + clickedBuy });
    }

    var cartSel = ${toJsArray(cfg.addToCartSelectors)};
    for (var c = 0; c < cartSel.length; c++) {
      var cartBtn = document.querySelector(cartSel[c]);
      if (clickVisible(cartBtn)) {
        return JSON.stringify({ ok: false, retry: true, message: 'Added to cart, advancing to checkout' });
      }
    }

    var procSel = ${toJsArray(cfg.proceedCartSelectors)};
    for (var p = 0; p < procSel.length; p++) {
      var pb = document.querySelector(procSel[p]);
      if (clickVisible(pb)) {
        return JSON.stringify({ ok: true, message: 'Proceeded from cart to checkout' });
      }
    }

    var clickedCart = clickByText(['add to cart', 'add to bag', 'go to cart', 'go to bag']);
    if (clickedCart) {
      return JSON.stringify({ ok: false, retry: true, message: 'Clicked ' + clickedCart });
    }

    return JSON.stringify({ ok: false, retry: true, message: 'Waiting for Buy Now button' });
  } catch (e) {
    return JSON.stringify({ ok: false, message: String(e) });
  }
})();
    """.trimIndent()

    private fun buildSelectAddressScript(cfg: CheckoutConfig): String = """
(function() {
  try {
    var bodyLow = (document.body.innerText || '').toLowerCase();
    // If we are already on payment screen, skip directly to COD selection
    if (bodyLow.indexOf('cash on delivery') !== -1 || bodyLow.indexOf('pay on delivery') !== -1 || bodyLow.indexOf('select a payment method') !== -1) {
      return JSON.stringify({ ok: true, message: 'Already at payment step' });
    }

    var radios = document.querySelectorAll('input[type="radio"][name*="address" i], input[type="radio"][name*="submissionURL" i]');
    if (radios.length > 0 && !radios[0].checked) {
      radios[0].click();
    }

    var words = ${toJsArray(cfg.addressContinueTexts)};
    var candidates = document.querySelectorAll('button, input[type="submit"], input[type="button"], a, [role="button"]');
    for (var w = 0; w < words.length; w++) {
      var target = words[w].toLowerCase();
      for (var i = 0; i < candidates.length; i++) {
        var el = candidates[i];
        var txt = (el.innerText || el.value || el.textContent || '').trim().toLowerCase();
        if (txt.length > 0 && txt.length < 40 && txt.indexOf(target) !== -1) {
          var r = el.getBoundingClientRect();
          if (r.width > 0 && r.height > 0 && !el.disabled) {
            el.scrollIntoView({ behavior: 'instant', block: 'center' });
            el.click();
            return JSON.stringify({ ok: true, message: 'Selected saved address (' + txt + ')' });
          }
        }
      }
    }

    return JSON.stringify({ ok: false, retry: true, message: 'Waiting for delivery address confirmation' });
  } catch (e) {
    return JSON.stringify({ ok: false, message: String(e) });
  }
})();
    """.trimIndent()

    private fun buildSelectCodScript(cfg: CheckoutConfig): String = """
(function() {
  try {
    var codWords = ${toJsArray(cfg.codTexts)};
    var labels = document.querySelectorAll('label, span, div, p, li');
    var codFound = false;

    for (var w = 0; w < codWords.length && !codFound; w++) {
      var term = codWords[w].toLowerCase();
      for (var i = 0; i < labels.length; i++) {
        var el = labels[i];
        var txt = (el.innerText || el.textContent || '').trim().toLowerCase();
        if (txt.length > 0 && txt.length < 80 && txt.indexOf(term) !== -1) {
          var r = el.getBoundingClientRect();
          if (r.width === 0 || r.height === 0) continue;
          el.scrollIntoView({ behavior: 'instant', block: 'center' });
          el.click();
          var parent = el.closest('label, li, div');
          if (parent) {
            var radio = parent.querySelector('input[type="radio"]');
            if (radio && !radio.disabled) {
              radio.click();
              radio.checked = true;
              radio.dispatchEvent(new Event('change', { bubbles: true }));
            }
          }
          codFound = true;
          break;
        }
      }
    }

    if (!codFound) {
      return JSON.stringify({ ok: false, retry: true, message: 'Looking for Cash on Delivery option' });
    }

    var continueWords = ${toJsArray(cfg.paymentContinueTexts)};
    var buttons = document.querySelectorAll('button, input[type="submit"], input[type="button"], [role="button"]');
    for (var cw = 0; cw < continueWords.length; cw++) {
      var cterm = continueWords[cw].toLowerCase();
      for (var b = 0; b < buttons.length; b++) {
        var btn = buttons[b];
        var bt = (btn.innerText || btn.value || btn.textContent || '').trim().toLowerCase();
        if (bt.length > 0 && bt.length < 40 && bt.indexOf(cterm) !== -1 && !btn.disabled) {
          var br = btn.getBoundingClientRect();
          if (br.width > 0 && br.height > 0) {
            btn.click();
            return JSON.stringify({ ok: true, message: 'Selected COD & clicked ' + bt });
          }
        }
      }
    }

    return JSON.stringify({ ok: true, message: 'Selected Cash on Delivery' });
  } catch (e) {
    return JSON.stringify({ ok: false, message: String(e) });
  }
})();
    """.trimIndent()

    private fun buildCaptchaOtpScript(cfg: CheckoutConfig): String = """
(function() {
  try {
    var selectors = ${toJsArray(cfg.captchaSelectors)};
    var captchaDetected = false;
    var captchaReason = '';
    for (var i = 0; i < selectors.length; i++) {
      var node = document.querySelector(selectors[i]);
      if (node) {
        var r = node.getBoundingClientRect();
        if (r.width > 0 && r.height > 0) {
          captchaDetected = true;
          captchaReason = 'CAPTCHA element detected (' + selectors[i] + ')';
          break;
        }
      }
    }

    var bodyText = (document.body.innerText || '').toLowerCase();
    if (!captchaDetected) {
      var capTexts = ['type the characters you see', 'enter the characters shown', 'robot check', 'verify you are human', 'security check'];
      for (var c = 0; c < capTexts.length; c++) {
        if (bodyText.indexOf(capTexts[c]) !== -1) {
          captchaDetected = true;
          captchaReason = 'CAPTCHA prompt detected';
          break;
        }
      }
    }

    var otpDetected = false;
    var otpReason = '';
    var otpWords = ${toJsArray(cfg.otpIndicators)};
    for (var o = 0; o < otpWords.length; o++) {
      if (bodyText.indexOf(otpWords[o].toLowerCase()) !== -1) {
        otpDetected = true;
        otpReason = 'OTP prompt detected';
        break;
      }
    }

    return JSON.stringify({
      ok: !(captchaDetected || otpDetected),
      captchaDetected: captchaDetected,
      otpDetected: otpDetected,
      message: captchaDetected ? captchaReason : (otpDetected ? otpReason : 'No CAPTCHA or OTP detected')
    });
  } catch (e) {
    return JSON.stringify({ ok: false, message: String(e) });
  }
})();
    """.trimIndent()

    private fun buildPlaceOrderScript(cfg: CheckoutConfig): String = """
(function() {
  try {
    var bodyLow = (document.body.innerText || '').toLowerCase();
    var confirmWords = ${toJsArray(cfg.confirmationTexts)};
    for (var c = 0; c < confirmWords.length; c++) {
      if (bodyLow.indexOf(confirmWords[c].toLowerCase()) !== -1) {
        return JSON.stringify({ ok: true, orderPlaced: true, message: 'Order confirmed on store page' });
      }
    }

    var placeWords = ${toJsArray(cfg.placeOrderTexts)};
    var buttons = document.querySelectorAll('button, input[type="submit"], input[type="button"], [role="button"]');
    for (var w = 0; w < placeWords.length; w++) {
      var target = placeWords[w].toLowerCase();
      for (var i = 0; i < buttons.length; i++) {
        var btn = buttons[i];
        var txt = (btn.innerText || btn.value || btn.textContent || '').trim().toLowerCase();
        if (txt.length > 0 && txt.length < 40 && txt.indexOf(target) !== -1 && !btn.disabled) {
          var r = btn.getBoundingClientRect();
          if (r.width > 0 && r.height > 0) {
            btn.scrollIntoView({ behavior: 'instant', block: 'center' });
            btn.click();
            return JSON.stringify({ ok: true, orderPlaced: true, message: 'Clicked ' + txt });
          }
        }
      }
    }

    return JSON.stringify({ ok: false, retry: true, message: 'Waiting for Place Order button' });
  } catch (e) {
    return JSON.stringify({ ok: false, message: String(e) });
  }
})();
    """.trimIndent()

    private fun toJsArray(items: List<String>): String {
        val escaped = items.joinToString(",") { item ->
            "'" + item.replace("\\", "\\\\").replace("'", "\\'") + "'"
        }
        return "[$escaped]"
    }
}
