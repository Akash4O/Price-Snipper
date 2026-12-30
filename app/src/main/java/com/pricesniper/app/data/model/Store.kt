package com.pricesniper.app.data.model

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class Store(
    val id: String,
    val displayName: String,
    val shortBadge: String,
    val domain: String,
    val baseUrl: String,
    val loginUrl: String,
    val brandColorHex: Long,
    val authCookieHints: List<String>,
    private val searchUrlPrefix: String,
    private val searchUrlSuffix: String = ""
) {
    AMAZON_IN(
        id = "amazon_in",
        displayName = "Amazon.in",
        shortBadge = "AMZ",
        domain = "amazon.in",
        baseUrl = "https://www.amazon.in",
        loginUrl = "https://www.amazon.in/ap/signin?openid.pape.max_auth_age=0&openid.return_to=https%3A%2F%2Fwww.amazon.in%2F&openid.identity=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0%2Fidentifier_select&openid.assoc_handle=inflex&openid.mode=checkid_setup&openid.claimed_id=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0%2Fidentifier_select&openid.ns=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0",
        brandColorHex = 0xFFFF9900,
        authCookieHints = listOf("at-acbin", "x-acbin", "sess-at-acbin", "sst-acbin", "at-main", "x-main"),
        searchUrlPrefix = "https://www.amazon.in/s?k="
    ),
    FLIPKART(
        id = "flipkart",
        displayName = "Flipkart",
        shortBadge = "FLK",
        domain = "flipkart.com",
        baseUrl = "https://www.flipkart.com",
        loginUrl = "https://www.flipkart.com/account/login",
        brandColorHex = 0xFF2874F0,
        authCookieHints = listOf("at", "rt", "vd", "S", "SN", "ud"),
        searchUrlPrefix = "https://www.flipkart.com/search?q="
    ),
    CROMA(
        id = "croma",
        displayName = "Croma",
        shortBadge = "CRM",
        domain = "croma.com",
        baseUrl = "https://www.croma.com",
        loginUrl = "https://www.croma.com/my-account",
        brandColorHex = 0xFF00E9BF,
        authCookieHints = listOf("authToken", "access_token", "customer", "userToken", "loggedIn", "CromaSession"),
        searchUrlPrefix = "https://www.croma.com/searchB?q=",
        searchUrlSuffix = "%3Arelevance"
    ),
    RELIANCE_DIGITAL(
        id = "reliance_digital",
        displayName = "Reliance Digital",
        shortBadge = "REL",
        domain = "reliancedigital.in",
        baseUrl = "https://www.reliancedigital.in",
        loginUrl = "https://www.reliancedigital.in/login",
        brandColorHex = 0xFFE42529,
        authCookieHints = listOf("token", "auth", "user", "rd_user", "f.session", "access_token"),
        searchUrlPrefix = "https://www.reliancedigital.in/search?q="
    ),
    MYNTRA(
        id = "myntra",
        displayName = "Myntra",
        shortBadge = "MYN",
        domain = "myntra.com",
        baseUrl = "https://www.myntra.com",
        loginUrl = "https://www.myntra.com/login",
        brandColorHex = 0xFFFF3F6C,
        authCookieHints = listOf("at", "uidx", "user", "xsrf", "m_sess", "at_exp"),
        searchUrlPrefix = "https://www.myntra.com/"
    );

    fun buildSearchUrl(query: String): String {
        val clean = query.trim()
        if (this == MYNTRA) {
            val slug = clean.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
            return "$searchUrlPrefix$slug"
        }
        val encoded = URLEncoder.encode(clean, StandardCharsets.UTF_8.toString())
        return "$searchUrlPrefix$encoded$searchUrlSuffix"
    }

    companion object {
        fun fromId(id: String): Store {
            return entries.firstOrNull {
                it.id.equals(id, ignoreCase = true) || it.name.equals(id, ignoreCase = true)
            } ?: AMAZON_IN
        }

        fun fromName(name: String): Store = fromId(name)

        fun detectFromUrl(url: String): Store? {
            val lower = url.lowercase()
            return entries.firstOrNull {
                lower.contains(it.domain) || (it == AMAZON_IN && lower.contains("amzn.")) ||
                    (it == FLIPKART && lower.contains("fkrt.")) ||
                    (it == MYNTRA && lower.contains("myntr.it"))
            }
        }
    }
}
