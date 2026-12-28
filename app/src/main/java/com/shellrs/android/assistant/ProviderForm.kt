package com.shellrs.android.assistant

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.FormChecks
import com.shellrs.android.app.OpenForm
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.aiProvider
import com.shellrs.android.describe.assistant
import com.shellrs.android.design.NoticeKind
import com.shellrs.core.AiPreset
import com.shellrs.core.AiProvider
import com.shellrs.core.AiProviderDraft
import com.shellrs.core.AiProviderProblem
import com.shellrs.core.AssistantException
import com.shellrs.core.ProviderErrorKind
import com.shellrs.core.aiCommonModels
import com.shellrs.core.aiPresetOf
import com.shellrs.core.aiPresetService
import com.shellrs.core.aiPresets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * What the model service form holds, as the desktop's dialog does: a preset only fills in the API
 * type and the address, and which one the form shows follows the address. A new service starts as
 * OpenAI's. 刷新模型 reads the models the service lists, 测试连接 asks it one short question with the
 * first; neither saves anything. What it starts runs on [scope], the app's.
 */
class ProviderForm(val provider: AiProvider?, private val assistant: AssistantModel, private val scope: CoroutineScope) : OpenForm() {
    enum class Field { NAME, ADDRESS, MODELS }

    /** What 刷新模型 or 测试连接 came to, in words. */
    data class Outcome(val text: String, val kind: NoticeKind)

    private val openAi = aiPresetService(AiPreset.OPEN_AI)!!

    var name by mutableStateOf(provider?.name ?: AiPreset.OPEN_AI.label)
    var protocol by mutableStateOf(provider?.protocol ?: openAi.protocol)
    var baseUrl by mutableStateOf(provider?.baseUrl ?: openAi.baseUrl)
        private set

    /** The key typed: empty keeps the one saved. */
    var apiKey by mutableStateOf("")

    /** In the user's order; empty rows are left out when saved. */
    val models = mutableStateListOf<String>().apply { provider?.models?.let(::addAll) }

    /** The row just added, for its field to be typed in. */
    var newRow by mutableStateOf<Int?>(null)

    var fetching by mutableStateOf<Job?>(null)
        private set
    var fetched by mutableStateOf<Outcome?>(null)
        private set
    var checking by mutableStateOf<Job?>(null)
        private set
    var checked by mutableStateOf<Outcome?>(null)
        private set

    val checks = FormChecks(Field.entries, { if (it == Field.NAME) name.isBlank() else baseUrl.isBlank() }, ::problem)

    private val opened = draft()
    override val changed: Boolean
        get() = draft() != opened || apiKey.isNotEmpty()

    private fun problem(field: Field): String? = when (field) {
        Field.NAME -> AiProviderProblem.NAME.takeIf { name.isBlank() }
        Field.ADDRESS -> AiProviderProblem.BASE_URL.takeIf { !WEB.containsMatchIn(baseUrl.trim()) }
        Field.MODELS -> AiProviderProblem.MODEL.takeIf { draft().models.isEmpty() }
    }?.let(Describe::aiProvider)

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
        newRow = models.lastIndex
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

    /** 刷新模型. A service without a list is no failure: its models are typed. */
    fun fetch() {
        fetched = null
        fetching = scope.launch {
            try {
                fetched = Outcome(addListed(assistant.listModels(protocol, baseUrl, apiKey, provider?.publicId)), NoticeKind.PLAIN)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fetched = if (e is AssistantException.Provider && e.kind == ProviderErrorKind.NOT_FOUND) {
                    Outcome(Words.get(R.string.assistant_no_model_list), NoticeKind.PLAIN)
                } else {
                    Outcome(Describe.assistant(e), NoticeKind.BAD)
                }
            } finally {
                fetching = null
            }
        }
    }

    fun stopFetching() {
        fetching?.cancel()
        fetching = null
    }

    /** 测试连接. */
    fun check() {
        forget()
        val first = draft().models.firstOrNull()
        if (first == null) {
            checked = Outcome(Words.get(R.string.assistant_problem_model), NoticeKind.BAD)
            return
        }
        checking = scope.launch {
            try {
                assistant.check(protocol, baseUrl, first, apiKey, provider?.publicId)
                checked = Outcome(Words.get(R.string.assistant_check_passed, first), NoticeKind.GOOD)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                checked = Outcome(Describe.assistant(e), NoticeKind.BAD)
            } finally {
                checking = null
            }
        }
    }

    /** What was tried is not what the form holds any more, or is given up. */
    fun forget() {
        checking?.cancel()
        checking = null
        checked = null
    }

    override fun end() {
        stopFetching()
        forget()
    }

    fun save(done: () -> Unit) {
        if (!checks.pass()) {
            return
        }
        attempt(scope, Words.get(R.string.cannot_save), Describe::store) {
            assistant.save(provider?.publicId, draft(), apiKey)
            done()
        }
    }

    private companion object {
        /** As the core takes an address: http or https, and a host. */
        val WEB = Regex("^https?://[^/]", RegexOption.IGNORE_CASE)
    }
}
