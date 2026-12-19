package com.example.engine.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "MindSparqAiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val DEEP_THINK_TIMEOUT_MS = 45_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val OFFICE_SYSTEM_INSTRUCTION = content {
    text(
        """
        You are MindSparQ Office AI — an expert document, PDF, academic (APA 7), spreadsheet formula,
        presentation, and bilingual (English & Nepali Devanagari नेपाली) productivity assistant.
        - Be concise, accurate, and cleanly structured with headings and bullet points.
        - Preserve Nepali Unicode (देवनागरी) faithfully whenever Nepali is requested or present.
        - Never fabricate facts from a document; clearly note if something is not visible on the provided page.
        """.trimIndent()
    )
}

/**
 * Firebase AI Logic inference gateway for MindSparQ Office:
 * - Standard fast intelligence: gemini-4-hydrogen (ThinkingLevel.LOW) -> gemini-3.5-flash-lite (MINIMAL) fallback
 * - Deep Thinking reasoning: gemini-4-carbon (ThinkingLevel.HIGH, no maxOutputTokens) -> failover on transient errors
 * - Multimodal PDF Page Vision Q&A / OCR / Translation
 * - Multimodal Audio Transcription (English & Nepali Devanagari)
 */
class MindSparqAiEngine {

    private val standardPrimaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = OFFICE_SYSTEM_INSTRUCTION
        )
    }

    private val highThinkingPrimaryModel: GenerativeModel by lazy {
        // High thinking mode: gemini-4-carbon with ThinkingLevel.HIGH and NO maxOutputTokens
        Firebase.ai.generativeModel(
            modelName = "gemini-4-carbon",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
            },
            systemInstruction = OFFICE_SYSTEM_INSTRUCTION
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = OFFICE_SYSTEM_INSTRUCTION
        )
    }

    fun streamTextPrompt(
        prompt: String,
        useHighThinking: Boolean,
        history: List<Content> = emptyList()
    ): Flow<String> = flow {
        val primary = if (useHighThinking) highThinkingPrimaryModel else standardPrimaryModel
        val primaryTimeout = if (useHighThinking) DEEP_THINK_TIMEOUT_MS else PRIMARY_TIMEOUT_MS

        var emittedAny = false
        try {
            withTimeout(primaryTimeout) {
                val stream = if (history.isEmpty()) {
                    primary.generateContentStream(prompt)
                } else {
                    primary.startChat(history = history).sendMessageStream(prompt)
                }
                stream.collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        emittedAny = true
                        emit(delta)
                    }
                }
            }
            if (emittedAny) return@flow
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${primaryTimeout}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (emittedAny || !isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model transient error; falling back to flash-lite", e)
        }

        // Automatic fallback to gemini-3.5-flash-lite
        withTimeout(FALLBACK_TIMEOUT_MS) {
            val stream = if (history.isEmpty()) {
                fallbackModel.generateContentStream(prompt)
            } else {
                fallbackModel.startChat(history = history).sendMessageStream(prompt)
            }
            stream.collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    emit(delta)
                }
            }
        }
    }

    fun streamPdfPageAnalysis(
        pageBitmap: Bitmap,
        prompt: String,
        useHighThinking: Boolean
    ): Flow<String> = flow {
        val multimodalInput = content {
            image(pageBitmap)
            text(prompt)
        }
        streamMultimodalContent(multimodalInput, useHighThinking).collect { emit(it) }
    }

    fun streamAudioTranscription(
        audioBytes: ByteArray,
        mimeType: String,
        instruction: String,
        useHighThinking: Boolean = false
    ): Flow<String> = flow {
        val audioInput = content {
            inlineData(audioBytes, mimeType)
            text(instruction)
        }
        streamMultimodalContent(audioInput, useHighThinking).collect { emit(it) }
    }

    private fun streamMultimodalContent(
        input: Content,
        useHighThinking: Boolean
    ): Flow<String> = flow {
        val primary = if (useHighThinking) highThinkingPrimaryModel else standardPrimaryModel
        val primaryTimeout = if (useHighThinking) DEEP_THINK_TIMEOUT_MS else PRIMARY_TIMEOUT_MS

        var emittedAny = false
        try {
            withTimeout(primaryTimeout) {
                primary.generateContentStream(input).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        emittedAny = true
                        emit(delta)
                    }
                }
            }
            if (emittedAny) return@flow
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Multimodal primary timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (emittedAny || !isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Multimodal primary transient error; falling back", e)
        }

        withTimeout(FALLBACK_TIMEOUT_MS) {
            fallbackModel.generateContentStream(input).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    emit(delta)
                }
            }
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }
}
