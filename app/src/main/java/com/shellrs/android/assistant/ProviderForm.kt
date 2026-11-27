package com.shellrs.android.assistant

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.core.AiPreset
import com.shellrs.core.AiProvider
import com.shellrs.core.AiProviderDraft
import com.shellrs.core.aiCommonModels
import com.shellrs.core.aiPresetOf
import com.shellrs.core.aiPresetService
import com.shellrs.core.aiPresets

/**
 * What the model service form holds, as the desktop's dialog does: a preset only fills in the API
 * type and the address, and which one the form shows follows the address. A new service starts as
 * OpenAI's.
 */
class ProviderForm(provider: AiProvider?) {
    private val openAi = aiPresetService(AiPreset.OPEN_AI)!!

    var name by mutableStateOf(provider?.name ?: AiPreset.OPEN_AI.label)
    var protocol by mutableStateOf(provider?.protocol ?: openAi.protocol)
    var baseUrl by mutableStateOf(provider?.baseUrl ?: openAi.baseUrl)
        private set

    /** The key typed: empty keeps the one saved. */
    var apiKey by mutableStateOf("")

    /** In the user's order; empty rows are left out when saved. */
    val models = mutableStateListOf<String>().apply { provider?.models?.let(::addAll) }

    /** The preset whose address this is, whatever the API type; else 自定义. */
    val preset: AiPreset
        get() = aiPresetOf(baseUrl)

    /** The address as typed: one a preset gives brings its name, while the name is none of the user's own. */
    fun typeAddress(value: String) {
        val before = preset
        baseUrl = value
        val now = preset
        if (now != before && now != AiPreset.CUSTOM) {
            followName(now)
        }
    }

    /** A preset's API type, address and name; 自定义 empties the address, to be typed. */
    fun choosePreset(preset: AiPreset) {
        followName(preset)
        val service = aiPresetService(preset)
        if (service != null) {
            protocol = service.protocol
            baseUrl = service.baseUrl
        } else {
            baseUrl = ""
        }
    }

    /** The preset's name, while the form's is empty or one a preset gave. 自定义 empties it. */
    private fun followName(preset: AiPreset) {
        val typed = name.trim()
        val given = aiPresets().any { it != AiPreset.CUSTOM && it.label == typed }
        if (typed.isEmpty() || given) {
            name = if (preset == AiPreset.CUSTOM) "" else preset.label
        }
    }

    /** 添加模型: an empty row at the end; its index. */
    fun addModel(): Int {
        models += ""
        return models.lastIndex
    }

    /**
     * 刷新模型's result: of the models the service [listed], those its preset adds (each common
     * family's newest, for a service that lists a great many; else all), after the ones the form
     * has; what came of it, in words.
     */
    fun addListed(listed: List<String>): String {
        if (listed.isEmpty()) {
            return Words.get(R.string.assistant_fetched_none)
        }
        val common = aiCommonModels(preset, listed)
        models.removeAll { it.isBlank() }
        val have = models.map { it.trim() }.toMutableSet()
        var added = 0
        for (model in common ?: listed) {
            if (have.add(model)) {
                models += model
                added++
            }
        }
        return when {
            common == null -> Words.count(R.plurals.assistant_fetched, listed.size, listed.size, added)
            common.isEmpty() -> Words.count(R.plurals.assistant_fetched_no_common, listed.size, listed.size)
            else -> Words.count(R.plurals.assistant_fetched_common, listed.size, listed.size, common.size, added)
        }
    }

    /** The service as saving checks it: trimmed, the empty rows left out. */
    fun draft(): AiProviderDraft = AiProviderDraft(
        name = name.trim(),
        protocol = protocol,
        baseUrl = baseUrl.trim(),
        models = models.map { it.trim() }.filter { it.isNotEmpty() },
    )

    /** What 测试连接 tried: when it changes, the result is another service's. */
    fun tried(): List<Any?> = listOf(protocol, baseUrl, apiKey, draft().models.firstOrNull())
}
