package com.pricesniper.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pricesniper.app.PriceSniperApp
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.engine.checkout.AutoCheckoutEngine
import com.pricesniper.app.engine.checkout.CheckoutUiState
import com.pricesniper.app.engine.scraper.PriceScraperEngine
import com.pricesniper.app.ui.components.StatusPill
import com.pricesniper.app.ui.components.StoreBadge
import com.pricesniper.app.ui.components.formatRupees
import com.pricesniper.app.ui.theme.PriceSniperTheme
import com.pricesniper.app.ui.theme.SniperColors

class WebViewActivity : ComponentActivity() {

    private var webViewRef: WebView? = null
    private var checkoutEngine: AutoCheckoutEngine? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as PriceSniperApp

        val mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_BROWSE
        val url = intent.getStringExtra(EXTRA_URL).orEmpty().ifBlank { "https://www.amazon.in" }
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Price Sniper Browser" }
        val storeId = intent.getStringExtra(EXTRA_STORE_ID).orEmpty()
        val store = if (storeId.isNotBlank()) Store.fromId(storeId) else (Store.detectFromUrl(url) ?: Store.AMAZON_IN)
        val productId = intent.getLongExtra(EXTRA_PRODUCT_ID, -1L)
        val targetPrice = intent.getDoubleExtra(EXTRA_TARGET_PRICE, 0.0)
        val currentPrice = intent.getDoubleExtra(EXTRA_CURRENT_PRICE, 0.0)
        val quantity = intent.getIntExtra(EXTRA_QUANTITY, 1)

        if (mode == MODE_AUTO_COD) {
            checkoutEngine = AutoCheckoutEngine(
                context = this,
                repository = app.repository,
                productId = productId,
                productTitle = title,
                productUrl = url,
                store = store,
                targetPrice = targetPrice,
                initialPrice = currentPrice,
                quantity = quantity,
                onRequestForeground = {
                    runOnUiThread {
                        val bringFront = Intent(this, WebViewActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                        runCatching { startActivity(bringFront) }
                    }
                }
            )
        }

        setContent {
            PriceSniperTheme {
                WebViewScreen(
                    mode = mode,
                    initialUrl = url,
                    headerTitle = title,
                    store = store,
                    targetPrice = targetPrice,
                    quantity = quantity,
                    checkoutEngine = checkoutEngine,
                    onBack = { finish() },
                    onSaveLoginSession = {
                        CookieManager.getInstance().flush()
                        app.settings.setStoreSessionConfirmed(store, true)
                        setResult(RESULT_OK)
                        finish()
                    },
                    onWebViewCreated = { wv ->
                        webViewRef = wv
                        checkoutEngine?.attach(wv)
                    },
                    onPageFinished = {
                        CookieManager.getInstance().flush()
                        checkoutEngine?.onPageFinished()
                    }
                )
            }
        }
    }

    override fun onPause() {
        runCatching { CookieManager.getInstance().flush() }
        super.onPause()
    }

