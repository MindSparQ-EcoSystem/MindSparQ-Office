package com.example.engine.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.core.security.AndroidKeystoreSecretCrypto
import com.example.core.security.KeystoreUnavailableException
import com.example.core.security.SecretCryptoEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

private const val TAG = "AiProviderRegistry"
private const val PREFS_NAME = "mindsparq_ai_provider_vault"
private const val KEYSTORE_ALIAS = "mindsparq_api_key_aes_gcm"
private const val KEY_GEMINI_ENC = "enc_gemini_key"
private const val KEY_OPENROUTER_ENC = "enc_openrouter_key"
private const val KEY_ACTIVE_PROVIDER = "active_provider"
private const val KEY_ACTIVE_MODEL = "active_model"
private const val KEY_AUTO_DAILY = "auto_daily_refresh"
private const val KEY_LAST_SYNC_MS = "last_catalog_sync_ms"
private const val KEY_CACHED_GEMINI_MODELS = "cached_gemini_models_json"
private const val KEY_CACHED_OR_MODELS = "cached_or_models_json"
private const val KEY_OR_FREE_ONLY = "or_free_only"

/**
 * Hardware-backed Android Keystore AES-256-GCM encrypted API Key Vault +
 * Live Validation & Daily Model Catalog Updater for Gemini API and OpenRouter Free Open-Source Models.
 */
