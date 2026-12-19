package dev.josh.helferle.feature.assistant

import dev.josh.helferle.core.ai.AgentToolbox
import dev.josh.helferle.core.background.BackgroundWork
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.assistant.domain.ActionStatus
import dev.josh.helferle.feature.assistant.domain.ActionUseCases
import dev.josh.helferle.feature.assistant.domain.AgentRunner
import dev.josh.helferle.feature.assistant.domain.AiSettings
import dev.josh.helferle.feature.assistant.domain.ChatMessage
import dev.josh.helferle.feature.assistant.domain.ChatRepository
import dev.josh.helferle.feature.assistant.domain.ChatSummary
import dev.josh.helferle.feature.assistant.domain.ChatUseCases
import dev.josh.helferle.feature.assistant.domain.FALLBACK_REPLY
import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmRequest
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.domain.MessageOrigin
import dev.josh.helferle.feature.assistant.ui.AssistantViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.JsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

private class FakeSettings(
    override var enabled: Boolean,
    override var apiKey: String? = "key",
) : AiSettings {
    override var dataAccess = false
    override var priceAccess = false
    override var workoutAccess = false
    override var cookbookAccess = false
    override var foodAccess = false
    override var labelAi = false
    override var recipeAi = false
    override var barcodeLookup = false
    override var autoMode = false
    override var maxActions = 5
    override var maxToolRounds = 4
}

private class FakeProvider(
    var result: LlmResult = LlmResult.Success("answer"),
) : LlmProvider {
    val requests = mutableListOf<List<LlmMessage.Chat>>()

    override suspend fun reply(request: LlmRequest): LlmResult {
        requests += request.messages.filterIsInstance<LlmMessage.Chat>()
        return result
    }
}

private class FakeChats : ChatRepository {
    val messages = mutableMapOf<String, MutableList<ChatMessage>>()

    override fun observeChats(): Flow<List<ChatSummary>> = emptyFlow()

    override suspend fun loadMessages(chatId: String): List<ChatMessage> = messages[chatId].orEmpty().toList()

    override suspend fun insertChat(
        id: String,
        title: String,
        now: Long,
    ) {
        messages[id] = mutableListOf()
    }

    override suspend fun softDeleteChat(
        id: String,
        now: Long,
    ) = Unit

    override suspend fun restoreChat(
        id: String,
        now: Long,
    ) = Unit

    override suspend fun updateAction(
        messageId: String,
        status: ActionStatus,
        undoData: JsonObject?,
        now: Long,
    ) = Unit

    override suspend fun insertMessage(
        chatId: String,
        message: ChatMessage,
        now: Long,
    ) {
        messages.getValue(chatId) += message
    }
}

private class CountingBackground : BackgroundWork {
    var begun = 0
    var ended = 0

    override fun begin() {
        begun++
    }

    override fun end() {
        ended++
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AssistantViewModelTest {
    private val provider = FakeProvider()
    private val stored = FakeChats()

    private val background = CountingBackground()

    private fun viewModel(settings: AiSettings) =
        AssistantViewModel(
            agent = AgentRunner(provider, AgentToolbox(), settings) { LocalDateTime(2026, 12, 13, 9, 0) },
            settings = settings,
            chats = ChatUseCases(stored, RandomIdGenerator, TimeProvider { 0 }),
            actions = ActionUseCases(stored, AgentToolbox(), TimeProvider { 0 }),
            background = background,
        )

    @Test
    fun theAppStaysAwakeOnlyWhileAnAnswerLoads() {
        viewModel(FakeSettings(enabled = false)).send("local")
        assertEquals(0, background.begun)

        provider.result = LlmResult.Failure(LlmFailure.NETWORK)
        viewModel(FakeSettings(enabled = true)).send("to the AI")

        assertEquals(1, background.begun)
        assertEquals(1, background.ended)
    }

    @Test
    fun deletingTheOpenChatStartsANewOne() {
        val viewModel = viewModel(FakeSettings(enabled = false))
        viewModel.send("first")
        val firstChat = stored.messages.keys.single()

        viewModel.chatDeleted("another chat")
        assertEquals(2, viewModel.state.value.messages.size)

        viewModel.chatDeleted(firstChat)
        assertEquals(emptyList(), viewModel.state.value.messages)
        viewModel.send("second")
        assertEquals(2, stored.messages.size)
    }

    @Test
    fun newChatStartsASecondChatAndTheFirstCanBeReopened() {
        val viewModel = viewModel(FakeSettings(enabled = false))
        viewModel.send("first")
        val firstChat = stored.messages.keys.single()

        viewModel.newChat()
        assertEquals(emptyList(), viewModel.state.value.messages)
        viewModel.send("second")
        assertEquals(2, stored.messages.size)

        viewModel.openChat(firstChat)
        viewModel.send("more")

        assertEquals(2, stored.messages.size)
        assertEquals(
            listOf("first", FALLBACK_REPLY, "more", FALLBACK_REPLY),
            stored.messages.getValue(firstChat).map { it.text },
        )
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun aiOffAnswersLocallyAndCallsNothing() {
        val viewModel = viewModel(FakeSettings(enabled = false))

        viewModel.send("hi")

        assertEquals(
            listOf(MessageOrigin.LOCAL, MessageOrigin.LOCAL),
            viewModel.state.value.messages
                .map { it.origin },
        )
        assertEquals(
            listOf("hi", "hi"),
            viewModel.state.value.messages
                .map { it.text },
        )
        assertEquals(0, provider.requests.size)
    }

    @Test
    fun blankInputIsIgnoredAndTextIsTrimmed() {
        val viewModel = viewModel(FakeSettings(enabled = false))

        viewModel.send(" hi ")
        viewModel.send("   ")

        val messages = viewModel.state.value.messages
        assertEquals(listOf("hi" to true, "hi" to false), messages.map { it.text to it.fromUser })
    }

    @Test
    fun messagesTypedWhileAiWasOffAreNeverSent() {
        val settings = FakeSettings(enabled = false)
        val viewModel = viewModel(settings)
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
        val viewModel = viewModel(FakeSettings(enabled = true))
        provider.result = LlmResult.Failure(LlmFailure.NETWORK)
        viewModel.send("first")

        provider.result = LlmResult.Success("answer")
        viewModel.send("second")

        assertEquals(listOf("first", "second"), provider.requests.last().map { it.text })
        assertEquals(false, viewModel.state.value.waiting)
    }
}
