package com.shellrs.android.assistant

import com.shellrs.android.MemorySettings
import com.shellrs.android.TestCore
import com.shellrs.android.TestMain
import com.shellrs.android.app.AppModel
import com.shellrs.android.contains
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.assistant
import com.shellrs.android.waitUntil
import com.shellrs.core.AiPreset
import com.shellrs.core.AiProtocol
import com.shellrs.core.AiProviderDraft
import com.shellrs.core.Approval
import com.shellrs.core.AssistantException
import com.shellrs.core.ProviderErrorKind
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The model services of 设置 › AI 助手 and this device's choices, against a real core and a model service on this computer. */
class AssistantProvidersTest {
    private val test = TestCore()
    private val settings = MemorySettings()
    private val model = TestMain.run { AppModel(test.core, settings, test.scope, test.files, "Test") }
    private val assistant = model.assistant
    private val service = FakeModelService()

    @After
    fun tearDown() {
        service.close()
        test.close()
    }

    private fun draft(name: String = "DeepSeek", models: List<String> = listOf("deepseek-chat")) =
        AiProviderDraft(name, AiProtocol.OPEN_AI, service.baseUrl, models)

    @Test
    fun aKeyIsKeptInTheKeychainOnlyAndGoesWithItsService() = TestMain.run {
        val key = "sk-${UUID.randomUUID()}"
        val id = assistant.save(null, draft(), key)
        assertEquals(key, test.keychain.all["ai_key:$id"])
        assertFalse("a key in the data folder", test.storedBytes().contains(key.toByteArray()))
        assertEquals(listOf("deepseek-chat"), assistant.providers.single().models)

        // Saved again with no key typed: the key stays.
        assistant.save(id, draft(models = listOf("deepseek-reasoner", "deepseek-chat")), "")
        assertEquals(key, test.keychain.all["ai_key:$id"])
        assertEquals(listOf("deepseek-reasoner", "deepseek-chat"), assistant.providers.single().models)
        assertEquals("OpenAI · 2 个模型 · ${service.baseUrl}", assistant.providers.single().summary)

        assistant.delete(assistant.providers.single())
        assertTrue(assistant.providers.isEmpty())
        waitUntil("the key deleted") { test.keychain.all["ai_key:$id"] == null }
    }

    @Test
    fun aFormThatCannotBeSavedSaysWhy() = TestMain.run {
        for ((wrong, words) in listOf(
            draft(name = " ") to "请填写名称",
            AiProviderDraft("x", AiProtocol.OPEN_AI, "ftp://example.com", listOf("m")) to "请填写以 http:// 或 https:// 开头的地址",
            draft(models = listOf(" ", "")) to "请至少添加一个模型",
        )) {
            try {
                assistant.save(null, wrong, null)
                fail("saved: $wrong")
            } catch (e: Exception) {
                assertEquals(words, Describe.store(e))
            }
        }
        assertTrue(assistant.providers.isEmpty())
    }

    @Test
    fun newConversationsUseTheModelChosenElseTheFirstServicesFirst() = TestMain.run {
        assertNull(assistant.defaultModel)
        val first = assistant.save(null, draft(name = "A", models = listOf("a1", "a2")), null)
        val second = assistant.save(null, draft(name = "B", models = listOf("b1", "b2")), null)
        assertEquals("A" to "a1", assistant.defaultModel?.let { it.provider.name to it.model })

        assistant.setDefaultModel(ModelChoice(assistant.provider(second)!!, "b2"))
        assertEquals(second, settings.assistantProvider)
        assertEquals("b2", settings.assistantModel)
        assertEquals("B" to "b2", assistant.defaultModel?.let { it.provider.name to it.model })

        // The model gone from its list: the service's first.
        assistant.save(second, draft(name = "B", models = listOf("b1")), null)
        assertEquals("B" to "b1", assistant.defaultModel?.let { it.provider.name to it.model })
        // The service gone: the first's first.
        assistant.delete(assistant.provider(second)!!)
        assertEquals("A" to "a1", assistant.defaultModel?.let { it.provider.name to it.model })
        // A conversation goes on with its own, and with the default once its service is gone.
        assertEquals("a2", assistant.modelFor(first, "a2")?.model)
        assertEquals("a1", assistant.modelFor(second, "b2")?.model)
        assertEquals(listOf("a1", "a2"), assistant.choices.single().second.map { it.model })
    }