class AiProviderRegistry(
    context: Context,
    private val cryptoEngine: SecretCryptoEngine = AndroidKeystoreSecretCrypto(KEYSTORE_ALIAS)
) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<AiProviderHubState> = _state.asStateFlow()

    private fun loadInitialState(): AiProviderHubState {
        val geminiKey = readAndMigrateSecret(KEY_GEMINI_ENC)
        val orKey = readAndMigrateSecret(KEY_OPENROUTER_ENC)
        val activeProvider = runCatching {
            AiProviderType.valueOf(prefs.getString(KEY_ACTIVE_PROVIDER, AiProviderType.FIREBASE_AI_LOGIC.name)!!)
        }.getOrDefault(AiProviderType.FIREBASE_AI_LOGIC)
        val activeModel = prefs.getString(KEY_ACTIVE_MODEL, "gemini-4-hydrogen") ?: "gemini-4-hydrogen"
        val cachedGemini = parseCachedModels(prefs.getString(KEY_CACHED_GEMINI_MODELS, null), AiProviderType.GEMINI_API)
            .ifEmpty { defaultGeminiCatalog() }
        val cachedOr = parseCachedModels(prefs.getString(KEY_CACHED_OR_MODELS, null), AiProviderType.OPENROUTER_API)
            .ifEmpty { defaultOpenRouterFreeCatalog() }

        return AiProviderHubState(
            activeProvider = activeProvider,
            activeModelId = activeModel,
            geminiKeyMasked = OpenRouterCatalogFilter.maskApiKey(geminiKey),
            hasGeminiKey = geminiKey.isNotBlank(),
            geminiStatus = if (geminiKey.isNotBlank()) KeyValidationStatus.VALID else KeyValidationStatus.NOT_CONFIGURED,
            geminiStatusDetail = if (geminiKey.isNotBlank()) {
                "Key saved in Android Keystore · ${cachedGemini.size} models available"
            } else {
                "Enter your Gemini API key to validate & load latest Gemini models."
            },
            geminiModels = cachedGemini,
            openRouterKeyMasked = OpenRouterCatalogFilter.maskApiKey(orKey),
            hasOpenRouterKey = orKey.isNotBlank(),
            openRouterStatus = if (orKey.isNotBlank()) KeyValidationStatus.VALID else KeyValidationStatus.NOT_CONFIGURED,
            openRouterStatusDetail = if (orKey.isNotBlank()) {
                val freeCount = cachedOr.count { it.isFree }
                "Key saved in Android Keystore · $freeCount free open-source models ready"
            } else {
                "Enter your OpenRouter API key to select latest free open-source models."
            },
            openRouterModels = cachedOr,
            openRouterFreeOnly = prefs.getBoolean(KEY_OR_FREE_ONLY, true),
            autoDailyUpdateEnabled = prefs.getBoolean(KEY_AUTO_DAILY, true),
            lastCatalogSyncMs = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
        )
    }

    fun selectProvider(provider: AiProviderType) {
        val current = _state.value
        val nextModel = when (provider) {
            AiProviderType.FIREBASE_AI_LOGIC -> "gemini-4-hydrogen"
            AiProviderType.GEMINI_API -> current.geminiModels.firstOrNull()?.id ?: "gemini-4-hydrogen"
            AiProviderType.OPENROUTER_API -> current.visibleOpenRouterModels.firstOrNull()?.id
                ?: current.openRouterModels.firstOrNull()?.id
                ?: "deepseek/deepseek-r1:free"
        }
        prefs.edit()
            .putString(KEY_ACTIVE_PROVIDER, provider.name)
            .putString(KEY_ACTIVE_MODEL, nextModel)
            .apply()
        _state.update { it.copy(activeProvider = provider, activeModelId = nextModel) }
    }

    fun selectModel(provider: AiProviderType, modelId: String) {
        prefs.edit()
            .putString(KEY_ACTIVE_PROVIDER, provider.name)
            .putString(KEY_ACTIVE_MODEL, modelId)
            .apply()
        _state.update { it.copy(activeProvider = provider, activeModelId = modelId) }
    }

    fun setOpenRouterFreeOnly(freeOnly: Boolean) {
        prefs.edit().putBoolean(KEY_OR_FREE_ONLY, freeOnly).apply()
        _state.update { it.copy(openRouterFreeOnly = freeOnly) }
    }

    fun setAutoDailyUpdate(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_DAILY, enabled).apply()
        _state.update { it.copy(autoDailyUpdateEnabled = enabled) }
    }

    fun clearGeminiKey() {
        prefs.edit().remove(KEY_GEMINI_ENC).apply()
        val fallbackProvider = if (_state.value.activeProvider == AiProviderType.GEMINI_API) {
            AiProviderType.FIREBASE_AI_LOGIC
        } else {
            _state.value.activeProvider
        }
        prefs.edit().putString(KEY_ACTIVE_PROVIDER, fallbackProvider.name).apply()
        _state.update {
            it.copy(
                activeProvider = fallbackProvider,
                geminiKeyMasked = "",
                hasGeminiKey = false,
                geminiStatus = KeyValidationStatus.NOT_CONFIGURED,
                geminiStatusDetail = "Gemini key removed. Built-in MindSparQ Cloud AI remains active."
            )
        }
    }

    fun clearOpenRouterKey() {
        prefs.edit().remove(KEY_OPENROUTER_ENC).apply()
        val fallbackProvider = if (_state.value.activeProvider == AiProviderType.OPENROUTER_API) {
            AiProviderType.FIREBASE_AI_LOGIC
        } else {
            _state.value.activeProvider
        }
        prefs.edit().putString(KEY_ACTIVE_PROVIDER, fallbackProvider.name).apply()
        _state.update {
            it.copy(
                activeProvider = fallbackProvider,
                openRouterKeyMasked = "",
                hasOpenRouterKey = false,
                openRouterStatus = KeyValidationStatus.NOT_CONFIGURED,
                openRouterStatusDetail = "OpenRouter key removed."
            )
        }
    }

    /**
     * Validates a user-entered Gemini API key directly against Google's live models endpoint,
     * encrypts it with Android Keystore on success, and populates all latest generateContent models.
     */
    suspend fun validateAndSaveGeminiKey(rawKey: String): Result<Int> = withContext(Dispatchers.IO) {
        val cleanKey = rawKey.trim()
        if (cleanKey.length < 16) {
            _state.update {
                it.copy(
                    geminiStatus = KeyValidationStatus.INVALID,
                    geminiStatusDetail = "Key format too short. Paste a valid Google AI Studio Gemini API key."
                )
            }
            return@withContext Result.failure(IllegalArgumentException("Invalid Gemini API key format."))
        }

        _state.update {
            it.copy(
                geminiStatus = KeyValidationStatus.VALIDATING,
                geminiStatusDetail = "Validating key & fetching latest Gemini models…"
            )
        }

        runCatching {
            val models = fetchLiveGeminiModels(cleanKey)
            val encrypted = encryptSecret(cleanKey)
            val now = System.currentTimeMillis()
            val selectedModel = models.firstOrNull()?.id ?: "gemini-4-hydrogen"

            prefs.edit()
                .putString(KEY_GEMINI_ENC, encrypted)
                .putString(KEY_CACHED_GEMINI_MODELS, serializeModels(models))
                .putLong(KEY_LAST_SYNC_MS, now)
                .putString(KEY_ACTIVE_PROVIDER, AiProviderType.GEMINI_API.name)
                .putString(KEY_ACTIVE_MODEL, selectedModel)
                .apply()

            _state.update {
                it.copy(
                    activeProvider = AiProviderType.GEMINI_API,
                    activeModelId = selectedModel,
                    geminiKeyMasked = OpenRouterCatalogFilter.maskApiKey(cleanKey),
                    hasGeminiKey = true,
                    geminiStatus = KeyValidationStatus.VALID,
                    geminiStatusDetail = "Verified live · ${models.size} latest Gemini models loaded",
                    geminiModels = models,
                    lastCatalogSyncMs = now
                )
            }
            models.size
        }.onFailure { err ->
            Log.w(TAG, "Gemini key validation failed", err)
            _state.update {
                it.copy(
                    geminiStatus = KeyValidationStatus.INVALID,
                    geminiStatusDetail = err.localizedMessage ?: "Validation failed. Check key & network."
                )
            }
        }
    }

    /**
     * Validates a user-entered OpenRouter API key via `/api/v1/auth/key`, encrypts it in Keystore,
     * and fetches the live OpenRouter model catalog with Free Open-Source models ready to select immediately.
     */
    suspend fun validateAndSaveOpenRouterKey(rawKey: String): Result<Int> = withContext(Dispatchers.IO) {
        val cleanKey = rawKey.trim()
        if (cleanKey.length < 16) {
            _state.update {
                it.copy(
                    openRouterStatus = KeyValidationStatus.INVALID,
                    openRouterStatusDetail = "Key too short. Paste a valid OpenRouter API key (sk-or-v1-…)."
                )
            }
            return@withContext Result.failure(IllegalArgumentException("Invalid OpenRouter API key format."))
        }

        _state.update {
            it.copy(
                openRouterStatus = KeyValidationStatus.VALIDATING,
                openRouterStatusDetail = "Validating OpenRouter key & loading latest free open-source models…"
            )
        }

        runCatching {
            verifyOpenRouterKeyLive(cleanKey)
            val models = fetchLiveOpenRouterModels(cleanKey)
            val freeCount = models.count { it.isFree }
            val encrypted = encryptSecret(cleanKey)
            val now = System.currentTimeMillis()
            val selectedModel = models.firstOrNull { it.isFree }?.id
                ?: models.firstOrNull()?.id
                ?: "deepseek/deepseek-r1:free"

            prefs.edit()
                .putString(KEY_OPENROUTER_ENC, encrypted)
                .putString(KEY_CACHED_OR_MODELS, serializeModels(models))
                .putLong(KEY_LAST_SYNC_MS, now)
                .putString(KEY_ACTIVE_PROVIDER, AiProviderType.OPENROUTER_API.name)
                .putString(KEY_ACTIVE_MODEL, selectedModel)
                .apply()

            _state.update {
                it.copy(
                    activeProvider = AiProviderType.OPENROUTER_API,
                    activeModelId = selectedModel,
                    openRouterKeyMasked = OpenRouterCatalogFilter.maskApiKey(cleanKey),
                    hasOpenRouterKey = true,
                    openRouterStatus = KeyValidationStatus.VALID,
                    openRouterStatusDetail = "Verified live · $freeCount free open-source (${models.size} total) models",
                    openRouterModels = models,
                    lastCatalogSyncMs = now
                )
            }
            freeCount
        }.onFailure { err ->
            Log.w(TAG, "OpenRouter key validation failed", err)
            _state.update {
                it.copy(
                    openRouterStatus = KeyValidationStatus.INVALID,
                    openRouterStatusDetail = err.localizedMessage ?: "Validation failed. Check OpenRouter key."
                )
            }
        }
    }

    /**
     * Everyday Auto-Update ("everyday update"): Refreshes all configured APIs' model catalogs
     * when >24 hours have elapsed or when user taps "Refresh All Now".
     */
    suspend fun syncAllCatalogsIfDue(force: Boolean = false): Result<String> = withContext(Dispatchers.IO) {
        val current = _state.value
        if (!force && (!current.autoDailyUpdateEnabled || !OpenRouterCatalogFilter.isDailyRefreshDue(current.lastCatalogSyncMs))) {
            return@withContext Result.success("Catalogs are already up to date today.")
        }

        _state.update { it.copy(isSyncingCatalogs = true) }
        val updatedParts = mutableListOf<String>()

        try {
            val geminiKey = decryptSecret(prefs.getString(KEY_GEMINI_ENC, null))
            if (geminiKey.isNotBlank()) {
                runCatching { fetchLiveGeminiModels(geminiKey) }.onSuccess { list ->
                    prefs.edit().putString(KEY_CACHED_GEMINI_MODELS, serializeModels(list)).apply()
                    _state.update {
                        it.copy(
                            geminiModels = list,
                            geminiStatus = KeyValidationStatus.VALID,
                            geminiStatusDetail = "Synced today · ${list.size} Gemini models"
                        )
                    }
                    updatedParts.add("Gemini (${list.size})")
                }
            }

            // OpenRouter public catalog refreshes even before key entry so latest free OSS models stay fresh daily!
            val orKey = decryptSecret(prefs.getString(KEY_OPENROUTER_ENC, null))
            runCatching { fetchLiveOpenRouterModels(orKey.takeIf { it.isNotBlank() }) }.onSuccess { list ->
                val freeCount = list.count { it.isFree }
                prefs.edit().putString(KEY_CACHED_OR_MODELS, serializeModels(list)).apply()
                _state.update {
                    it.copy(
                        openRouterModels = list,
                        openRouterStatusDetail = if (it.hasOpenRouterKey) {
                            "Synced today · $freeCount free open-source (${list.size} total)"
                        } else {
                            "$freeCount live free open-source models discovered · Enter key to enable"
                        }
                    )
                }
                updatedParts.add("OpenRouter ($freeCount free OSS)")
            }

            val now = System.currentTimeMillis()
            prefs.edit().putLong(KEY_LAST_SYNC_MS, now).apply()
            _state.update { it.copy(lastCatalogSyncMs = now, isSyncingCatalogs = false) }

            val summary = if (updatedParts.isEmpty()) {
                "Daily check complete (offline or no external updates)."
            } else {
                "Updated daily catalog: ${updatedParts.joinToString(" · ")}"
            }
            Result.success(summary)
        } catch (e: Exception) {
            _state.update { it.copy(isSyncingCatalogs = false) }
            Result.failure(e)
        }
    }

    /**
     * Executes genuine token-by-token SSE streaming chat against the user's selected
     * Custom Gemini API Key OR OpenRouter API Key (AI-001).
     */
    fun streamExternalPrompt(
        provider: AiProviderType,
        modelId: String,
        prompt: String,
        systemInstruction: String
    ): Flow<String> = flow {
        when (provider) {
            AiProviderType.GEMINI_API -> {
                val key = decryptSecret(prefs.getString(KEY_GEMINI_ENC, null))
                require(key.isNotBlank()) { "Gemini API key not configured in Settings." }
                streamGeminiRestSse(key, modelId, prompt, systemInstruction, imageBitmap = null) { delta ->
                    currentCoroutineContext().ensureActive()
                    emit(delta)
                }
            }
            AiProviderType.OPENROUTER_API -> {
                val key = decryptSecret(prefs.getString(KEY_OPENROUTER_ENC, null))
                require(key.isNotBlank()) { "OpenRouter API key not configured in Settings." }
                streamOpenRouterChatSse(key, modelId, prompt, systemInstruction) { delta ->
                    currentCoroutineContext().ensureActive()
                    emit(delta)
                }
            }
            AiProviderType.FIREBASE_AI_LOGIC -> {
                throw IllegalStateException("Built-in Firebase AI Logic should be executed by MindSparqAiEngine.")
            }
        }
    }.flowOn(Dispatchers.IO)

    fun streamExternalVisionPrompt(
        provider: AiProviderType,
        modelId: String,
        bitmap: Bitmap,
        prompt: String,
        systemInstruction: String
    ): Flow<String> = flow {
        when (provider) {
            AiProviderType.GEMINI_API -> {
                val key = decryptSecret(prefs.getString(KEY_GEMINI_ENC, null))
                require(key.isNotBlank()) { "Gemini API key not configured." }
                streamGeminiRestSse(key, modelId, prompt, systemInstruction, imageBitmap = bitmap) { delta ->
                    currentCoroutineContext().ensureActive()
                    emit(delta)
                }
            }
            else -> throw IllegalStateException("Vision routed via built-in Gemini Vision.")
        }
    }.flowOn(Dispatchers.IO)

    // --- Live HTTP API Calls ---

    private fun fetchLiveGeminiModels(apiKey: String): List<RemoteAiModel> {
        val url = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100"
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .get()
            .build()
        httpClient.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val errMsg = parseErrorMessage(bodyStr) ?: "HTTP ${response.code}: Invalid Gemini API key."
                throw IllegalStateException(errMsg)
            }
            val root = JSONObject(bodyStr)
            val arr = root.optJSONArray("models") ?: JSONArray()
            val list = mutableListOf<RemoteAiModel>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val methods = obj.optJSONArray("supportedGenerationMethods")
                var supportsGenerate = false
                if (methods != null) {
                    for (m in 0 until methods.length()) {
                        if (methods.optString(m) == "generateContent") {
                            supportsGenerate = true
                            break
                        }
                    }
                }
                if (!supportsGenerate) continue
                val rawName = obj.optString("name").removePrefix("models/")
                if (!rawName.startsWith("gemini", ignoreCase = true)) continue
                val display = obj.optString("displayName").ifBlank { rawName }
                val inputLimit = obj.optInt("inputTokenLimit", 0)
                val desc = obj.optString("description").take(110)
                list.add(
                    RemoteAiModel(
                        id = rawName,
                        displayName = display,
                        provider = AiProviderType.GEMINI_API,
                        isFree = false,
                        isOpenSource = false,
                        contextLength = inputLimit,
                        description = desc
                    )
                )
            }
            // Sort newest generation models first (e.g., 3.x / 2.5 / 2.0)
            return list.sortedWith(
                compareByDescending<RemoteAiModel> { modelVersionScore(it.id) }
                    .thenBy { it.displayName }
            ).ifEmpty { defaultGeminiCatalog() }
        }
    }

    private fun verifyOpenRouterKeyLive(apiKey: String) {
        val request = Request.Builder()
            .url("https://openrouter.ai/api/v1/auth/key")
            .header("Authorization", "Bearer $apiKey")
            .header("HTTP-Referer", "https://mindsparqeducation.com.np")
            .header("X-Title", "MindSparQ Office")
            .get()
            .build()
        httpClient.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val errMsg = parseErrorMessage(bodyStr) ?: "HTTP ${response.code}: OpenRouter rejected this key."
                throw IllegalStateException(errMsg)
            }
        }
    }

    private fun fetchLiveOpenRouterModels(apiKey: String?): List<RemoteAiModel> {
        val reqBuilder = Request.Builder()
            .url("https://openrouter.ai/api/v1/models")
            .header("HTTP-Referer", "https://mindsparqeducation.com.np")
            .header("X-Title", "MindSparQ Office")
            .get()
        if (!apiKey.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }

        httpClient.newCall(reqBuilder.build()).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("OpenRouter models HTTP ${response.code}")
            }
            val root = JSONObject(bodyStr)
            val data = root.optJSONArray("data") ?: JSONArray()
            val parsed = mutableListOf<RemoteAiModel>()
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { continue }
                val name = obj.optString("name").ifBlank { id }
                val pricing = obj.optJSONObject("pricing")
                val promptPrice = pricing?.optString("prompt")
                val completionPrice = pricing?.optString("completion")
                val isFree = OpenRouterCatalogFilter.isFreeModel(id, promptPrice, completionPrice)
                val isOss = OpenRouterCatalogFilter.isOpenSourceFamily(id)
                val ctx = obj.optInt("context_length", 0)
                val desc = obj.optString("description").take(110)

                parsed.add(
                    RemoteAiModel(
                        id = id,
                        displayName = name,
                        provider = AiProviderType.OPENROUTER_API,
                        isFree = isFree,
                        isOpenSource = isOss,
                        contextLength = ctx,
                        description = desc
                    )
                )
            }
            // Prioritize Free Open-Source models at the top, keep up to 80 clean entries
            return parsed.sortedWith(
                compareByDescending<RemoteAiModel> { it.isFree && it.isOpenSource }
                    .thenByDescending { it.isFree }
                    .thenByDescending { it.contextLength }
            ).take(80).ifEmpty { defaultOpenRouterFreeCatalog() }
        }
    }

    private suspend fun streamGeminiRestSse(
        apiKey: String,
        modelId: String,
        prompt: String,
        systemInstruction: String,
        imageBitmap: Bitmap?,
        onDelta: suspend (String) -> Unit
    ) {
        val parts = JSONArray()
        if (imageBitmap != null) {
            val baos = ByteArrayOutputStream()
            imageBitmap.compress(Bitmap.CompressFormat.JPEG, 85, baos)
            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject().put("mime_type", "image/jpeg").put("data", b64)
                )
            )
        }
        parts.put(JSONObject().put("text", prompt))

        val payload = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
            )
            put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:streamGenerateContent?alt=sse"
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .header("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val bodyStr = response.body?.string().orEmpty()
                throw IllegalStateException(parseErrorMessage(bodyStr) ?: "Gemini API HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("Empty Gemini streaming response.")
            val emitted = body.charStream().buffered().use { reader ->
                SseStreamParser.parseGeminiSse(reader) { delta -> onDelta(delta) }
            }
            if (!emitted) {
                onDelta("No text returned by $modelId.")
            }
        }
    }

    private suspend fun streamOpenRouterChatSse(
        apiKey: String,
        modelId: String,
        prompt: String,
        systemInstruction: String,
        onDelta: suspend (String) -> Unit
    ) {
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemInstruction))
            .put(JSONObject().put("role", "user").put("content", prompt))

        val payload = JSONObject()
            .put("model", modelId)
            .put("stream", true)
            .put("messages", messages)

        val request = Request.Builder()
            .url("https://openrouter.ai/api/v1/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "text/event-stream")
            .header("HTTP-Referer", "https://mindsparqeducation.com.np")
            .header("X-Title", "MindSparQ Office")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val bodyStr = response.body?.string().orEmpty()
                throw IllegalStateException(parseErrorMessage(bodyStr) ?: "OpenRouter HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("Empty OpenRouter streaming response.")
            val emitted = body.charStream().buffered().use { reader ->
                SseStreamParser.parseOpenRouterSse(reader) { delta -> onDelta(delta) }
            }
            if (!emitted) {
                onDelta("No text returned by $modelId.")
            }
        }
    }

    // --- Fail-Closed Android Keystore AES-256-GCM Secret Encryption (SEC-001) ---

    @Throws(KeystoreUnavailableException::class)
    private fun encryptSecret(plain: String): String {
        if (plain.isEmpty()) return ""
        return cryptoEngine.encrypt(plain)
    }

    /**
     * Reads a stored secret and migrates any legacy Base64 (`fb:`) entries into
     * Keystore-backed AES-256-GCM. If migration fails because Keystore is unavailable,
     * the legacy insecure entry is purged rather than left in plaintext/Base64.
     */
    private fun readAndMigrateSecret(prefKey: String): String {
        val stored = prefs.getString(prefKey, null)
        if (stored.isNullOrBlank()) return ""
        if (stored.startsWith("fb:")) {
            val legacyPlain = runCatching {
                String(Base64.decode(stored.removePrefix("fb:"), Base64.NO_WRAP), Charsets.UTF_8)
            }.getOrDefault("")
            if (legacyPlain.isBlank()) {
                prefs.edit().remove(prefKey).apply()
                return ""
            }
            return try {
                val migratedCiphertext = cryptoEngine.encrypt(legacyPlain)
                prefs.edit().putString(prefKey, migratedCiphertext).apply()
                Log.i(TAG, "Migrated legacy obfuscated secret to Android Keystore.")
                legacyPlain
            } catch (e: KeystoreUnavailableException) {
                Log.e(TAG, "Keystore unavailable during legacy secret migration; purging insecure entry.")
                prefs.edit().remove(prefKey).apply()
                ""
            }
        }
        return decryptSecret(stored, prefKey)
    }

    private fun decryptSecret(stored: String?, prefKey: String? = null): String {
        if (stored.isNullOrBlank()) return ""
        if (stored.startsWith("fb:")) {
            // Never accept unmigrated legacy Base64 secrets on runtime read paths.
            if (prefKey != null) prefs.edit().remove(prefKey).apply()
            return ""
        }
        return try {
            cryptoEngine.decrypt(stored)
        } catch (e: KeystoreUnavailableException) {
            Log.w(TAG, "Failed to decrypt stored key via Keystore (key invalidated or device restored).")
            ""
        }
    }

    private fun serializeModels(models: List<RemoteAiModel>): String {
        val arr = JSONArray()
        models.forEach { m ->
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("name", m.displayName)
                    .put("free", m.isFree)
                    .put("oss", m.isOpenSource)
                    .put("ctx", m.contextLength)
                    .put("desc", m.description)
            )
        }
        return arr.toString()
    }

    private fun parseCachedModels(json: String?, provider: AiProviderType): List<RemoteAiModel> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                RemoteAiModel(
                    id = o.optString("id"),
                    displayName = o.optString("name"),
                    provider = provider,
                    isFree = o.optBoolean("free", false),
                    isOpenSource = o.optBoolean("oss", false),
                    contextLength = o.optInt("ctx", 0),
                    description = o.optString("desc", "")
                )
            }.filter { it.id.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    private fun modelVersionScore(id: String): Int {
        val lower = id.lowercase()
        val major = when {
            lower.contains("4.") || lower.contains("4-") -> 400
            lower.contains("3.5") -> 350
            lower.contains("3.") || lower.contains("3-") -> 300
            lower.contains("2.5") -> 250
            lower.contains("2.0") -> 200
            lower.contains("1.5") -> 150
            else -> 100
        }
        val tier = when {
            lower.contains("pro") -> 30
            lower.contains("flash-lite") -> 15
            lower.contains("flash") -> 25
            else -> 10
        }
        val penalty = if (lower.contains("exp") || lower.contains("preview")) -2 else 0
        return major + tier + penalty
    }

    private fun parseErrorMessage(body: String): String? {
        return runCatching {
            val obj = JSONObject(body)
            obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}
