# Price Sniper

Standalone **Android Price Tracker & Auto-COD Buyer** built with **Kotlin**, **Jetpack Compose (Material 3)**, **Room**, **WorkManager**, and **Android WebView** — with **no external backend or server**.

Monitors prices across **Amazon.in**, **Flipkart**, **Croma**, **Reliance Digital**, and **Myntra**, tracks price history on-device, and can automatically attempt a **Cash on Delivery (COD)** checkout when a tracked item hits your target price inside your configured safety guardrails.

---

## Features

- **4-Tab Dark-First Sniper Console** (`#0B0E14` obsidian theme)
  - **Watchlist:** Tracked items with current lowest price vs. target price (₹), best store badge, quantity, Auto-COD toggle, cooldown **Re-arm** button, daily spend cap progress bar, quick **Check Now**, and cross-store comparison links.
  - **Search & Add:** Live in-app WebView search tabs for Amazon.in, Flipkart, Croma, Reliance Digital, and Myntra, direct URL pasting, and a one-tap **Track This Product** bottom sheet (Target Price ₹, Quantity 1–10, Auto-COD ON/OFF, Only In-Stock, Minimum Seller Rating).
  - **Activity & Orders:** Chronological log of `PRICE_DROP`, `SUCCESS`, `PAUSED_CAPTCHA`, `CANCELLED_BY_USER`, `CAP_REACHED`, `OUT_OF_STOCK`, and `FAILED` events, plus expandable **Price History sparklines** per product.
  - **Settings & Accounts:** Local WebView session login for all 5 stores with cookie-based status detection, plus mandatory safety guardrails.
- **Modular Multi-Site Scraper** (`PriceScraperEngine.kt` + `SiteAdapter.kt`): Headless off-screen WebView with JS rendering, JSON-LD fallback, meta-tag fallback, and ₹ regex fallback.
- **Background Price Monitor** (`PriceCheckWorker.kt`): Periodic `WorkManager` job (15 / 30 / 60 min, optional Wi-Fi Only) that checks primary and secondary cross-store URLs.
- **Auto-COD Checkout Engine** (`AutoCheckoutEngine.kt` + `CheckoutScriptProvider.kt`): Runs visibly inside `WebViewActivity` with your saved `CookieManager` session. Immediately pauses and notifies you if a CAPTCHA or OTP screen is detected before clicking Place Order.

---

## Getting the APK

### Option 1: GitHub Actions (Recommended)
1. Push this repository to GitHub on the `main` branch (or trigger **Actions → Build Android Debug APK → Run workflow**).
2. Download the **`PriceSniper-debug-apk`** artifact containing `app-debug.apk`.
3. Install `app-debug.apk` on any Android 10+ (API 29+) device.

### Option 2: Local Build
Requires JDK 17+ and Android SDK Platform 34:
```bash
./gradlew assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

---

## Setup Guide

### 1. Grant Notification Permission
Allow notifications when prompted on first launch (Android 13+). Notifications are required for:
- **Target Price Hit** alerts (when Auto-COD is OFF)
- **Pre-Order Cancel Countdown** with the **CANCEL ORDER** button
- **CAPTCHA / OTP Manual Handoff** urgent alerts

### 2. Sign In to Store Sessions (On-Device Only)
1. Open the **Settings** tab → **Store Sessions**.
2. Tap **Login** next to Amazon.in, Flipkart, Croma, Reliance Digital, or Myntra.
3. Sign in inside the in-app WebView, verify your **default delivery address** is saved, and tap **Save Session**.
4. Cookies are stored strictly inside Android's local private `CookieManager` storage — nothing is ever uploaded to any server.

### 3. Configure Safety Guardrails
Before arming Auto-COD on any item, review **Settings → Safety Guardrails**:
- **Max Daily Spend Cap (₹):** Default `₹5,000`. Any auto-order whose `price × quantity` would exceed today's remaining cap is automatically blocked and logged.
- **Pre-Order Cancel Countdown:** Default `10 seconds` (adjustable 5–30s). A high-priority notification fires with a **CANCEL ORDER** action before `WebViewActivity` launches. Use **Test Cancel Countdown Notification** to verify it works on your device.
- **Polling Interval:** `15 min`, `30 min` (default), or `60 min`, plus an optional **Wi-Fi Only** toggle.

### 4. Track Products & Arm Auto-COD
1. Open the **Search** tab, search for an item across any of the 5 stores (or switch to URL paste mode).
2. Open the product page and tap **Track This Product**.
3. Set your **Target Price (₹)**, **Quantity (1–10)**, **Only In-Stock**, **Minimum Seller Rating**, and toggle **Enable Auto-COD** only when ready.
4. Once an order triggers (or succeeds), the item enters cooldown (`orderAttempted = true`) and disables Auto-COD on success so it never double-orders. Tap **Re-arm** on the Watchlist card to monitor again.

### 5. Updating Scraper Selectors
If a store changes its HTML layout, update the selector lists at the top of the corresponding adapter in:
- `app/src/main/java/com/pricesniper/app/engine/scraper/SiteAdapter.kt`
- `app/src/main/java/com/pricesniper/app/engine/checkout/CheckoutScriptProvider.kt`

---

## Battery & Background Reliability Tip
On phones with aggressive battery optimization (MIUI, OneUI, ColorOS, OxygenOS), set **Price Sniper → Battery → Unrestricted** so Android does not delay periodic `WorkManager` checks.

## Important Notes
- Auto-COD checkout relies on live mobile website DOM structure, your logged-in session cookies, saved delivery address, and COD availability for your pincode.
- CAPTCHA and OTP prompts always pause automation immediately so you can complete verification manually in the live WebView.
