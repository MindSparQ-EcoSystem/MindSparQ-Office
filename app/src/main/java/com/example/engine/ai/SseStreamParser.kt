package com.example.engine.ai

import org.json.JSONObject
import java.io.BufferedReader

/**
 * AI-001: Genuine token-by-token Server-Sent Events (SSE) parser for
 * Google Gemini REST (`:streamGenerateContent?alt=sse`) and OpenRouter (`"stream": true`).
 */
object SseStreamParser {

    /**
     * Parses a Gemini SSE stream, invoking [onDelta] for each non-empty text chunk as it arrives.
     * Returns true if at least one text delta was emitted.
     */
    inline fun parseGeminiSse(
        reader: BufferedReader,
        onDelta: (String) -> Unit
    ): Boolean {
        var emittedAny = false
        while (true) {
            val rawLine = reader.readLine() ?: break
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith(":")) continue
            if (!line.startsWith("data:")) continue

            val payload = line.removePrefix("data:").trim()
            if (payload.isEmpty() || payload == "[DONE]") break

            val delta = extractGeminiTextDelta(payload)
            if (delta.isNotEmpty()) {
                emittedAny = true
                onDelta(delta)
            }
        }
        return emittedAny
    }

    /**
     * Parses an OpenAI/OpenRouter-compatible SSE stream (`choices[0].delta.content`),
     * invoking [onDelta] for each non-empty text chunk as it arrives.
     * Returns true if at least one text delta was emitted.
     */
    inline fun parseOpenRouterSse(
        reader: BufferedReader,
        onDelta: (String) -> Unit
    ): Boolean {
        var emittedAny = false
        while (true) {
            val rawLine = reader.readLine() ?: break
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith(":")) continue
            if (!line.startsWith("data:")) continue

            val payload = line.removePrefix("data:").trim()
            if (payload.isEmpty()) continue
            if (payload == "[DONE]") break

            val delta = extractOpenRouterTextDelta(payload)
            if (delta.isNotEmpty()) {
                emittedAny = true
                onDelta(delta)
            }
        }
        return emittedAny
    }

    fun extractGeminiTextDelta(jsonPayload: String): String {
        return runCatching {
            val root = JSONObject(jsonPayload)
            val candidates = root.optJSONArray("candidates") ?: return ""
            val first = candidates.optJSONObject(0) ?: return ""
            val parts = first.optJSONObject("content")?.optJSONArray("parts") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val text = parts.optJSONObject(i)?.optString("text").orEmpty()
                if (text.isNotEmpty()) sb.append(text)
            }
            sb.toString()
        }.getOrDefault("")
    }

    fun extractOpenRouterTextDelta(jsonPayload: String): String {
        return runCatching {
            val root = JSONObject(jsonPayload)
            val choices = root.optJSONArray("choices") ?: return ""
            val first = choices.optJSONObject(0) ?: return ""
            val deltaObj = first.optJSONObject("delta")
            if (deltaObj != null && !deltaObj.isNull("content")) {
                return deltaObj.optString("content", "")
            }
            // Fallback for non-streaming single-chunk responses
            val msgObj = first.optJSONObject("message")
            if (msgObj != null && !msgObj.isNull("content")) {
                return msgObj.optString("content", "")
            }
            ""
        }.getOrDefault("")
    }
}
