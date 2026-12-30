package com.pricesniper.app.engine.checkout

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import com.pricesniper.app.data.model.OrderStatus
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.data.repository.PriceSniperRepository
import com.pricesniper.app.notifications.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

data class CheckoutUiState(
    val active: Boolean = false,
    val paused: Boolean = false,
    val captchaNeeded: Boolean = false,
    val completed: Boolean = false,
    val failed: Boolean = false,
    val step: CheckoutStep = CheckoutStep.LOADING_PRODUCT,
    val statusMessage: String = "Initializing Auto-COD...",
    val detectedPrice: Double = 0.0,
    val logs: List<String> = emptyList()
)

class AutoCheckoutEngine(
    private val context: Context,
    private val repository: PriceSniperRepository,
    private val productId: Long,
    private val productTitle: String,
    private val productUrl: String,
    private val store: Store,
    private val targetPrice: Double,
    private val initialPrice: Double,
    private val quantity: Int,
    private val onRequestForeground: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var webView: WebView? = null
    private var stepAttempts = 0
    private var destroyed = false
    private var hasLoggedTerminalState = false

    private val _uiState = MutableStateFlow(
        CheckoutUiState(
            active = true,
            detectedPrice = initialPrice,
            statusMessage = "Loading ${store.displayName} product page...",
            logs = listOf("Started Auto-COD for qty $quantity (target Rs ${targetPrice.toInt()})")
        )
    )
    val uiState: StateFlow<CheckoutUiState> = _uiState.asStateFlow()

    private val orderedSteps = listOf(
        CheckoutStep.VERIFY_AND_SET_QTY,
        CheckoutStep.CLICK_BUY_NOW,
        CheckoutStep.SELECT_ADDRESS,
        CheckoutStep.SELECT_COD,
        CheckoutStep.DETECT_CAPTCHA_OTP,
        CheckoutStep.PLACE_ORDER
    )

    fun attach(view: WebView) {
        this.webView = view
    }

    fun onPageFinished() {
        val current = _uiState.value
        if (destroyed || !current.active || current.paused || current.completed || current.failed) return

        if (current.step == CheckoutStep.LOADING_PRODUCT) {
            advanceTo(CheckoutStep.VERIFY_AND_SET_QTY, "Page loaded — verifying live price & qty")
            scheduleTick(1200L)
        } else {
            scheduleTick(1100L)
        }
    }

    fun pauseForManualControl(reason: String = "Paused by user — complete checkout manually") {
        handler.removeCallbacksAndMessages(null)
        _uiState.value = _uiState.value.copy(
            paused = true,
            statusMessage = reason,
            logs = (_uiState.value.logs + reason).takeLast(12)
        )
    }

    fun resumeAutomation() {
        if (destroyed || _uiState.value.completed || _uiState.value.failed) return
        val nextStep = if (_uiState.value.captchaNeeded) {
            CheckoutStep.DETECT_CAPTCHA_OTP
        } else {
            _uiState.value.step.let { if (it == CheckoutStep.LOADING_PRODUCT) CheckoutStep.VERIFY_AND_SET_QTY else it }
        }
        stepAttempts = 0
        _uiState.value = _uiState.value.copy(
            paused = false,
            captchaNeeded = false,
            step = nextStep,
            statusMessage = "Resuming: ${nextStep.label}",
            logs = (_uiState.value.logs + "Resumed automation").takeLast(12)
        )
        scheduleTick(600L)
    }

    fun cancelByUser() {
        if (hasLoggedTerminalState) return
        hasLoggedTerminalState = true
        handler.removeCallbacksAndMessages(null)
        val price = _uiState.value.detectedPrice.ifZero(initialPrice)
        _uiState.value = _uiState.value.copy(
            active = false,
            paused = true,
            step = CheckoutStep.CANCELLED,
            statusMessage = "Auto-COD cancelled by user",
            logs = (_uiState.value.logs + "Cancelled by user").takeLast(12)
        )
        scope.launch {
            repository.logOrderAttempt(
                productId = productId,
                productTitle = productTitle,
                store = store,
                status = OrderStatus.CANCELLED_BY_USER,
                priceAtAttempt = price,
                quantity = quantity,
                message = "User cancelled Auto-COD in WebView",
                productUrl = productUrl
            )
        }
    }

    fun destroy() {
        destroyed = true
        handler.removeCallbacksAndMessages(null)
        webView = null
    }

    private fun scheduleTick(delayMs: Long) {
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ runCurrentStep() }, delayMs)
    }

    private fun runCurrentStep() {
        val wv = webView ?: return
        val state = _uiState.value
        if (destroyed || !state.active || state.paused || state.completed || state.failed) return

        val currentStep = state.step
        if (currentStep !in orderedSteps) return

        stepAttempts++
        val js = CheckoutScriptProvider.buildStepScript(
            store = store,
            step = currentStep,
            targetPrice = targetPrice,
            quantity = quantity
        )

        wv.evaluateJavascript(js) { raw ->
            if (destroyed || _uiState.value.paused) return@evaluateJavascript
            val result = parseResult(raw)
            handleStepResult(currentStep, result)
        }
    }

    private fun handleStepResult(step: CheckoutStep, json: JSONObject) {
        val ok = json.optBoolean("ok", false)
        val abort = json.optBoolean("abort", false)
        val captcha = json.optBoolean("captchaDetected", false)
        val otp = json.optBoolean("otpDetected", false)
        val orderPlaced = json.optBoolean("orderPlaced", false)
        val msg = json.optString("message", "").ifBlank { step.label }
        val livePrice = json.optDouble("detectedPrice", 0.0)
        val effectivePrice = if (livePrice > 0.0) livePrice else _uiState.value.detectedPrice

        // Safety gate: pause immediately on CAPTCHA or OTP
        if (captcha || otp) {
            pauseOnCaptchaOrOtp(effectivePrice, msg)
            return
        }

        if (abort) {
            failCheckout(effectivePrice, msg)
            return
        }

        if (orderPlaced && step == CheckoutStep.PLACE_ORDER) {
            completeCheckout(effectivePrice, msg)
            return
        }

        if (ok) {
            stepAttempts = 0
            val idx = orderedSteps.indexOf(step)
            val nextStep = orderedSteps.getOrNull(idx + 1)
            if (nextStep != null) {
                _uiState.value = _uiState.value.copy(
                    detectedPrice = effectivePrice,
                    step = nextStep,
                    statusMessage = nextStep.label,
                    logs = (_uiState.value.logs + msg).takeLast(12)
                )
                val waitMs = if (step == CheckoutStep.CLICK_BUY_NOW || step == CheckoutStep.SELECT_ADDRESS) 2200L else 1200L
                scheduleTick(waitMs)
            } else {
                completeCheckout(effectivePrice, msg)
            }
        } else {
            val maxRetries = if (step == CheckoutStep.VERIFY_AND_SET_QTY) 4 else 10
            if (stepAttempts >= maxRetries) {
                failCheckout(effectivePrice, "$msg (step timed out — complete manually if needed)")
            } else {
                _uiState.value = _uiState.value.copy(
                    detectedPrice = effectivePrice,
                    statusMessage = "$msg (retry $stepAttempts/$maxRetries)",
                    logs = if (stepAttempts == 1 || stepAttempts % 3 == 0) {
                        (_uiState.value.logs + msg).takeLast(12)
                    } else {
                        _uiState.value.logs
                    }
                )
                scheduleTick(1400L)
            }
        }
    }

    private fun pauseOnCaptchaOrOtp(price: Double, reason: String) {
        handler.removeCallbacksAndMessages(null)
        _uiState.value = _uiState.value.copy(
            paused = true,
            captchaNeeded = true,
            detectedPrice = price,
            step = CheckoutStep.PAUSED_CAPTCHA,
            statusMessage = "Action Needed: $reason",
            logs = (_uiState.value.logs + "PAUSED: $reason").takeLast(12)
        )
        onRequestForeground()

        val totalAmount = price.ifZero(initialPrice) * quantity
        NotificationHelper.showCaptchaNeededNotification(
            context = context,
            productId = productId,
            productTitle = productTitle,
            productUrl = productUrl,
            store = store,
            totalAmount = totalAmount,
            reason = reason
        )

        scope.launch {
            repository.logOrderAttempt(
                productId = productId,
                productTitle = productTitle,
                store = store,
                status = OrderStatus.PAUSED_CAPTCHA,
                priceAtAttempt = price.ifZero(initialPrice),
                quantity = quantity,
                message = "Paused before Place Order: $reason",
                productUrl = productUrl
            )
        }
    }

    private fun completeCheckout(price: Double, message: String) {
        if (hasLoggedTerminalState) return
        hasLoggedTerminalState = true
        handler.removeCallbacksAndMessages(null)

        val finalPrice = price.ifZero(initialPrice)
        _uiState.value = _uiState.value.copy(
            active = false,
            completed = true,
            detectedPrice = finalPrice,
            step = CheckoutStep.COMPLETED,
            statusMessage = "COD Order Placed! Auto-COD disabled for safety.",
            logs = (_uiState.value.logs + "SUCCESS: $message").takeLast(12)
        )

        scope.launch {
            // Prevent double-ordering
            repository.markOrderCompleted(productId)
            repository.logOrderAttempt(
                productId = productId,
                productTitle = productTitle,
                store = store,
                status = OrderStatus.SUCCESS,
                priceAtAttempt = finalPrice,
                quantity = quantity,
                message = message,
                productUrl = productUrl
            )
        }

        NotificationHelper.showOrderResultNotification(
            context = context,
            productId = productId,
            title = "COD Order Placed!",
            body = "$productTitle (x$quantity) — Rs ${(finalPrice * quantity).toInt()} on ${store.displayName}",
            isSuccess = true
        )
    }

    private fun failCheckout(price: Double, message: String) {
        if (hasLoggedTerminalState) return
        hasLoggedTerminalState = true
        handler.removeCallbacksAndMessages(null)

        val finalPrice = price.ifZero(initialPrice)
        _uiState.value = _uiState.value.copy(
            active = false,
            paused = true,
            failed = true,
            detectedPrice = finalPrice,
            step = CheckoutStep.FAILED,
            statusMessage = message,
            logs = (_uiState.value.logs + "STOPPED: $message").takeLast(12)
        )

        scope.launch {
            repository.logOrderAttempt(
                productId = productId,
                productTitle = productTitle,
                store = store,
                status = OrderStatus.FAILED,
                priceAtAttempt = finalPrice,
                quantity = quantity,
                message = message,
                productUrl = productUrl
            )
        }

        NotificationHelper.showOrderResultNotification(
            context = context,
            productId = productId,
            title = "Auto-COD Stopped",
            body = "$productTitle: $message",
            isSuccess = false
        )
    }

    private fun advanceTo(step: CheckoutStep, logMsg: String) {
        stepAttempts = 0
        _uiState.value = _uiState.value.copy(
            step = step,
            statusMessage = step.label,
            logs = (_uiState.value.logs + logMsg).takeLast(12)
        )
    }

    private fun parseResult(raw: String?): JSONObject {
        if (raw.isNullOrBlank() || raw == "null") return JSONObject()
        return runCatching {
            val unquoted = if (raw.startsWith("\"") && raw.endsWith("\"")) {
                JSONObject("{\"v\":$raw}").getString("v")
            } else {
                raw
            }
            JSONObject(unquoted)
        }.getOrElse { JSONObject() }
    }

    private fun Double.ifZero(fallback: Double): Double = if (this > 0.0) this else fallback
}
