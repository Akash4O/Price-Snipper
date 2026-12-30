package com.pricesniper.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.data.prefs.SniperSettings
import com.pricesniper.app.data.prefs.StoreSessionStatus
import com.pricesniper.app.notifications.NotificationHelper
import com.pricesniper.app.ui.AiConnectionUiState
import com.pricesniper.app.ui.components.SniperCard
import com.pricesniper.app.ui.components.StatusPill
import com.pricesniper.app.ui.components.StoreBadge
import com.pricesniper.app.ui.components.formatRupees
import com.pricesniper.app.ui.theme.SniperColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsAndAccountsScreen(
    sessions: List<StoreSessionStatus>,
    settings: SniperSettings,
    todaySpend: Double,
    aiConnectionState: AiConnectionUiState,
    onOpenStoreLogin: (Store) -> Unit,
    onClearStoreSession: (Store) -> Unit,
    onUpdateDailyCap: (Double) -> Unit,
    onUpdateCountdownSeconds: (Int) -> Unit,
    onUpdatePollingInterval: (Int) -> Unit,
    onUpdateWifiOnly: (Boolean) -> Unit,
    onSaveGeminiKey: (String) -> Unit,
    onClearGeminiKey: () -> Unit,
    onUpdateGeminiModel: (String) -> Unit,
    onTestGeminiConnection: (String) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onTestCountdown: () -> Unit
) {
    val context = LocalContext.current
    val notifAllowed = NotificationHelper.canPostNotifications(context)
    var capInput by remember(settings.maxDailySpendCap) {
        mutableStateOf(settings.maxDailySpendCap.toInt().toString())
    }
    var geminiKeyInput by remember { mutableStateOf("") }
    var showGeminiKey by remember { mutableStateOf(false) }
    var modelMenuExpanded by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SniperColors.Background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Settings & Accounts",
                    style = MaterialTheme.typography.headlineSmall,
                    color = SniperColors.TextPrimary
                )
                Text(
                    text = "On-device sessions & mandatory Auto-COD guardrails",
                    style = MaterialTheme.typography.bodySmall,
                    color = SniperColors.TextSecondary
                )
            }
        }

        // Notification permission alert if missing
        if (!notifAllowed) {
            item {
                SniperCard(
                    borderColor = SniperColors.Amber.copy(alpha = 0.6f),
                    containerColor = SniperColors.AmberContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Default.NotificationsActive,
                            null,
                            tint = SniperColors.Amber,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Notifications Disabled",
                                style = MaterialTheme.typography.titleSmall,
                                color = SniperColors.Amber
                            )
                            Text(
                                "Enable notifications to receive price drop alerts and the Cancel Order countdown.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SniperColors.TextPrimary
                            )
                        }
                        Button(
                            onClick = onRequestNotificationPermission,
                            colors = ButtonDefaults.buttonColors(containerColor = SniperColors.Amber),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Allow", color = Color(0xFF291A02), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Safety Guardrails Section
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Icon(Icons.Default.Shield, null, tint = SniperColors.Emerald, modifier = Modifier.size(18.dp))
                Text(
                    text = "Safety Guardrails",
                    style = MaterialTheme.typography.titleMedium,
                    color = SniperColors.TextPrimary
                )
            }
        }

        item {
            SniperCard {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Max Daily Spend Cap
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Max Daily Spend Cap (₹)",
                                style = MaterialTheme.typography.titleSmall,
                                color = SniperColors.TextPrimary
                            )
                            Text(
                                "Spent today: ${formatRupees(todaySpend)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = SniperColors.TextSecondary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = capInput,
                                onValueChange = { capInput = it.filter(Char::isDigit) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                prefix = { Text("₹ ") },
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = SniperColors.ElectricBlue,
                                    unfocusedBorderColor = SniperColors.Border,
                                    focusedContainerColor = SniperColors.Background,
                                    unfocusedContainerColor = SniperColors.Background
                                )
                            )
                            Button(
                                onClick = {
                                    val value = capInput.toDoubleOrNull() ?: settings.maxDailySpendCap
                                    onUpdateDailyCap(value)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = SniperColors.ElectricBlue),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Set")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2500, 5000, 10000, 25000).forEach { preset ->
                                FilterChip(
                                    selected = settings.maxDailySpendCap.toInt() == preset,
                                    onClick = {
                                        capInput = preset.toString()
                                        onUpdateDailyCap(preset.toDouble())
                                    },
                                    label = { Text("₹${preset / 1000}k", style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SniperColors.BlueContainer,
                                        selectedLabelColor = SniperColors.ElectricBlue,
                                        containerColor = SniperColors.Background,
                                        labelColor = SniperColors.TextSecondary
                                    ),
                                    border = BorderStroke(1.dp, SniperColors.Border)
                                )
                            }
                        }
                    }

                    // Pre-Order Cancel Countdown
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.Timer, null, tint = SniperColors.Amber, modifier = Modifier.size(16.dp))
                                Text(
                                    "Pre-Order Cancel Countdown",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = SniperColors.TextPrimary
                                )
                            }
                            Text(
                                "${settings.cancelCountdownSeconds}s",
                                style = MaterialTheme.typography.titleSmall,
                                color = SniperColors.Amber,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Slider(
                            value = settings.cancelCountdownSeconds.toFloat(),
                            onValueChange = { onUpdateCountdownSeconds(it.toInt()) },
                            valueRange = 5f..30f,
                            steps = 24,
                            colors = SliderDefaults.colors(
                                thumbColor = SniperColors.Amber,
                                activeTrackColor = SniperColors.Amber
                            )
                        )
                        OutlinedButton(
                            onClick = onTestCountdown,
                            border = BorderStroke(1.dp, SniperColors.Amber.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Test Cancel Countdown Notification", color = SniperColors.Amber)
                        }
                    }

                    // Polling Interval
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Background Polling Interval",
                            style = MaterialTheme.typography.titleSmall,
                            color = SniperColors.TextPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(15, 30, 60).forEach { mins ->
                                val selected = settings.pollingIntervalMinutes == mins
                                FilterChip(
                                    selected = selected,
                                    onClick = { onUpdatePollingInterval(mins) },
                                    label = {
                                        Text(
                                            "$mins min",
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SniperColors.EmeraldContainer,
                                        selectedLabelColor = SniperColors.Emerald,
                                        containerColor = SniperColors.Background,
                                        labelColor = SniperColors.TextSecondary
                                    ),
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) SniperColors.Emerald.copy(alpha = 0.6f) else SniperColors.Border
                                    )
                                )
                            }
                        }
                    }

                    // Wi-Fi Only toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Wifi, null, tint = SniperColors.ElectricBlue, modifier = Modifier.size(18.dp))
                            Column {
                                Text("Wi-Fi Only Checks", style = MaterialTheme.typography.bodyMedium, color = SniperColors.TextPrimary)
                                Text("Skip mobile data during background polling", style = MaterialTheme.typography.labelSmall, color = SniperColors.TextMuted)
                            }
                        }
                        Switch(
                            checked = settings.wifiOnly,
                            onCheckedChange = onUpdateWifiOnly,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = SniperColors.ElectricBlue
                            )
                        )
                    }
                }
            }
        }

        // AI Shopping Agent (Optional — BYO Gemini API Key)
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 6.dp)
            ) {
                Icon(Icons.Default.AutoAwesome, null, tint = SniperColors.ElectricBlue, modifier = Modifier.size(18.dp))
                Text(
                    text = "AI Shopping Agent (Optional)",
                    style = MaterialTheme.typography.titleMedium,
                    color = SniperColors.TextPrimary
                )
            }
        }

        item {
            SniperCard(
                borderColor = if (settings.hasGeminiApiKey) {
                    SniperColors.ElectricBlue.copy(alpha = 0.55f)
                } else {
                    SniperColors.Border
                }
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Gemini API Key (Encrypted)",
                            style = MaterialTheme.typography.titleSmall,
                            color = SniperColors.TextPrimary
                        )
                        StatusPill(
                            text = if (settings.hasGeminiApiKey) "KEY SAVED" else "FALLBACK MODE",
                            color = if (settings.hasGeminiApiKey) SniperColors.Emerald else SniperColors.TextSecondary,
                            backgroundColor = if (settings.hasGeminiApiKey) SniperColors.EmeraldContainer else SniperColors.SurfaceElevated
                        )
                    }

                    Text(
                        text = "Stored securely via EncryptedSharedPreferences on-device. When unset or rate-limited (429), Price Sniper automatically falls back to deterministic local parsing & RelevanceFilter.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SniperColors.TextSecondary
                    )

                    OutlinedTextField(
                        value = geminiKeyInput,
                        onValueChange = { geminiKeyInput = it },
                        placeholder = {
                            Text(if (settings.hasGeminiApiKey) "•••••••••••• (saved — paste to replace)" else "Paste AIza... Gemini API key")
                        },
                        leadingIcon = { Icon(Icons.Default.Key, null, tint = SniperColors.TextSecondary) },
                        trailingIcon = {
                            IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                                Icon(
                                    if (showGeminiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle key visibility",
                                    tint = SniperColors.TextSecondary
                                )
                            }
                        },
                        visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SniperColors.ElectricBlue,
                            unfocusedBorderColor = SniperColors.Border,
                            focusedContainerColor = SniperColors.Background,
                            unfocusedContainerColor = SniperColors.Background
                        )
                    )

                    ExposedDropdownMenuBox(
                        expanded = modelMenuExpanded,
                        onExpandedChange = { modelMenuExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = settings.geminiModel,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Gemini Model") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = modelMenuExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SniperColors.ElectricBlue,
                                unfocusedBorderColor = SniperColors.Border,
                                focusedContainerColor = SniperColors.Background,
                                unfocusedContainerColor = SniperColors.Background
                            )
                        )
                        ExposedDropdownMenu(
                            expanded = modelMenuExpanded,
                            onDismissRequest = { modelMenuExpanded = false }
                        ) {
                            SniperSettings.SUPPORTED_GEMINI_MODELS.forEach { model ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (model == SniperSettings.GEMINI_MODEL_DEFAULT) "$model (Default)" else model,
                                            color = SniperColors.TextPrimary
                                        )
                                    },
                                    onClick = {
                                        onUpdateGeminiModel(model)
                                        modelMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                onSaveGeminiKey(geminiKeyInput)
                                if (geminiKeyInput.isNotBlank()) geminiKeyInput = ""
                            },
                            enabled = geminiKeyInput.trim().isNotEmpty(),
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = SniperColors.ElectricBlue),
                            shape = RoundedCornerShape(9.dp)
                        ) {
                            Text("Save Key", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                onClearGeminiKey()
                                geminiKeyInput = ""
                            },
                            enabled = settings.hasGeminiApiKey || geminiKeyInput.isNotEmpty(),
                            border = BorderStroke(1.dp, SniperColors.Crimson.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(9.dp)
                        ) {
                            Text("Clear Key", color = SniperColors.Crimson)
                        }
                    }

                    OutlinedButton(
                        onClick = { onTestGeminiConnection(geminiKeyInput) },
                        enabled = !aiConnectionState.isTesting && (settings.hasGeminiApiKey || geminiKeyInput.trim().isNotEmpty()),
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, SniperColors.Emerald.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(9.dp)
                    ) {
                        if (aiConnectionState.isTesting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = SniperColors.Emerald
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Testing Connection...", color = SniperColors.Emerald)
                        } else {
                            Text("Test Connection", color = SniperColors.Emerald, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (aiConnectionState.message.isNotBlank()) {
                        Text(
                            text = aiConnectionState.message,
                            style = MaterialTheme.typography.labelSmall,
                            color = when (aiConnectionState.lastOk) {
                                true -> SniperColors.Emerald
                                false -> SniperColors.Crimson
                                null -> SniperColors.TextSecondary
                            }
                        )
                    }
                }
            }
        }

        // Store Sessions Section
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 6.dp)
            ) {
                Icon(Icons.Default.AccountCircle, null, tint = SniperColors.ElectricBlue, modifier = Modifier.size(18.dp))
                Text(
                    text = "Store Sessions (Local Cookies)",
                    style = MaterialTheme.typography.titleMedium,
                    color = SniperColors.TextPrimary
                )
            }
        }

        items(sessions, key = { it.store.id }) { session ->
            SniperCard(
                borderColor = if (session.isLoggedIn) {
                    SniperColors.Emerald.copy(alpha = 0.45f)
                } else {
                    SniperColors.Border
                }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StoreBadge(store = session.store)
                            StatusPill(
                                text = if (session.isLoggedIn) "LOGGED IN" else "NOT LOGGED IN",
                                color = if (session.isLoggedIn) SniperColors.Emerald else SniperColors.Amber,
                                backgroundColor = if (session.isLoggedIn) SniperColors.EmeraldContainer else SniperColors.AmberContainer
                            )
                        }
                        Text(
                            text = session.detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = SniperColors.TextSecondary
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (session.isLoggedIn) {
                            IconButton(
                                onClick = { onClearStoreSession(session.store) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = "Clear session",
                                    tint = SniperColors.Crimson,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Button(
                            onClick = { onOpenStoreLogin(session.store) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (session.isLoggedIn) SniperColors.SurfaceElevated else SniperColors.ElectricBlue
                            ),
                            shape = RoundedCornerShape(9.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (session.isLoggedIn) "Manage" else "Login",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Privacy note
        item {
            SniperCard(containerColor = SniperColors.Background) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Default.Security, null, tint = SniperColors.Emerald, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Zero-server standalone mode: all session cookies, watchlist prices, and order logs remain strictly inside your Android device's private app storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SniperColors.TextSecondary
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
