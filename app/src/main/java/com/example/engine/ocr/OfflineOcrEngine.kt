package com.example.engine.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * 100% Offline, On-Device OCR Engine powered by Google ML Kit Text Recognition.
 * Supports both English/Latin and Nepali/Hindi Devanagari (नेपाली देवनागरी) scripts
 * without uploading any document or image data to external servers.
 */
object OfflineOcrEngine {

    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val devanagariRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    /**
     * Extracts text offline from [bitmap]. Runs Devanagari recognizer first (which recognizes
     * both Devanagari and Latin characters cleanly on bilingual Nepali/English pages), falling
     * back to pure Latin recognizer when no Devanagari characters are detected.
     */
    suspend fun recognizeTextOffline(
        bitmap: Bitmap,
        preferDevanagari: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val image = InputImage.fromBitmap(bitmap, 0)
            val primaryText = if (preferDevanagari) {
                devanagariRecognizer.process(image).await().text.trim()
            } else {
                latinRecognizer.process(image).await().text.trim()
            }
            if (primaryText.isNotBlank()) {
                primaryText
            } else {
                val fallback = if (preferDevanagari) {
                    latinRecognizer.process(image).await().text.trim()
                } else {
                    devanagariRecognizer.process(image).await().text.trim()
                }
                fallback.ifBlank { "No readable text detected on this page/image." }
            }
        }
    }
}
