package com.example.ui.interaction

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import java.util.Locale

/**
 * Single-line middle-ellipsis filename formatter that preserves the leading title
 * AND the file extension so long filenames never break compact viewer toolbars.
 */
object SmartFilenameFormatter {
    fun formatMiddleEllipsis(fileName: String, maxChars: Int = 28): String {
        val trimmed = fileName.trim()
        if (trimmed.length <= maxChars || maxChars < 10) return trimmed

        val dotIndex = trimmed.lastIndexOf('.')
        val hasExtension = dotIndex in 1 until (trimmed.length - 1) && (trimmed.length - dotIndex) <= 8
        if (hasExtension) {
            val ext = trimmed.substring(dotIndex) // e.g. ".pdf"
            val stem = trimmed.substring(0, dotIndex)
            val tailChars = (4 + ext.length).coerceAtMost(maxChars / 2)
            val headChars = (maxChars - tailChars - 1).coerceAtLeast(4)
            if (stem.length + ext.length <= maxChars) return trimmed
            val tailStemCount = (tailChars - ext.length).coerceAtLeast(0)
            val head = trimmed.take(headChars)
            val tail = if (tailStemCount > 0) stem.takeLast(tailStemCount) + ext else ext
            return "$head…$tail"
        }

        val headLen = (maxChars * 2) / 3
        val tailLen = (maxChars - headLen - 1).coerceAtLeast(3)
        return "${trimmed.take(headLen)}…${trimmed.takeLast(tailLen)}"
    }
}

enum class ZoomPreset(val label: String, val scale: Float) {
    FIT_PAGE("Fit", 1.0f),
    ZOOM_125("125%", 1.25f),
    ZOOM_150("150%", 1.5f),
    ZOOM_200("200%", 2.0f),
    ZOOM_300("300%", 3.0f)
}

enum class ReadingLayoutMode(val label: String) {
    CONTINUOUS("Continuous"),
    SINGLE_PAGE("Single Page")
}

/**
 * Synchronized Header + Footer visibility controller shared across MindSparQ document viewers.
 * - Both bars slide and fade together (180ms hide / 200ms show, FastOutSlowInEasing).
 * - Scroll hides both bars cleanly unless auto-hide is suspended (edit mode, sheet/dialog, zoomed pan).
 */
@Stable
class SynchronizedChromeController(initialVisible: Boolean = true) {
    var isVisible by mutableStateOf(initialVisible)
        private set

    var isAutoHideSuspended by mutableStateOf(false)

    fun show() {
        isVisible = true
    }

    fun hideIfAllowed() {
        if (!isAutoHideSuspended) {
            isVisible = false
        }
    }

    fun toggle() {
        if (isAutoHideSuspended) {
            isVisible = true
        } else {
            isVisible = !isVisible
        }
    }

    companion object {
        const val HIDE_DURATION_MS = 180
        const val SHOW_DURATION_MS = 200

        fun headerEnter(): EnterTransition =
            slideInVertically(
                animationSpec = tween(SHOW_DURATION_MS, easing = FastOutSlowInEasing),
                initialOffsetY = { -it }
            ) + fadeIn(tween(SHOW_DURATION_MS, easing = FastOutSlowInEasing))

        fun headerExit(): ExitTransition =
            slideOutVertically(
                animationSpec = tween(HIDE_DURATION_MS, easing = FastOutSlowInEasing),
                targetOffsetY = { -it }
            ) + fadeOut(tween(HIDE_DURATION_MS, easing = FastOutSlowInEasing))

        fun footerEnter(): EnterTransition =
            slideInVertically(
                animationSpec = tween(SHOW_DURATION_MS, easing = FastOutSlowInEasing),
                initialOffsetY = { it }
            ) + fadeIn(tween(SHOW_DURATION_MS, easing = FastOutSlowInEasing))

        fun footerExit(): ExitTransition =
            slideOutVertically(
                animationSpec = tween(HIDE_DURATION_MS, easing = FastOutSlowInEasing),
                targetOffsetY = { it }
            ) + fadeOut(tween(HIDE_DURATION_MS, easing = FastOutSlowInEasing))
    }
}

@Composable
fun rememberSynchronizedChromeController(initialVisible: Boolean = true): SynchronizedChromeController =
    remember { SynchronizedChromeController(initialVisible) }

