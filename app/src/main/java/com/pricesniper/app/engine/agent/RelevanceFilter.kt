package com.pricesniper.app.engine.agent

import com.pricesniper.app.engine.scraper.SearchCandidate

/**
 * Mandatory deterministic relevance filter applied to every scraped search candidate
 * before displaying matches or auto-checking a store.
 *
 * Hard rule:
 *  - Every alphanumeric model token (containing digits, e.g. "168wa", "xm5", "15")
 *    must appear in the candidate title.
 *  - The primary brand/keyword tokens (e.g. "casio", "sony") must appear in the title.
 *  - Never falls back to Match #1 when candidates fail the filter.
 */
object RelevanceFilter {

    private val accessoryPenaltyWords = listOf(
        "case", "cover", "pouch", "earpad", "cushion", "cable",
        "strap", "band", "screen guard", "tempered glass", "replacement",
        "skin", "sticker", "protector", "charger", "adapter", "holder"
    )

    private val stopWords = setOf(
        "the", "and", "for", "with", "buy", "track", "find", "new",
        "original", "official", "latest", "best", "under", "below",
        "online", "india", "price", "sale", "deal", "cod", "qty",
        "men", "women", "mens", "womens", "unisex", "black", "white",
        "blue", "red", "green", "silver", "gold", "grey", "gray",
        "watch", "digital", "analog", "phone", "mobile", "laptop",
        "headphone", "headphones", "earbuds", "shoes", "sneakers"
    )

    fun extractModelTokens(query: String): List<String> {
        return query.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { token -> token.any { it.isDigit() } && token.isNotEmpty() }
            .distinct()
    }

    fun extractBrandTokens(query: String): List<String> {
        val rawAlpha = query.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { token -> token.length >= 2 && token.none { it.isDigit() } }
            .distinct()
        val nonStop = rawAlpha.filter { it !in stopWords }
        return if (nonStop.isNotEmpty()) nonStop else rawAlpha
    }

    fun isExactCandidateMatch(query: String, title: String): Boolean {
        if (title.isBlank()) return false
        val qLow = query.lowercase().trim()
        val titleLow = title.lowercase()
        val titleCompact = titleLow.replace(Regex("[^a-z0-9]"), "")

        val modelTokens = extractModelTokens(qLow)
        val brandTokens = extractBrandTokens(qLow)

        // Hard Reject 1: Reject unwanted accessories unless explicitly searched for
        for (acc in accessoryPenaltyWords) {
            if (titleLow.contains(acc) && !qLow.contains(acc)) {
                return false
            }
        }

        // Hard Reject 2: All required brand/keyword tokens must match
        for (brand in brandTokens) {
            val brandRegex = Regex("(?<![a-z])${Regex.escape(brand)}(?![a-z])")
            if (!brandRegex.containsMatchIn(titleLow) && !titleCompact.contains(brand)) {
                return false
            }
        }

        // Hard Reject 3: All model-number tokens (containing digits) must match
        for (model in modelTokens) {
            val isPureDigits = model.all { it.isDigit() }
            val matched = if (isPureDigits) {
                Regex("(?<![0-9])${Regex.escape(model)}(?![0-9])").containsMatchIn(titleLow)
            } else {
                // Allows "168wa" to match "A168WA-1WDF" or "A-168WA"
                titleCompact.contains(model)
            }
            if (!matched) {
                return false
            }
        }

        return brandTokens.isNotEmpty() || modelTokens.isNotEmpty()
    }

    /**
     * Strictly filters out wrong products and ranks surviving matches.
     * Returns an empty list if nothing passes — NEVER falls back to an unrelated item.
     */
    fun filterAndRank(query: String, candidates: List<SearchCandidate>): List<SearchCandidate> {
        val passing = candidates.filter { isExactCandidateMatch(query, it.matchedTitle) }
        if (passing.isEmpty()) return emptyList()

        val qLow = query.lowercase().trim()
        val allTokens = qLow.split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }.distinct()

        return passing.sortedByDescending { cand ->
            val titleLow = cand.matchedTitle.lowercase()
            var score = 0
            allTokens.forEach { token ->
                if (titleLow.contains(token)) score += 3
            }
            // Prefer listings with a valid extracted price and full descriptive title
            if (cand.price > 0.0) score += 2
            if (cand.matchedTitle.length >= 18) score += 1
            score
        }
    }

    /**
     * Kept for backwards compatibility — delegates to strict filterAndRank.
     */
    fun rankCandidates(query: String, candidates: List<SearchCandidate>): List<SearchCandidate> {
        return filterAndRank(query, candidates)
    }
}
