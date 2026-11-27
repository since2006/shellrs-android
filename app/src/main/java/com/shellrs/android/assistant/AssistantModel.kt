package com.shellrs.android.assistant

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.LocalSettings
import com.shellrs.android.app.Words
import com.shellrs.core.AiPreset
import com.shellrs.core.AiProtocol
import com.shellrs.core.AiProvider
import com.shellrs.core.AiProviderDraft
import com.shellrs.core.Approval
import com.shellrs.core.Core
import com.shellrs.core.HostStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async

/** One of a model service's models, as the menus pick it. */
data class ModelChoice(val provider: AiProvider, val model: String)

/**
 * AI 助手 for the whole app: the model services, which are in the store with the hosts and sync
 * with them, and this device's own choices (whether it is on, the model new conversations use,
 * 批准方式), which do not. Its state changes on [scope]'s thread, the main one.
 *
 * The writes that wait on the keychain run in [scope], the app's, as the hosts' do: leaving the
 * form does not cut them short.
 */
class AssistantModel(
    private val core: Core,
    private val store: HostStore,
    private val settings: LocalSettings,
    private val scope: CoroutineScope,
) {
    /** The model services, in list order. */
    var providers by mutableStateOf(store.aiProviders())
        private set

    /** Read again when the store changed, here or through sync. */
    fun reload() {
        providers = store.aiProviders()
    }

    fun provider(publicId: String?): AiProvider? = providers.firstOrNull { it.publicId == publicId }

    private var on by mutableStateOf(settings.assistantEnabled)

    /** 启用 AI 助手: off, the panel beside a terminal only says where to turn it on. */
    var enabled: Boolean
        get() = on
        set(value) {
            on = value
            settings.assistantEnabled = value
        }

    private var chosenApproval by mutableStateOf(approvalOf(settings.assistantApproval) ?: Approval.APPROVE_FOR_ME)

    /** 批准方式 for new conversations: 帮我批准 from the factory, as on the desktop. */
    var approval: Approval
        get() = chosenApproval
        set(value) {
            chosenApproval = value
            settings.assistantApproval = value.key
        }

    private var defaultProvider by mutableStateOf(settings.assistantProvider)
    private var defaultModelName by mutableStateOf(settings.assistantModel)

    /** The model new conversations use: the one chosen, else the first service's first. */
    val defaultModel: ModelChoice?
        get() {
            val named = provider(defaultProvider) ?: providers.firstOrNull() ?: return null
            return ModelChoice(named, named.modelOrFirst(defaultModelName.takeIf { named.publicId == defaultProvider }))
        }

    fun setDefaultModel(choice: ModelChoice) {
        defaultProvider = choice.provider.publicId
        defaultModelName = choice.model
        settings.assistantProvider = choice.provider.publicId
        settings.assistantModel = choice.model
    }

    /**
     * The model a conversation goes on with: the one it used, or its service's first when the
     * service no longer lists it; the default when the service is gone.
     */
    fun modelFor(provider: String?, model: String?): ModelChoice? {
        val named = provider(provider) ?: return defaultModel
        return ModelChoice(named, named.modelOrFirst(model))
    }

    /** Each service and its models, as the menus list them. */
    val choices: List<Pair<AiProvider, List<ModelChoice>>>
        get() = providers.map { provider -> provider to provider.models.map { ModelChoice(provider, it) } }

    /** Saves a new service, or the changes to [publicId], with [apiKey] when one is typed; returns its public id. */
    suspend fun save(publicId: String?, draft: AiProviderDraft, apiKey: String?): String = scope.async {
        val saved = store.saveAiProvider(publicId, draft, apiKey?.takeIf { it.isNotBlank() })
        reload()
        saved
    }.await()

    /** Deletes a service and its key; the conversations that used it stay. */
    fun delete(provider: AiProvider) {
        store.deleteAiProvider(provider.publicId)
        reload()
    }

    /** Told when a conversation was deleted, or all of them (null): the panels showing one start over. */
    var onConversationDeleted: (String?) -> Unit = {}

    /** 删除全部对话. */
    fun deleteAllConversations() {
        core.deleteAllAssistantConversations()
        onConversationDeleted(null)
    }

    fun conversationDeleted(publicId: String) = onConversationDeleted(publicId)

    /** 测试连接: one short question to the service the form describes, with the key typed or the one saved. */
    suspend fun check(protocol: AiProtocol, baseUrl: String, model: String, apiKey: String?, publicId: String?) =
        core.checkAiProvider(protocol, baseUrl.trim(), model, apiKey?.takeIf { it.isNotBlank() }, publicId)

    /** 刷新模型: the models the service lists. */
    suspend fun listModels(protocol: AiProtocol, baseUrl: String, apiKey: String?, publicId: String?): List<String> =
        core.aiProviderModels(protocol, baseUrl.trim(), apiKey?.takeIf { it.isNotBlank() }, publicId)

    companion object {
        fun approvalOf(key: String?): Approval? = Approval.entries.firstOrNull { it.key == key }
    }
}

/** [model] when the service lists it, else its first: a service always has one. */
fun AiProvider.modelOrFirst(model: String?): String = models.firstOrNull { it == model } ?: models.first()

/** How the desktop writes 批准方式 in its settings; never changes. */
val Approval.key: String
    get() = when (this) {
        Approval.ASK -> "ask"
        Approval.APPROVE_FOR_ME -> "approve_for_me"
        Approval.FULL_ACCESS -> "full_access"
    }

/** Product names are the same in every language. */
val AiProtocol.label: String
    get() = when (this) {
        AiProtocol.ANTHROPIC -> "Anthropic"
        AiProtocol.OPEN_AI -> "OpenAI"
        AiProtocol.OPEN_AI_RESPONSES -> "OpenAI Responses"
    }

/** Where a protocol's requests go, after the address: for a form whose address is empty. */
val AiProtocol.path: String
    get() = when (this) {
        AiProtocol.ANTHROPIC -> "/v1/messages"
        AiProtocol.OPEN_AI -> "/v1/chat/completions"
        AiProtocol.OPEN_AI_RESPONSES -> "/v1/responses"
    }

/** A preset's name: product names are the same in every language. */
val AiPreset.label: String
    get() = when (this) {
        AiPreset.ANTHROPIC -> "Anthropic"
        AiPreset.OPEN_AI -> "OpenAI"
        AiPreset.DEEP_SEEK -> "DeepSeek"
        AiPreset.QWEN -> Words.get(R.string.assistant_preset_qwen)
        AiPreset.KIMI -> "Kimi"
        AiPreset.GLM -> Words.get(R.string.assistant_preset_glm)
        AiPreset.DOUBAO -> Words.get(R.string.assistant_preset_doubao)
        AiPreset.SILICON_FLOW -> Words.get(R.string.assistant_preset_siliconflow)
        AiPreset.OPEN_ROUTER -> "OpenRouter"
        AiPreset.OLLAMA -> "Ollama"
        AiPreset.LM_STUDIO -> "LM Studio"
        AiPreset.CUSTOM -> Words.get(R.string.assistant_preset_custom)
    }

/** `type · N models · address`, as the settings sum a service up. */
val AiProvider.summary: String
    get() = Words.count(R.plurals.assistant_provider_detail, models.size, protocol.label, models.size, baseUrl)