    @Test
    fun theDevicesChoicesAreKeptAsTheDesktopWritesThem() = TestMain.run {
        assertFalse(assistant.enabled)
        assertEquals(Approval.APPROVE_FOR_ME, assistant.approval)
        assistant.enabled = true
        assistant.approval = Approval.FULL_ACCESS
        assertTrue(settings.assistantEnabled)
        assertEquals("full_access", settings.assistantApproval)
        val again = AppModel(test.core, settings, test.scope, test.files, "Test").assistant
        assertTrue(again.enabled)
        assertEquals(Approval.FULL_ACCESS, again.approval)
    }

    @Test
    fun aPresetFillsInTheFormAndTheAddressFindsItsPreset() = TestMain.run {
        val form = ProviderForm(null, assistant, test.scope)
        assertEquals("OpenAI", form.name)
        assertEquals(AiPreset.OPEN_AI, form.preset)
        assertEquals(AiProtocol.OPEN_AI_RESPONSES, form.protocol)

        form.choosePreset(AiPreset.DEEP_SEEK)
        assertEquals("DeepSeek", form.name)
        assertEquals(AiProtocol.OPEN_AI, form.protocol)
        assertEquals("https://api.deepseek.com/v1", form.baseUrl)
        // A name of the user's own stays.
        form.name = "公司的 DeepSeek"
        form.choosePreset(AiPreset.KIMI)
        assertEquals("公司的 DeepSeek", form.name)
        assertEquals("https://api.moonshot.cn/v1", form.baseUrl)
        // A typed address shows its preset; 自定义 empties the address and a preset's name.
        form.name = "Kimi"
        form.typeAddress("https://open.bigmodel.cn/api/paas/v4/")
        assertEquals(AiPreset.GLM, form.preset)
        assertEquals("智谱 GLM", form.name)
        form.choosePreset(AiPreset.CUSTOM)
        assertEquals("", form.baseUrl)
        assertEquals("", form.name)
        assertEquals(AiPreset.CUSTOM, form.preset)

        // Rows left empty are not saved.
        form.models += listOf(" gpt-6 ", "")
        assertEquals(listOf("gpt-6"), form.draft().models)
    }

    @Test
    fun refreshingAddsTheNewestOfALongListAndAllOfAShortOne() = TestMain.run {
        val openAi = ProviderForm(null, assistant, test.scope)
        openAi.addModel()
        openAi.models += "gpt-6.2-sol"
        service.models("gpt-4o", "gpt-6.2-sol", "gpt-6-luna", "gpt-6-realtime", "text-embedding-3-large")
        val listed = assistant.listModels(openAi.protocol, service.baseUrl, "sk-test", null)
        assertEquals("/v1/models", service.requests.last().path)
        assertEquals("Bearer sk-test", service.requests.last().headers["authorization"])
        // The form's address is OpenAI's: only the newest generation, after what it had.
        assertEquals("服务列出 5 个模型，只加常用系列的最新一代：2 个里新加了 1 个", openAi.addListed(listed))
        assertEquals(listOf("gpt-6.2-sol", "gpt-6-luna"), openAi.models)

        val local = ProviderForm(null, assistant, test.scope)
        local.choosePreset(AiPreset.OLLAMA)
        assertEquals("服务列出 2 个模型，新加了 2 个", local.addListed(listOf("qwen3:32b", "llama4:8b")))
        assertEquals("服务没有列出模型，请自己填写", local.addListed(emptyList()))

        service.error(404, "not_found_error", "no such route")
        try {
            assistant.listModels(AiProtocol.OPEN_AI, service.baseUrl, null, null)
            fail("a service without a list listed")
        } catch (e: AssistantException.Provider) {
            assertEquals(ProviderErrorKind.NOT_FOUND, e.kind)
        }
    }

    @Test
    fun testingAsksOneShortQuestionWithTheKeyTypedOrSaved() = TestMain.run {
        service.text("OK")
        assistant.check(AiProtocol.OPEN_AI, service.baseUrl, "deepseek-chat", "sk-typed", null)
        val asked = service.requests.single()
        assertEquals("/v1/chat/completions", asked.path)
        assertEquals("Bearer sk-typed", asked.headers["authorization"])
        assertTrue(asked.body, asked.body.contains("deepseek-chat"))

        // Nothing typed: the key saved for the service.
        val id = assistant.save(null, draft(), "sk-saved")
        service.error(401, "authentication_error", "invalid api key")
        try {
            assistant.check(AiProtocol.OPEN_AI, service.baseUrl, "deepseek-chat", "", id)
            fail("a refused key passed")
        } catch (e: Exception) {
            assertEquals("API Key 被拒绝：检查 Key 是否正确、是否有权使用这个模型（invalid api key）", Describe.assistant(e))
        }
        assertEquals("Bearer sk-saved", service.requests.last().headers["authorization"])
    }
}