/**
 * Smooth focal-point-aware Pinch Zoom + Pan state shared across PDF, Text, and Image viewers.
 */
@Stable
class SmartZoomPanState(
    initialScale: Float = 1f,
    val minScale: Float = 1f,
    val maxScale: Float = 3.5f
) {
    var scale by mutableFloatStateOf(initialScale.coerceIn(minScale, maxScale))
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    val isZoomed: Boolean get() = scale > 1.02f

    fun applyPinchAndPan(
        zoomFactor: Float,
        panDelta: Offset,
        centroid: Offset,
        viewportWidth: Float,
        viewportHeight: Float
    ): Float {
        val oldScale = scale
        val newScale = (oldScale * zoomFactor).coerceIn(minScale, maxScale)
        if (newScale <= 1.01f) {
            scale = 1f
            offset = Offset.Zero
            return 1f
        }
        val center = Offset(viewportWidth / 2f, viewportHeight / 2f)
        val focalFromCenter = centroid - center
        val scaleRatio = newScale / oldScale
        val rawOffset = (offset + panDelta - focalFromCenter) * scaleRatio + focalFromCenter
        scale = newScale
        offset = clampOffset(rawOffset, newScale, viewportWidth, viewportHeight)
        return newScale
    }

    fun setZoomPreset(targetScale: Float, viewportWidth: Float = 0f, viewportHeight: Float = 0f): Float {
        val clamped = targetScale.coerceIn(minScale, maxScale)
        scale = clamped
        offset = if (clamped <= 1.01f) {
            Offset.Zero
        } else {
            clampOffset(offset, clamped, viewportWidth, viewportHeight)
        }
        return clamped
    }

    fun toggleSmartDoubleTapZoom(
        tapOffset: Offset,
        viewportWidth: Float,
        viewportHeight: Float
    ): Float {
        return if (scale > 1.2f) {
            setZoomPreset(1f, viewportWidth, viewportHeight)
        } else {
            val target = 2.0f
            val center = Offset(viewportWidth / 2f, viewportHeight / 2f)
            val desiredOffset = (center - tapOffset) * (target - 1f)
            scale = target
            offset = clampOffset(desiredOffset, target, viewportWidth, viewportHeight)
            target
        }
    }

    fun panBy(delta: Offset, viewportWidth: Float, viewportHeight: Float) {
        if (!isZoomed) return
        offset = clampOffset(offset + delta, scale, viewportWidth, viewportHeight)
    }

    private fun clampOffset(
        candidate: Offset,
        currentScale: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): Offset {
        if (viewportWidth <= 0f || viewportHeight <= 0f) return Offset.Zero
        val maxX = ((viewportWidth * (currentScale - 1f)) / 2f).coerceAtLeast(0f)
        val maxY = ((viewportHeight * (currentScale - 1f)) / 2f).coerceAtLeast(0f)
        return Offset(
            x = candidate.x.coerceIn(-maxX, maxX),
            y = candidate.y.coerceIn(-maxY, maxY)
        )
    }
}

/**
 * Real Android Text-to-Speech controller for Voice Reading inside MindSparQ document viewers.
 */
class ReaderTtsController(
    context: Context,
    private val onSpeakingStateChanged: (Boolean) -> Unit
) {
    private var tts: TextToSpeech? = null
    private var isReady = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            isReady = (status == TextToSpeech.SUCCESS)
            if (isReady) {
                tts?.language = Locale.getDefault()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        onSpeakingStateChanged(true)
                    }

                    override fun onDone(utteranceId: String?) {
                        onSpeakingStateChanged(false)
                    }

                    @Deprecated("Deprecated in Android API")
                    override fun onError(utteranceId: String?) {
                        onSpeakingStateChanged(false)
                    }
                })
            }
        }
    }

    fun speak(text: String): Boolean {
        if (!isReady || text.isBlank()) return false
        val clipped = text.trim().take(3800)
        tts?.speak(clipped, TextToSpeech.QUEUE_FLUSH, null, "mindsparq_tts_${System.currentTimeMillis()}")
        onSpeakingStateChanged(true)
        return true
    }

    fun stop() {
        runCatching { tts?.stop() }
        onSpeakingStateChanged(false)
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        isReady = false
    }
}
