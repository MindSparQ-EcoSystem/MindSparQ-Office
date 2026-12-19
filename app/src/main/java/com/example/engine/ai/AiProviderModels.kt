package com.example.engine.ai

enum class AiProviderType(val label: String, val badge: String, val subtitle: String) {
    FIREBASE_AI_LOGIC(
        label = "MindSparQ Built-In AI",
        badge = "Built-In",
        subtitle = "Zero-key Gemini 4 via Firebase AI Logic & App Check"
    ),
    GEMINI_API(
        label = "Google Gemini API",
        badge = "Gemini Key",
        subtitle = "Use your own Gemini API key with live latest models"
    ),
    OPENROUTER_API(
        label = "OpenRouter AI",
        badge = "OpenRouter",
        subtitle = "Latest Free Open-Source & Multi-Vendor models"
    )
}

enum class KeyValidationStatus(val label: String) {
    NOT_CONFIGURED("Not Configured"),
    VALIDATING("Validating…"),
    VALID("Verified"),
    INVALID("Invalid Key")
}

data class RemoteAiModel(
    val id: String,
    val displayName: String,
    val provider: AiProviderType,
    val isFree: Boolean = false,
    val isOpenSource: Boolean = false,
    val contextLength: Int = 0,
    val description: String = ""
)

data class AiProviderHubState(
    val activeProvider: AiProviderType = AiProviderType.FIREBASE_AI_LOGIC,
    val activeModelId: String = "gemini-4-hydrogen",
    val geminiKeyMasked: String = "",
    val hasGeminiKey: Boolean = false,
    val geminiStatus: KeyValidationStatus = KeyValidationStatus.NOT_CONFIGURED,
    val geminiStatusDetail: String = "Enter a Gemini API key to unlock live latest Gemini models.",
    val geminiModels: List<RemoteAiModel> = defaultGeminiCatalog(),
    val openRouterKeyMasked: String = "",
    val hasOpenRouterKey: Boolean = false,
    val openRouterStatus: KeyValidationStatus = KeyValidationStatus.NOT_CONFIGURED,
    val openRouterStatusDetail: String = "Enter an OpenRouter key to unlock latest free open-source models.",
    val openRouterModels: List<RemoteAiModel> = defaultOpenRouterFreeCatalog(),
    val openRouterFreeOnly: Boolean = true,
    val autoDailyUpdateEnabled: Boolean = true,
    val lastCatalogSyncMs: Long = 0L,
    val isSyncingCatalogs: Boolean = false
) {
    val activeModelDisplayName: String
        get() = when (activeProvider) {
            AiProviderType.FIREBASE_AI_LOGIC -> "Gemini 4 Hydrogen / Carbon"
            AiProviderType.GEMINI_API ->
                geminiModels.firstOrNull { it.id == activeModelId }?.displayName ?: activeModelId
            AiProviderType.OPENROUTER_API ->
                openRouterModels.firstOrNull { it.id == activeModelId }?.displayName ?: activeModelId
        }

    val visibleOpenRouterModels: List<RemoteAiModel>
        get() = if (openRouterFreeOnly) {
            openRouterModels.filter { it.isFree }
        } else {
            openRouterModels
        }
}

fun defaultGeminiCatalog(): List<RemoteAiModel> = listOf(
    RemoteAiModel(
        id = "gemini-2.5-pro",
        displayName = "Gemini 2.5 Pro",
        provider = AiProviderType.GEMINI_API,
        contextLength = 1_048_576,
        description = "Flagship reasoning, coding & long-document analysis"
    ),
    RemoteAiModel(
        id = "gemini-2.5-flash",
        displayName = "Gemini 2.5 Flash",
        provider = AiProviderType.GEMINI_API,
        contextLength = 1_048_576,
        description = "Fast multimodal document & bilingual Nepali/EN intelligence"
    ),
    RemoteAiModel(
        id = "gemini-2.5-flash-lite",
        displayName = "Gemini 2.5 Flash-Lite",
        provider = AiProviderType.GEMINI_API,
        contextLength = 1_048_576,
        description = "Ultra-fast low-latency drafting & summarization"
    ),
    RemoteAiModel(
        id = "gemini-2.0-flash",
        displayName = "Gemini 2.0 Flash",
        provider = AiProviderType.GEMINI_API,
        contextLength = 1_048_576,
        description = "Balanced multimodal everyday productivity"
    )
)

fun defaultOpenRouterFreeCatalog(): List<RemoteAiModel> = listOf(
    RemoteAiModel(
        id = "deepseek/deepseek-r1:free",
        displayName = "DeepSeek R1 (Free OSS)",
        provider = AiProviderType.OPENROUTER_API,
        isFree = true,
        isOpenSource = true,
        contextLength = 163_840,
        description = "Open-source deep reasoning model"
    ),
    RemoteAiModel(
        id = "meta-llama/llama-3.3-70b-instruct:free",
        displayName = "Llama 3.3 70B Instruct (Free OSS)",
        provider = AiProviderType.OPENROUTER_API,
        isFree = true,
        isOpenSource = true,
        contextLength = 131_072,
        description = "Meta open-weight flagship writing & office assistant"
    ),
    RemoteAiModel(
        id = "qwen/qwen3-235b-a22b:free",
        displayName = "Qwen 3 235B (Free OSS)",
        provider = AiProviderType.OPENROUTER_API,
        isFree = true,
        isOpenSource = true,
        contextLength = 131_072,
        description = "Strong multilingual & coding open-source model"
    ),
    RemoteAiModel(
        id = "google/gemma-3-27b-it:free",
        displayName = "Gemma 3 27B IT (Free OSS)",
        provider = AiProviderType.OPENROUTER_API,
        isFree = true,
        isOpenSource = true,
        contextLength = 96_000,
        description = "Google open-weight multilingual instruction model"
    ),
    RemoteAiModel(
        id = "mistralai/mistral-small-3.1-24b-instruct:free",
        displayName = "Mistral Small 3.1 24B (Free OSS)",
        provider = AiProviderType.OPENROUTER_API,
        isFree = true,
        isOpenSource = true,
        contextLength = 128_000,
        description = "Fast open-source structured writing & JSON model"
    )
)

object OpenRouterCatalogFilter {
    private val OPEN_SOURCE_VENDORS = listOf(
        "meta-llama", "deepseek", "qwen", "mistral", "google/gemma",
        "nvidia", "microsoft/phi", "nousresearch", "allenai", "huggingface",
        "moonshotai", "z-ai", "openchat", "tngtech", "arcee"
    )

    fun isFreeModel(id: String, promptPrice: String?, completionPrice: String?): Boolean {
        if (id.endsWith(":free", ignoreCase = true)) return true
        val p = promptPrice?.toDoubleOrNull()
        val c = completionPrice?.toDoubleOrNull()
        return p != null && c != null && p == 0.0 && c == 0.0
    }

    fun isOpenSourceFamily(id: String): Boolean {
        val lower = id.lowercase()
        return OPEN_SOURCE_VENDORS.any { lower.contains(it) } || lower.endsWith(":free")
    }

    fun isDailyRefreshDue(lastSyncMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (lastSyncMs <= 0L) return true
        val twentyFourHoursMs = 24L * 60L * 60L * 1000L
        return (nowMs - lastSyncMs) >= twentyFourHoursMs
    }

    fun maskApiKey(rawKey: String): String {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.length <= 8) return "••••${trimmed.takeLast(2)}"
        return "${trimmed.take(5)}••••••${trimmed.takeLast(4)}"
    }
}
