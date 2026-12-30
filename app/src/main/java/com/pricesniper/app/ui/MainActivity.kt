package com.pricesniper.app.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.pricesniper.app.ui.screens.ActivityAndOrdersScreen
import com.pricesniper.app.ui.screens.SearchAndAddScreen
import com.pricesniper.app.ui.screens.SettingsAndAccountsScreen
import com.pricesniper.app.ui.screens.WatchlistScreen
import com.pricesniper.app.ui.theme.PriceSniperTheme
import com.pricesniper.app.ui.theme.SniperColors

private enum class SniperTab(
    val label: String,
    val icon: ImageVector
) {
    WATCHLIST("Watchlist", Icons.Default.TrackChanges),
    SEARCH("Search", Icons.Default.Search),
    ACTIVITY("Activity", Icons.Default.History),
    SETTINGS("Settings", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PriceSniperTheme {
                PriceSniperRoot(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshStoreSessions()
    }
}

@Composable
private fun PriceSniperRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    var currentTab by remember { mutableStateOf(SniperTab.WATCHLIST) }
    val snackbarHostState = remember { SnackbarHostState() }

    val products by viewModel.products.collectAsState()
    val listings by viewModel.listings.collectAsState()
    val attempts by viewModel.orderAttempts.collectAsState()
    val priceHistory by viewModel.priceHistory.collectAsState()
    val todaySpend by viewModel.todaySpend.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val checkingIds by viewModel.checkingProductIds.collectAsState()
    val isCheckingAll by viewModel.isCheckingAll.collectAsState()
    val sessions by viewModel.storeSessions.collectAsState()
    val multiSearchState by viewModel.multiSearchState.collectAsState()
    val aiConnectionState by viewModel.aiConnectionState.collectAsState()
    val isParsingAiPrompt by viewModel.isParsingAiPrompt.collectAsState()

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            // User can still enable notifications later from Settings
        }
    }

    val loginLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshStoreSessions()
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = SniperColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = SniperColors.Surface,
                contentColor = SniperColors.TextPrimary
            ) {
                SniperTab.entries.forEach { tab ->
                    val selected = tab == currentTab
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            currentTab = tab
                            if (tab == SniperTab.SETTINGS) viewModel.refreshStoreSessions()
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = SniperColors.ElectricBlue,
                            selectedTextColor = SniperColors.ElectricBlue,
                            indicatorColor = SniperColors.BlueContainer,
                            unselectedIconColor = SniperColors.TextMuted,
                            unselectedTextColor = SniperColors.TextMuted
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentTab) {
                SniperTab.WATCHLIST -> WatchlistScreen(
                    products = products,
                    listings = listings,
                    checkingIds = checkingIds,
                    isCheckingAll = isCheckingAll,
                    todaySpend = todaySpend,
                    settings = settings,
                    onCheckNow = viewModel::checkProductNow,
                    onCheckAll = viewModel::checkAllNow,
                    onToggleAutoCod = viewModel::toggleAutoCod,
                    onRearm = viewModel::rearmProduct,
                    onUpdateProduct = viewModel::updateProduct,
                    onDeleteProduct = viewModel::deleteProduct,
                    onUpsertListing = viewModel::upsertStoreListing,
                    onDeleteListing = viewModel::deleteListing,
                    onNavigateToSearch = { currentTab = SniperTab.SEARCH }
                )

                SniperTab.SEARCH -> SearchAndAddScreen(
                    multiSearchState = multiSearchState,
                    hasGeminiApiKey = settings.hasGeminiApiKey,
                    isParsingAiPrompt = isParsingAiPrompt,
                    onCreateWithAiPrompt = viewModel::createWithAiPrompt,
                    onStartMultiSearch = viewModel::startMultiStoreSearch,
                    onDismissMatchSheet = viewModel::dismissMatchSheet,
                    onReopenMatchSheet = viewModel::reopenMatchSheet,
                    onAddUnifiedProduct = { displayName, searchQuery, target, qty, autoCod, onlyInStock, minRating, selected ->
                        viewModel.addUnifiedTrackedProduct(
                            displayName = displayName,
                            searchQuery = searchQuery,
                            targetPrice = target,
                            quantity = qty,
                            autoCodEnabled = autoCod,
                            onlyInStock = onlyInStock,
                            minSellerRating = minRating,
                            selectedListings = selected
                        )
                        currentTab = SniperTab.WATCHLIST
                    }
                )

                SniperTab.ACTIVITY -> ActivityAndOrdersScreen(
                    attempts = attempts,
                    products = products,
                    priceHistory = priceHistory,
                    onClearLogs = viewModel::clearActivityLogs
                )

                SniperTab.SETTINGS -> SettingsAndAccountsScreen(
                    sessions = sessions,
                    settings = settings,
                    todaySpend = todaySpend,
                    aiConnectionState = aiConnectionState,
                    onOpenStoreLogin = { store ->
                        loginLauncher.launch(WebViewActivity.createLoginIntent(context, store))
                    },
                    onClearStoreSession = viewModel::clearStoreSession,
                    onUpdateDailyCap = viewModel::updateMaxDailySpendCap,
                    onUpdateCountdownSeconds = viewModel::updateCountdownSeconds,
                    onUpdatePollingInterval = viewModel::updatePollingInterval,
                    onUpdateWifiOnly = viewModel::updateWifiOnly,
                    onSaveGeminiKey = viewModel::saveGeminiApiKey,
                    onClearGeminiKey = viewModel::clearGeminiApiKey,
                    onUpdateGeminiModel = viewModel::updateGeminiModel,
                    onTestGeminiConnection = viewModel::testGeminiConnection,
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onTestCountdown = viewModel::triggerTestCountdown
                )
            }
        }
    }
}
