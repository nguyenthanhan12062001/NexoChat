package com.nexochat.an.agent

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nexochat.an.core.ChatMessage
import com.nexochat.an.core.Role
import com.nexochat.an.core.ToolCallData
import com.nexochat.an.data.CheckpointStore
import com.nexochat.an.data.ImageStore
import com.nexochat.an.data.db.AppDatabase
import com.nexochat.an.data.db.SessionEntity
import com.nexochat.an.data.env.LinuxEnvironmentManager
import com.nexochat.an.data.env.ShizukuManager
import com.nexochat.an.llm.ApiException
import com.nexochat.an.llm.LlmProvider
import com.nexochat.an.llm.ProviderConfig
import com.nexochat.an.llm.ProviderType
import com.nexochat.an.llm.RequestOptions
import com.nexochat.an.llm.StreamEvent
import com.nexochat.an.llm.ToolSchema
import com.nexochat.an.skills.SkillStore
import com.nexochat.an.tools.EditFileTool
import com.nexochat.an.tools.ListDirTool
import com.nexochat.an.tools.ReadFileTool
import com.nexochat.an.tools.ToolRegistry
import com.nexochat.an.tools.WriteFileTool
import com.nexochat.an.workspace.FileFs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgentEngineAndRetrierIntegrationTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var tempWorkspace: File
    private lateinit var engine: AgentEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempWorkspace = File(context.cacheDir, "agent-ws-${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        db.close()
        tempWorkspace.deleteRecursively()
    }

    private fun buildEngine(
        provider: LlmProvider,
        todoStore: TodoStore = TodoStore(),
    ): AgentEngine {
        val registry = ToolRegistry(listOf(ListDirTool(), ReadFileTool(), WriteFileTool(), EditFileTool()))
        return AgentEngine(
            providerFactory = { provider },
            registry = registry,
            checkpointer = CheckpointStore(db.dao()),
            imageStore = ImageStore(context),
            linuxEnv = LinuxEnvironmentManager(context),
            shizuku = ShizukuManager(context),
            skills = SkillStore(emptyMap(), File(tempWorkspace, ".skills"), { null }, { emptySet() }),
            todoStore = todoStore,
        )
    }

    private val testConfig = ProviderConfig(
        id = "mock-provider",
        name = "Mock",
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = "https://api.example.com/v1",
        model = "test-model",
    )

    // ---- StreamRetrier & stallGuard ----

    @Test
    fun streamRetrier_stallGuard_triggersOnSilenceAndExtendsForThinkingConfigured() = runBlocking {
        // Local notice ThinkingConfigured must NOT count as real response output
        val stalled = runCatching {
            flow {
                emit(StreamEvent.ThinkingConfigured("high"))
                delay(500)
                emit(StreamEvent.TextDelta("too late"))
            }.stallGuard(timeoutMs = 50L, firstOutputTimeoutMs = 200L).toList()
        }.exceptionOrNull()
        assertTrue(stalled is StreamStalledException)

        // When silent window stays below firstOutputTimeout, events pass cleanly
        val ok = flow {
            emit(StreamEvent.ThinkingConfigured("high"))
            delay(40)
            emit(StreamEvent.TextDelta("arrived"))
            emit(StreamEvent.Done("stop"))
        }.stallGuard(timeoutMs = 50L, firstOutputTimeoutMs = 250L).toList()
        assertTrue(ok.any { it is StreamEvent.TextDelta && it.text == "arrived" })
    }

    @Test
    fun streamRetrier_retriesTransientFailuresAndStopsIfOutputAlreadyStarted() = runTest {
        val attempts = AtomicInteger(0)
        val retries = mutableListOf<StreamEvent.Retrying>()
        var text = ""
        val failure = StreamRetrier.run(
            streamFor = {
                flow {
                    val n = attempts.incrementAndGet()
                    if (n < 3) throw ApiException(503, "temporarily busy")
                    emit(StreamEvent.TextDelta("recovered"))
                    emit(StreamEvent.Done("stop"))
                }
            },
            onAttemptStart = { text = "" },
            hasOutput = { text.isNotEmpty() },
            handleEvent = { if (it is StreamEvent.TextDelta) text += it.text },
            retryReason = { it },
            emitEvent = { retries += it },
            stallTimeoutMs = 5_000L,
            allowRetries = true,
            sleep = {},
        )
        assertNull(failure)
        assertEquals(3, attempts.get())
        assertEquals(2, retries.size)
        assertEquals("recovered", text)

        // Partial output prevents retries so deltas aren't duplicated
        val partialAttempts = AtomicInteger(0)
        var partialText = ""
        val partialFailure = StreamRetrier.run(
            streamFor = {
                flow {
                    partialAttempts.incrementAndGet()
                    emit(StreamEvent.TextDelta("chunk1"))
                    emit(StreamEvent.Failure("mid-stream drop", code = 500))
                }
            },
            onAttemptStart = { partialText = "" },
            hasOutput = { partialText.isNotEmpty() },
            handleEvent = { if (it is StreamEvent.TextDelta) partialText += it.text },
            retryReason = { it },
            emitEvent = {},
            stallTimeoutMs = 5_000L,
            allowRetries = true,
            sleep = {},
        )
        assertNotNull(partialFailure)
        assertEquals(1, partialAttempts.get())
    }

    @Test
    fun streamRetrier_formatsStallDescriptionsAndFirstOutputWindow() {
        assertEquals("90s", StreamRetrier.formatStall(90_000))
        assertEquals("5 min", StreamRetrier.formatStall(300_000))
        assertEquals("2 min 30s", StreamRetrier.formatStall(150_000))
        assertTrue(StreamRetrier.isStallFailure(StreamRetrier.STALLED_STREAM_MESSAGE))
        assertTrue(StreamRetrier.describeStall("subagent: Stream stalled - no data received for 90s (timed out)").startsWith("The subagent's model"))
        assertEquals(300_000L, StreamRetrier.firstOutputWindow(60_000L, ThinkingLevel.MEDIUM))
        assertEquals(60_000L, StreamRetrier.firstOutputWindow(60_000L, ThinkingLevel.OFF))
    }

    // ---- Policy helpers & TodoStore & Steering ----

    @Test
    fun policies_todoStore_and_steering_behaveDeterministically() {
        assertEquals(32_000, AutoCompaction.parse("32k"))
        assertEquals(1_500_000, AutoCompaction.parse("1.5m"))
        assertEquals(0, AutoCompaction.parse("auto"))
        assertNull(AutoCompaction.parse("invalid"))
        assertTrue(AutoCompaction.threshold(100_000, 0) in 75_000..90_000)
        assertEquals(50_000, AutoCompaction.threshold(100_000, 50_000))

        assertTrue(RetryPolicy.isRetryable(null, "HTTP 429 too many requests", 429))
        assertFalse(RetryPolicy.isRetryable(null, "Invalid API key", 401))

        val emptyHint = ToolFailurePolicy.emptyArgumentsHint(ToolCallData("1", "write_file", "{}"), "Missing required argument: content")
        assertNotNull(emptyHint)

        val todos = TodoStore()
        todos.beginRun("s1")
        todos.setAll(listOf(TodoItem("Step 1", TodoItem.Status.IN_PROGRESS)))
        assertEquals("s1", todos.owner.value)
        assertEquals(1, todos.todos.value.size)
        todos.beginRun("s2")
        assertEquals("s2", todos.owner.value)
        assertTrue(todos.todos.value.isEmpty())

        val steered = Steering.forModel("Please focus on tests")
        assertTrue(steered.contains("Please focus on tests"))
        assertEquals(steered, Steering.forModel(steered))
    }

    @Test
    fun headlineToolDetection_distinguishesToolchainFromAppStdout() {
        assertEquals("npm", detectMissingHeadlineTool("sh: 1: npm: not found"))
        assertNull(detectMissingHeadlineTool("Build passed successfully"))
        assertEquals(
            "node",
            missingAndroidToolchain("exit code: 127\nstderr (JSON string): \"/bin/sh: node: command not found\""),
        )
        assertNull(
            missingAndroidToolchain("exit code: 0\nstderr (JSON string): \"node: not found\""),
        )
    }

    // ---- AgentEngine Full Multi-Turn Integration ----

    @Test
    fun agentEngine_executesMultiStepToolChain_persistsAndEmitsFileEditedAndFinished() = runTest {
        db.dao().insertSession(SessionEntity("s-agent-1", "Agent Test", 1L, 1L))
        val turn = AtomicInteger(0)
        val fakeProvider = object : LlmProvider {
            override fun streamChat(config: ProviderConfig, apiKey: String, systemPrompt: String, messages: List<ChatMessage>, tools: List<ToolSchema>, options: RequestOptions): Flow<StreamEvent> = flow {
                when (turn.incrementAndGet()) {
                    1 -> {
                        emit(
                            StreamEvent.ToolCallReady(
                                ToolCallData(
                                    id = "call_w",
                                    name = "write_file",
                                    argumentsJson = """{"path":"notes.txt","content":"hello from agent"}""",
                                )
                            )
                        )
                        emit(StreamEvent.Usage(100, 20))
                        emit(StreamEvent.Done("tool_calls"))
                    }
                    2 -> {
                        emit(
                            StreamEvent.ToolCallReady(
                                ToolCallData(
                                    id = "call_r",
                                    name = "read_file",
                                    argumentsJson = """{"path":"notes.txt"}""",
                                )
                            )
                        )
                        emit(StreamEvent.Usage(140, 15))
                        emit(StreamEvent.Done("tool_calls"))
                    }
                    else -> {
                        val toolMsg = messages.lastOrNull { it.role == Role.TOOL }?.text.orEmpty()
                        assertTrue("read_file output should reach round 3", toolMsg.contains("hello from agent"))
                        emit(StreamEvent.TextDelta("All done."))
                        emit(StreamEvent.Usage(180, 10))
                        emit(StreamEvent.Done("stop"))
                    }
                }
            }
        }

        engine = buildEngine(fakeProvider)
        val events = engine.run(
            sessionId = "s-agent-1",
            turnId = "t-1",
            config = testConfig,
            apiKey = "fake-key",
            history = listOf(ChatMessage(role = Role.USER, text = "Write and verify notes.txt")),
            permissionMode = { PermissionMode.FULL_AUTO },
            sessionAllowedTools = mutableSetOf(),
            workspace = FileFs(tempWorkspace),
            options = RequestOptions(),
            maxContextTokens = 64_000,
            mode = AgentMode.ACT,
        ).toList()

        assertTrue(File(tempWorkspace, "notes.txt").readText().contains("hello from agent"))
        assertTrue(events.any { it is AgentEvent.ToolStarted && it.call.name == "write_file" })
        assertTrue(events.any { it is AgentEvent.ToolFinished && it.callId == "call_w" && it.result.ok })
        assertTrue(events.any { it is AgentEvent.FileEdited && it.relPath == "notes.txt" && it.added >= 1 })
        assertTrue(events.any { it is AgentEvent.AssistantCommitted && it.message.text == "All done." })
        assertTrue(events.last() is AgentEvent.Finished && (events.last() as AgentEvent.Finished).reason == null)
    }

    @Test
    fun agentEngine_planModeBlocksMutatingToolAndExposesReadOnlySchemas() = runTest {
        db.dao().insertSession(SessionEntity("s-plan", "Plan Test", 1L, 1L))
        var seenSchemas: List<String> = emptyList()
        val round = AtomicInteger(0)
        val fakeProvider = object : LlmProvider {
            override fun streamChat(config: ProviderConfig, apiKey: String, systemPrompt: String, messages: List<ChatMessage>, tools: List<ToolSchema>, options: RequestOptions): Flow<StreamEvent> = flow {
                if (round.incrementAndGet() == 1) {
                    seenSchemas = tools.map { it.name }
                    // Model tries to call write_file illegally while in PLAN mode
                    emit(StreamEvent.ToolCallReady(ToolCallData("call_bad", "write_file", """{"path":"hack.txt","content":"x"}""")))
                    emit(StreamEvent.Done("tool_calls"))
                } else {
                    emit(StreamEvent.TextDelta("Plan proposed cleanly."))
                    emit(StreamEvent.Done("stop"))
                }
            }
        }
        engine = buildEngine(fakeProvider)
        val events = engine.run(
            sessionId = "s-plan",
            turnId = "t-plan",
            config = testConfig,
            apiKey = "k",
            history = listOf(ChatMessage(role = Role.USER, text = "Plan changes")),
            permissionMode = { PermissionMode.FULL_AUTO },
            sessionAllowedTools = mutableSetOf(),
            workspace = FileFs(tempWorkspace),
            options = RequestOptions(),
            maxContextTokens = 64_000,
            mode = AgentMode.PLAN,
        ).toList()

        assertTrue("read_file" in seenSchemas)
        assertFalse("write_file" in seenSchemas)
        assertFalse(File(tempWorkspace, "hack.txt").exists())
        val refused = events.filterIsInstance<AgentEvent.ToolFinished>().first { it.callId == "call_bad" }
        assertFalse(refused.result.ok)
    }

    @Test
    fun agentEngine_respectsMaxIterationsAndSupportsCancellation() = runBlocking {
        db.dao().insertSession(SessionEntity("s-cap", "Cap", 1L, 1L))
        val infiniteToolProvider = object : LlmProvider {
            override fun streamChat(config: ProviderConfig, apiKey: String, systemPrompt: String, messages: List<ChatMessage>, tools: List<ToolSchema>, options: RequestOptions): Flow<StreamEvent> = flow {
                emit(StreamEvent.ToolCallReady(ToolCallData("call_${System.nanoTime()}", "list_dir", """{"path":"."}""")))
                emit(StreamEvent.Done("tool_calls"))
            }
        }
        engine = buildEngine(infiniteToolProvider)
        val events = engine.run(
            sessionId = "s-cap",
            turnId = "t-cap",
            config = testConfig,
            apiKey = "k",
            history = listOf(ChatMessage(role = Role.USER, text = "loop forever")),
            permissionMode = { PermissionMode.FULL_AUTO },
            sessionAllowedTools = mutableSetOf(),
            workspace = FileFs(tempWorkspace),
            options = RequestOptions(),
            maxContextTokens = 64_000,
            mode = AgentMode.ACT,
            maxIterations = 2,
        ).toList()
        assertTrue(events.any { it is AgentEvent.Error })

        // Cancellation interrupts cleanly without hanging
        val slowProvider = object : LlmProvider {
            override fun streamChat(config: ProviderConfig, apiKey: String, systemPrompt: String, messages: List<ChatMessage>, tools: List<ToolSchema>, options: RequestOptions): Flow<StreamEvent> = flow {
                delay(5_000)
                emit(StreamEvent.TextDelta("never"))
            }
        }
        val slowEngine = buildEngine(slowProvider)
        val job = async {
            slowEngine.run(
                sessionId = "s-cap",
                turnId = "t-cancel",
                config = testConfig,
                apiKey = "k",
                history = listOf(ChatMessage(role = Role.USER, text = "wait")),
                permissionMode = { PermissionMode.FULL_AUTO },
                sessionAllowedTools = mutableSetOf(),
                workspace = FileFs(tempWorkspace),
                options = RequestOptions(),
                maxContextTokens = 64_000,
                mode = AgentMode.ACT,
            ).toList()
        }
        delay(50)
        job.cancel()
        assertThrows(CancellationException::class.java) { runBlocking { job.await() } }
    }
}