    override fun onDestroy() {
        checkoutEngine?.destroy()
        checkoutEngine = null
        runCatching {
            webViewRef?.stopLoading()
            webViewRef?.destroy()
        }
        webViewRef = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_STORE_ID = "extra_store_id"
        const val EXTRA_PRODUCT_ID = "extra_product_id"
        const val EXTRA_TARGET_PRICE = "extra_target_price"
        const val EXTRA_CURRENT_PRICE = "extra_current_price"
        const val EXTRA_QUANTITY = "extra_quantity"

        const val MODE_LOGIN = "LOGIN"
        const val MODE_AUTO_COD = "AUTO_COD"
        const val MODE_BROWSE = "BROWSE"

        fun createLoginIntent(context: Context, store: Store): Intent =
            Intent(context, WebViewActivity::class.java).apply {
                putExtra(EXTRA_MODE, MODE_LOGIN)
                putExtra(EXTRA_URL, store.loginUrl)
                putExtra(EXTRA_TITLE, "Sign in to ${store.displayName}")
                putExtra(EXTRA_STORE_ID, store.id)
            }

        fun createBrowseIntent(
            context: Context,
            url: String,
            title: String,
            storeId: String = ""
        ): Intent = Intent(context, WebViewActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_MODE, MODE_BROWSE)
            putExtra(EXTRA_URL, url)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_STORE_ID, storeId)
        }

        fun createAutoCodIntent(
            context: Context,
            productId: Long,
            productTitle: String,
            productUrl: String,
            store: Store,
            currentPrice: Double,
            targetPrice: Double,
            quantity: Int
        ): Intent = Intent(context, WebViewActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_MODE, MODE_AUTO_COD)
            putExtra(EXTRA_PRODUCT_ID, productId)
            putExtra(EXTRA_TITLE, productTitle)
            putExtra(EXTRA_URL, productUrl)
            putExtra(EXTRA_STORE_ID, store.id)
            putExtra(EXTRA_CURRENT_PRICE, currentPrice)
            putExtra(EXTRA_TARGET_PRICE, targetPrice)
            putExtra(EXTRA_QUANTITY, quantity)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebViewScreen(
    mode: String,
    initialUrl: String,
    headerTitle: String,
    store: Store,
    targetPrice: Double,
    quantity: Int,
    checkoutEngine: AutoCheckoutEngine?,
    onBack: () -> Unit,
    onSaveLoginSession: () -> Unit,
    onWebViewCreated: (WebView) -> Unit,
    onPageFinished: () -> Unit
) {
    var progress by remember { mutableIntStateOf(0) }
    var currentUrl by remember { mutableStateOf(initialUrl) }
    var webViewInstance by remember { mutableStateOf<WebView?>(null) }
    var showLogs by remember { mutableStateOf(false) }

    val checkoutState = checkoutEngine?.uiState?.collectAsState()?.value

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SniperColors.Background)
    ) {
        // Top Bar
        Surface(
            color = SniperColors.Surface,
            border = BorderStroke(1.dp, SniperColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = SniperColors.TextPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StoreBadge(store = store)
                            if (mode == WebViewActivity.MODE_LOGIN) {
                                StatusPill("SESSION LOGIN", SniperColors.ElectricBlue, SniperColors.BlueContainer)
                            } else if (mode == WebViewActivity.MODE_AUTO_COD) {
                                StatusPill("AUTO-COD LIVE", SniperColors.Emerald, SniperColors.EmeraldContainer)
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = headerTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = SniperColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentUrl,
                            style = MaterialTheme.typography.labelSmall,
                            color = SniperColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { webViewInstance?.reload() }) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Reload",
                            tint = SniperColors.TextSecondary
                        )
                    }
                }
                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = SniperColors.ElectricBlue,
                        trackColor = SniperColors.Border
                    )
                }
            }
        }

        // Auto-COD HUD Banner
        if (mode == WebViewActivity.MODE_AUTO_COD && checkoutState != null) {
            CheckoutHudPanel(
                state = checkoutState,
                targetPrice = targetPrice,
                quantity = quantity,
                showLogs = showLogs,
                onToggleLogs = { showLogs = !showLogs },
                onPause = { checkoutEngine.pauseForManualControl() },
                onResume = { checkoutEngine.resumeAutomation() },
                onCancel = {
                    checkoutEngine.cancelByUser()
                    onBack()
                }
            )
        }

        // Embedded WebView
        Box(modifier = Modifier.weight(1f)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        val cookieManager = CookieManager.getInstance()
                        cookieManager.setAcceptCookie(true)
                        cookieManager.setAcceptThirdPartyCookies(this, true)

                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.userAgentString = PriceScraperEngine.MOBILE_USER_AGENT
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.setSupportZoom(true)
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                if (!url.isNullOrBlank()) currentUrl = url
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                if (!url.isNullOrBlank()) currentUrl = url
                                onPageFinished()
                            }
                        }

                        loadUrl(initialUrl)
                        webViewInstance = this
                        onWebViewCreated(this)
                    }
                }
            )
        }

        // Bottom Login Action Bar
        if (mode == WebViewActivity.MODE_LOGIN) {
            Surface(
                color = SniperColors.Surface,
                border = BorderStroke(1.dp, SniperColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Default.Security,
                        contentDescription = null,
                        tint = SniperColors.Emerald,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Cookies stay on-device only. Sign in, then tap Save.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SniperColors.TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = onSaveLoginSession,
                        colors = ButtonDefaults.buttonColors(containerColor = SniperColors.Emerald),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "Save Session",
                            color = Color(0xFF04241A),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckoutHudPanel(
    state: CheckoutUiState,
    targetPrice: Double,
    quantity: Int,
    showLogs: Boolean,
    onToggleLogs: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    val accentColor = when {
        state.captchaNeeded -> SniperColors.Amber
        state.completed -> SniperColors.Emerald
        state.failed -> SniperColors.Crimson
        state.paused -> SniperColors.Amber
        else -> SniperColors.ElectricBlue
    }
    val bgTint = when {
        state.captchaNeeded -> SniperColors.AmberContainer
        state.completed -> SniperColors.EmeraldContainer
        state.failed -> SniperColors.CrimsonContainer
        else -> SniperColors.SurfaceElevated
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgTint)
            .border(1.dp, accentColor.copy(alpha = 0.45f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = when {
                    state.captchaNeeded -> Icons.Default.Warning
                    state.completed -> Icons.Default.CheckCircle
                    else -> Icons.Default.Security
                },
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.step.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = state.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = SniperColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "Qty $quantity · Max ${formatRupees(targetPrice)}",
                style = MaterialTheme.typography.labelSmall,
                color = SniperColors.TextSecondary
            )
            IconButton(
                onClick = onToggleLogs,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    if (showLogs) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "Toggle logs",
                    tint = SniperColors.TextSecondary
                )
            }
        }

        if (state.captchaNeeded) {
            Text(
                text = "Solve the CAPTCHA or enter OTP directly below, then tap Resume (or finish manually).",
                style = MaterialTheme.typography.bodySmall,
                color = SniperColors.Amber
            )
        }

        AnimatedVisibility(visible = showLogs) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SniperColors.Background.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                state.logs.takeLast(6).forEach { entry ->
                    Text(
                        text = "• $entry",
                        style = MaterialTheme.typography.labelSmall,
                        color = SniperColors.TextSecondary
                    )
                }
            }
        }

        if (!state.completed) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.paused && !state.failed) {
                    Button(
                        onClick = onResume,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = SniperColors.Emerald),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp), tint = Color(0xFF04241A))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Resume Auto-COD", color = Color(0xFF04241A), fontWeight = FontWeight.Bold)
                    }
                } else if (!state.failed) {
                    OutlinedButton(
                        onClick = onPause,
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, SniperColors.Amber.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Pause, null, modifier = Modifier.size(16.dp), tint = SniperColors.Amber)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Take Over", color = SniperColors.Amber)
                    }
                }

                OutlinedButton(
                    onClick = onCancel,
                    border = BorderStroke(1.dp, SniperColors.Crimson.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Close, null, modifier = Modifier.size(16.dp), tint = SniperColors.Crimson)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Abort", color = SniperColors.Crimson)
                }
            }
        }
    }
}
