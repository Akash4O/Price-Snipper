package com.pricesniper.app.engine.agent

import com.pricesniper.app.engine.scraper.SearchCandidate

/**
 * Deterministic rule-based relevance filter used whenever no Gemini API key
 * is configured or the AI endpoint is unavailable / rate-limited.
 */
object RelevanceFilter {

    private val accessoryPenaltyWords = listOf(
        "case", "cover", "pouch", "earpad", "cushion", "cable",
        "strap", "screen guard", "tempered glass", "replacement", "skin", "sticker"
    )

    fun rankCandidates(query: String, candidates: List<SearchCandidate>): List<SearchCandidate> {
        val qLow = query.lowercase().trim()
        val tokens = qLow.split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }.distinct()

        return candidates.sortedByDescending { cand ->
            val titleLow = cand.matchedTitle.lowercase()
            var score = 0
            tokens.forEach { token ->
                if (titleLow.contains(token)) score += 3
            }
            accessoryPenaltyWords.forEach { word ->
                if (titleLow.contains(word) && !qLow.contains(word)) {
                    score -= 4
                }
            }
            if (cand.price > 0.0) score += 1
            score
        }
    }
}
