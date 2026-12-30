package com.pricesniper.app.engine.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class AgentOrderIntent(
    val searchQuery: String,
    val targetPrice: Double,
    val quantity: Int,
    val autoCod: Boolean,
    val usedAi: Boolean,
    val note: String = ""
)

data class GeminiConnectionResult(
    val ok: Boolean,
    val message: String
)

/**
 * Optional on-device AI Shopping Agent powered by the user's own Gemini API key.
 * Calls the Gemini REST API with strict JSON output (`responseMimeType: application/json`)
 * and gracefully falls back to deterministic local parsing when no key is configured
 * or on network / 429 errors.
 */
object ShoppingAgentService {

    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    suspend fun testConnection(apiKey: String, model: String): GeminiConnectionResult =
        withContext(Dispatchers.IO) {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) {
                return@withContext GeminiConnectionResult(false, "Enter a Gemini API key first")
            }
            val prompt = "Return JSON: {\"status\":\"ok\",\"model\":\"$model\"}"
            val response = callGeminiJson(cleanKey, model, prompt)
            response.fold(
                onSuccess = { jsonText ->
                    val status = runCatching { JSONObject(jsonText).optString("status") }.getOrDefault("")
                    if (status.equals("ok", ignoreCase = true) || jsonText.contains("ok")) {
                        GeminiConnectionResult(true, "Connected to $model")
                    } else {
                        GeminiConnectionResult(true, "Reached $model (valid JSON response)")
                    }
                },
                onFailure = { err ->
                    GeminiConnectionResult(false, err.message ?: "Connection failed")
                }
            )
        }

    /**
     * Parses natural language like "Track Casio 168WA under 1500, buy 1 on COD"
     * into strict structured watchlist parameters. Falls back to deterministic regex
     * parsing if no API key is saved or Gemini returns an error / 429.
     */
    suspend fun parseOrderPrompt(
        prompt: String,
        apiKey: String,
        model: String
    ): AgentOrderIntent = withContext(Dispatchers.IO) {
        val cleanPrompt = prompt.trim()
        val fallback = parseDeterministically(cleanPrompt)
        val cleanKey = apiKey.trim()

        if (cleanKey.isEmpty()) {
            return@withContext fallback.copy(
                usedAi = false,
                note = "No API key saved — used local parser"
            )
        }

        val instruction = """
Extract structured product tracking parameters from the user's request for an Indian e-commerce price tracker.
Return ONLY a JSON object with this exact schema:
{
  "searchQuery": string (concise product search query, lowercase),
  "targetPrice": number (INR price threshold, 0 if not mentioned),
  "quantity": integer (1 to 10, default 1),
  "autoCod": boolean (true only if user asks to buy/order/auto-order/COD automatically)
}

User request: "$cleanPrompt"
        """.trimIndent()

        val result = callGeminiJson(cleanKey, model, instruction)
        result.fold(
            onSuccess = { rawJson ->
                runCatching {
                    val obj = JSONObject(rawJson)
                    val query = obj.optString("searchQuery", "").trim().ifBlank { fallback.searchQuery }
                    val target = obj.optDouble("targetPrice", fallback.targetPrice).coerceAtLeast(0.0)
                    val qty = obj.optInt("quantity", fallback.quantity).coerceIn(1, 10)
                    val autoCod = obj.optBoolean("autoCod", fallback.autoCod)
                    AgentOrderIntent(
                        searchQuery = query,
                        targetPrice = target,
                        quantity = qty,
                        autoCod = autoCod,
                        usedAi = true,
                        note = "Parsed by $model"
                    )
                }.getOrElse {
                    fallback.copy(
                        usedAi = false,
                        note = "AI returned unexpected JSON — used local fallback"
                    )
                }
            },
            onFailure = { err ->
                val reason = when {
                    err.message?.contains("429") == true -> "Rate limited (429)"
                    else -> "API unavailable"
                }
                fallback.copy(
                    usedAi = false,
                    note = "$reason — fell back to local parser"
                )
            }
        )
    }

    /**
     * Deterministic regex fallback parser so 1-prompt creation still works
     * cleanly offline or with zero API key configured.
     */
    fun parseDeterministically(prompt: String): AgentOrderIntent {
        val raw = prompt.trim()
        val low = raw.lowercase()

        val autoCod = listOf("cod", "cash on delivery", "pay on delivery", "auto buy", "auto-buy", "auto order", "buy ")
            .any { low.contains(it) }

        val qtyRegex = Regex("""(?:buy|qty|quantity|order)\s*[:=-]?\s*(\d{1,2})\b""")
        val qty = qtyRegex.find(low)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 10) ?: 1

        val priceRegex = Regex("""(?:under|below|less than|max|rs\.?|inr|₹|@)\s*₹?\s*([0-9][0-9,]*(?:\.\d{1,2})?)""")
        val price = priceRegex.find(low)
            ?.groupValues?.getOrNull(1)
            ?.replace(",", "")
            ?.toDoubleOrNull()
            ?: 0.0

        val cleanedQuery = raw
            .replace(Regex("""(?i)\b(track|find|search|snipe|alert me for|watch|please|me)\b"""), " ")
            .replace(Regex("""(?i)\b(under|below|less than|max|at)\s*₹?\s*[0-9][0-9,]*(?:\.\d{1,2})?"""), " ")
            .replace(Regex("""(?i)(?:₹|rs\.?|inr)\s*[0-9][0-9,]*(?:\.\d{1,2})?"""), " ")
            .replace(Regex("""(?i)\b(buy|order|qty|quantity)\s*\d{1,2}\b"""), " ")
            .replace(Regex("""(?i)\b(on|with|via|for)?\s*(cod|cash on delivery|pay on delivery|auto[- ]?cod|auto[- ]?buy|auto[- ]?order)\b"""), " ")
            .replace(Regex("[,.;]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { raw }

        return AgentOrderIntent(
            searchQuery = cleanedQuery.lowercase(),
            targetPrice = price,
            quantity = qty,
            autoCod = autoCod,
            usedAi = false
        )
    }

    private fun callGeminiJson(
        apiKey: String,
        model: String,
        promptText: String
    ): Result<String> {
        val endpoint = "$BASE_URL/$model:generateContent?key=$apiKey"
        var connection: HttpURLConnection? = null
        return runCatching {
            val url = URL(endpoint)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            val payload = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", promptText))
                        )
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("responseMimeType", "application/json")
                        put("temperature", 0.1)
                    }
                )
            }

            OutputStreamWriter(connection!!.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val statusCode = connection!!.responseCode
            val stream = if (statusCode in 200..299) {
                connection!!.inputStream
            } else {
                connection!!.errorStream
            }
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader -> reader.readText() }
            }.orEmpty()

            if (statusCode !in 200..299) {
                val apiMsg = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                throw IllegalStateException("HTTP $statusCode${if (apiMsg.isNotBlank()) ": $apiMsg" else ""}")
            }

            val root = JSONObject(body)
            val text = root.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text", "")
                .orEmpty()
                .trim()

            if (text.isBlank()) {
                throw IllegalStateException("Empty response from $model")
            }
            // Strip accidental markdown fences if any model returns them
            text.removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        }.also {
            connection?.disconnect()
        }
    }
}
