package dev.josh.helferle.feature.assistant

import dev.josh.helferle.feature.assistant.domain.AiSettings
import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.ui.AssistantViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

private class FakeSettings(
    override var enabled: Boolean,
    override var apiKey: String? = "key",
) : AiSettings

private class FakeProvider(
    var result: LlmResult = LlmResult.Success("answer"),
) : LlmProvider {
    val requests = mutableListOf<List<LlmMessage>>()

    override suspend fun reply(history: List<LlmMessage>): LlmResult {
        requests += history
        return result
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AssistantViewModelTest {
    private val provider = FakeProvider()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun aiOffAnswersLocallyAndCallsNothing() {
        val viewModel = AssistantViewModel(provider, FakeSettings(enabled = false))

        viewModel.send("hi")

        assertEquals(
            listOf("hi", "hi"),
            viewModel.state.value.messages
                .map { it.text },
        )
        assertEquals(0, provider.requests.size)
    }

    @Test
    fun blankInputIsIgnoredAndTextIsTrimmed() {
        val viewModel = AssistantViewModel(provider, FakeSettings(enabled = false))

        viewModel.send(" hi ")
        viewModel.send("   ")

        val messages = viewModel.state.value.messages
        assertEquals(listOf("hi" to true, "hi" to false), messages.map { it.text to it.fromUser })
        assertEquals(listOf(0, 1), messages.map { it.id })
    }

    @Test
    fun messagesTypedWhileAiWasOffAreNeverSent() {
        val settings = FakeSettings(enabled = false)
        val viewModel = AssistantViewModel(provider, settings)
        viewModel.send("private note")

        settings.enabled = true
        viewModel.send("hello")

        assertEquals(listOf("hello"), provider.requests.single().map { it.text })
        assertEquals(
            "answer",
            viewModel.state.value.messages
                .last()
                .text,
        )
    }

    @Test
    fun errorTextIsShownButNotSentBack() {
        val viewModel = AssistantViewModel(provider, FakeSettings(enabled = true))
        provider.result = LlmResult.Failure(LlmFailure.NETWORK)
        viewModel.send("first")

        provider.result = LlmResult.Success("answer")
        viewModel.send("second")

        assertEquals(listOf("first", "second"), provider.requests.last().map { it.text })
        assertEquals(false, viewModel.state.value.waiting)
    }
}
