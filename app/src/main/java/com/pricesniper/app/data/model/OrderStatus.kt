package com.pricesniper.app.data.model

enum class OrderStatus(val label: String) {
    PRICE_DROP("Price Drop"),
    SUCCESS("Order Placed"),
    PAUSED_CAPTCHA("CAPTCHA / OTP"),
    CANCELLED_BY_USER("Cancelled"),
    FAILED("Failed"),
    CAP_REACHED("Cap Reached"),
    OUT_OF_STOCK("Out of Stock");

    companion object {
        fun fromName(name: String): OrderStatus {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: FAILED
        }
    }
}
