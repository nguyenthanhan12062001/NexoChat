package com.nexochat.an.llm

import com.nexochat.an.agent.ThinkingLevel
import com.nexochat.an.core.ChatMessage
import com.nexochat.an.core.Role
import com.nexochat.an.core.ToolCallData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmProvidersAndFailoverTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient()

    private fun sampleTools() = listOf(
        ToolSchema(
            name = "read_file",
            description = "Read file",
            parametersJson = buildJsonObject {
                put("type", "object")
                put("additionalProperties", false)
            },
        )
    )

    // ---- OpenAiCompatProvider ----

    @Test
    fun openAiCompat_buildRequestBody_handlesMaxCompletionTokensSystemNotesAndOpenRouterCache() {
        val compat = OpenAiCompatProvider(client, json)
        val openRouterCfg = ProviderConfig(
            id = "or",
            name = "OpenRouter",
            type = ProviderType.OPENAI_COMPAT,
            baseUrl = "https://openrouter.ai/api/v1",
            model = "anthropic/claude-sonnet-4",
        )
        val messages = listOf(
            ChatMessage(role = Role.USER, text = "Hello"),
            ChatMessage(role = Role.SYSTEM, text = "Compacted note earlier"),
        )
        val body = compat.buildRequestBody(openRouterCfg, "You are helpful.", messages, sampleTools(), RequestOptions())
        val msgArray = body["messages"]!!.jsonArray
        assertEquals(2, msgArray.size)
        val systemMsg = msgArray[0].jsonObject
        assertEquals("system", systemMsg["role"]!!.jsonPrimitive.content)
        val sysText = systemMsg["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        assertTrue(sysText.contains("You are helpful."))
        assertTrue(sysText.contains("Compacted note earlier"))
        assertEquals("ephemeral", systemMsg["content"]!!.jsonArray[0].jsonObject["cache_control"]!!.jsonObject["type"]!!.jsonPrimitive.content)

        val gpt5Cfg = ProviderConfig(
            id = "oai",
            name = "OpenAI",
            type = ProviderType.OPENAI_COMPAT,
            baseUrl = "http://localhost:8080/v1",
            model = "gpt-5",
        )
        val gpt5Body = compat.buildRequestBody(gpt5Cfg, "sys", listOf(ChatMessage(role = Role.USER, text = "hi")), emptyList(), RequestOptions())
        assertNotNull(gpt5Body["max_completion_tokens"])
        assertNull(gpt5Body["max_tokens"])
    }

    @Test
    fun openAiCompat_streamChat_parsesThinkingTextParallelToolCallsAndSingleDeduplicatedUsage() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val sse = buildString {
                append("""data: {"choices":[{"delta":{"reasoning_content":"Step 1. "}}],"usage":{"prompt_tokens":10,"completion_tokens":1}}""").append("\n\n")
                append("""data: {"choices":[{"delta":{"content":"Working...","tool_calls":[{"index":0,"id":"c1","function":{"name":"read_file","arguments":"{\"path\":"}}]}}],"usage":{"prompt_tokens":10,"completion_tokens":5}}""").append("\n\n")
                // Parallel call reusing index 0 with a new id and function name must NOT collide with c1!
                append("""data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","function":{"arguments":"\"a.txt\"}"}},{"index":0,"id":"c2","function":{"name":"grep","arguments":"{\"pattern\":\"foo\"}"}}]}}]}""").append("\n\n")
                append("""data: {"choices":[{"delta":{},"finish_reason":"tool_calls"}],"usage":{"prompt_tokens":120,"completion_tokens":40,"prompt_tokens_details":{"cached_tokens":80}}}""").append("\n\n")
                append("data: [DONE]\n\n")
            }
            server.enqueue(MockResponse().setResponseCode(200).addHeader("Content-Type", "text/event-stream").setBody(sse))

            val cfg = ProviderConfig("p1", "MockCompat", ProviderType.OPENAI_COMPAT, server.url("/v1").toString().trimEnd('/'), "deepseek-chat")
            val events = OpenAiCompatProvider(client, json).streamChat(
                cfg, "test-key", "sys", listOf(ChatMessage(role = Role.USER, text = "go")), emptyList(), RequestOptions()
            ).toList()

            val recorded = server.takeRequest()
            assertEquals("/v1/chat/completions", recorded.path)
            assertEquals("Bearer test-key", recorded.getHeader("Authorization"))

            assertEquals("Step 1. ", events.filterIsInstance<StreamEvent.ThinkingDelta>().joinToString("") { it.text })
            assertEquals("Working...", events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })
            val batch = events.filterIsInstance<StreamEvent.ToolCallBatch>().single()
            assertEquals(listOf("c1", "c2"), batch.calls.map { it.id })
            assertEquals(listOf("read_file", "grep"), batch.calls.map { it.name })
            assertEquals("""{"path":"a.txt"}""", batch.calls[0].argumentsJson)
            // Usage emitted once with final totals, never summed across chunks
            val usages = events.filterIsInstance<StreamEvent.Usage>()
            assertEquals(1, usages.size)
            assertEquals(120, usages.single().inputTokens)
            assertEquals(40, usages.single().outputTokens)
            assertEquals(80, usages.single().cachedInputTokens)
            assertEquals("tool_calls", events.filterIsInstance<StreamEvent.Done>().last().finishReason)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAiCompat_streamChat_throwsApiExceptionWithRetryAfterOnHttp429_andHandlesInBandError() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(429)
                    .addHeader("Retry-After", "12")
                    .setBody("""{"error":{"message":"Rate limit exceeded","code":"rate_limit_exceeded"}}""")
            )
            val cfg = ProviderConfig("p1", "MockCompat", ProviderType.OPENAI_COMPAT, server.url("/v1").toString().trimEnd('/'), "llama3")
            var caught: ApiException? = null
            try {
                OpenAiCompatProvider(client, json).streamChat(
                    cfg, "k", "sys", listOf(ChatMessage(role = Role.USER, text = "hi")), emptyList(), RequestOptions()
                ).toList()
            } catch (e: ApiException) {
                caught = e
            }
            assertNotNull(caught)
            assertEquals(429, caught!!.code)
            assertEquals(12L, caught.retryAfterSeconds)

            // In-band SSE error must stop before trailing content deltas
            val inBandSse = buildString {
                append("""data: {"error":{"message":"Quota exceeded","code":"insufficient_quota"}}""").append("\n\n")
                append("""data: {"choices":[{"delta":{"content":"should not emit"}}]}""").append("\n\n")
            }
            server.enqueue(MockResponse().setResponseCode(200).addHeader("Content-Type", "text/event-stream").setBody(inBandSse))
            val events = OpenAiCompatProvider(client, json).streamChat(
                cfg, "k", "sys", listOf(ChatMessage(role = Role.USER, text = "hi")), emptyList(), RequestOptions()
            ).toList()
            val failures = events.filterIsInstance<StreamEvent.Failure>()
            assertEquals(1, failures.size)
            assertEquals("insufficient_quota", failures.single().errorCode)
            assertTrue(events.filterIsInstance<StreamEvent.TextDelta>().isEmpty())
        } finally {
            server.shutdown()
        }
    }

    // ---- OpenAiResponsesProvider ----

    @Test
    fun openAiResponses_streamChat_and_buildRequestBody_emitTextFunctionCallAndUsage() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val sse = buildString {
                append("""data: {"type":"response.output_text.delta","delta":"Answer "}""").append("\n\n")
                append("""data: {"type":"response.output_item.added","item":{"type":"function_call","id":"item_1","call_id":"call_r1","name":"list_dir"}}""").append("\n\n")
                append("""data: {"type":"response.function_call_arguments.delta","item_id":"item_1","delta":"{\"path\":\".\"}"}""").append("\n\n")
                append("""data: {"type":"response.output_item.done","item":{"type":"function_call","id":"item_1","call_id":"call_r1","name":"list_dir","arguments":"{\"path\":\".\"}"}}""").append("\n\n")
                append("""data: {"type":"response.completed","response":{"status":"completed","usage":{"input_tokens":50,"output_tokens":15,"input_tokens_details":{"cached_tokens":20}}}}""").append("\n\n")
            }
            server.enqueue(MockResponse().setResponseCode(200).addHeader("Content-Type", "text/event-stream").setBody(sse))

            val cfg = ProviderConfig("resp", "Responses", ProviderType.OPENAI_RESPONSES, server.url("/v1").toString().trimEnd('/'), "gpt-5")
            val provider = OpenAiResponsesProvider(client, json)
            val body = provider.buildRequestBody(cfg, "Inst", listOf(ChatMessage(role = Role.USER, text = "Hi")), sampleTools(), RequestOptions(thinking = ThinkingLevel.MEDIUM))
            assertEquals(false, body["store"]!!.jsonPrimitive.content.toBooleanStrict())
            assertEquals("Inst", body["instructions"]!!.jsonPrimitive.content)

            val events = provider.streamChat(cfg, "rk", "Inst", listOf(ChatMessage(role = Role.USER, text = "Hi")), sampleTools(), RequestOptions()).toList()
            assertEquals("/v1/responses", server.takeRequest().path)
            assertEquals("Answer ", events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })
            val toolReady = events.filterIsInstance<StreamEvent.ToolCallReady>().single()
            assertEquals("call_r1", toolReady.call.id)
            assertEquals("list_dir", toolReady.call.name)
            val usage = events.filterIsInstance<StreamEvent.Usage>().single()
            assertEquals(50, usage.inputTokens)
            assertEquals(15, usage.outputTokens)
            assertEquals(20, usage.cachedInputTokens)
        } finally {
            server.shutdown()
        }
    }

    // ---- AnthropicProvider ----

    @Test
    fun anthropic_buildRequestBody_and_streamChat_emitThinkingToolUseAndNormalizedUsage() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val sse = buildString {
                append("""data: {"type":"message_start","message":{"usage":{"input_tokens":10,"cache_read_input_tokens":30,"cache_creation_input_tokens":5}}}""").append("\n\n")
                append("""data: {"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}""").append("\n\n")
                append("""data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"Plan it"}}""").append("\n\n")
                append("""data: {"type":"content_block_stop","index":0}""").append("\n\n")
                append("""data: {"type":"content_block_start","index":1,"content_block":{"type":"tool_use","id":"toolu_1","name":"read_file"}}""").append("\n\n")
                append("""data: {"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{\"path\":\"b.kt\"}"}}""").append("\n\n")
                append("""data: {"type":"content_block_stop","index":1}""").append("\n\n")
                append("""data: {"type":"message_delta","delta":{"stop_reason":"tool_use"},"usage":{"output_tokens":22}}""").append("\n\n")
                append("""data: {"type":"message_stop"}""").append("\n\n")
            }
            server.enqueue(MockResponse().setResponseCode(200).addHeader("Content-Type", "text/event-stream").setBody(sse))

            val cfg = ProviderConfig("anth", "Anthropic", ProviderType.ANTHROPIC, server.url("").toString().trimEnd('/'), "claude-sonnet-4-5")
            val provider = AnthropicProvider(client, json)
            val body = provider.buildRequestBody(cfg, "Sys", listOf(ChatMessage(role = Role.USER, text = "Hello")), sampleTools(), RequestOptions(cacheKey = "sess-1"))
            assertEquals("ephemeral", body["system"]!!.jsonArray[0].jsonObject["cache_control"]!!.jsonObject["type"]!!.jsonPrimitive.content)
            assertEquals("ephemeral", body["tools"]!!.jsonArray[0].jsonObject["cache_control"]!!.jsonObject["type"]!!.jsonPrimitive.content)

            val events = provider.streamChat(cfg, "ant-key", "Sys", listOf(ChatMessage(role = Role.USER, text = "Hello")), sampleTools(), RequestOptions()).toList()
            val req = server.takeRequest()
            assertEquals("/v1/messages", req.path)
            assertEquals("ant-key", req.getHeader("x-api-key"))

            assertEquals("Plan it", events.filterIsInstance<StreamEvent.ThinkingDelta>().single().text)
            val toolReady = events.filterIsInstance<StreamEvent.ToolCallReady>().single()
            assertEquals("toolu_1", toolReady.call.id)
            assertEquals("""{"path":"b.kt"}""", toolReady.call.argumentsJson)
            val usage = events.filterIsInstance<StreamEvent.Usage>().single()
            // Total inputTokens = input(10) + cacheRead(30) + cacheWrite(5) = 45
            assertEquals(45, usage.inputTokens)
            assertEquals(22, usage.outputTokens)
            assertEquals(30, usage.cachedInputTokens)
            assertEquals(5, usage.cacheWriteTokens)
            assertEquals("tool_use", events.filterIsInstance<StreamEvent.Done>().single().finishReason)
        } finally {
            server.shutdown()
        }
    }

    // ---- GeminiProvider ----

    @Test
    fun gemini_buildRequestBody_and_streamChat_parseThoughtTextFunctionCallAndCumulativeUsage() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val sse = buildString {
                append("""data: {"candidates":[{"content":{"parts":[{"text":"Thinking...","thought":true}]}}],"usageMetadata":{"promptTokenCount":100,"candidatesTokenCount":5,"thoughtsTokenCount":12}}""").append("\n\n")
                append("""data: {"candidates":[{"content":{"parts":[{"text":"Done!"},{"functionCall":{"name":"read_file","args":{"path":"README.md"}}}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":100,"candidatesTokenCount":18,"thoughtsTokenCount":12,"cachedContentTokenCount":40}}""").append("\n\n")
            }
            server.enqueue(MockResponse().setResponseCode(200).addHeader("Content-Type", "text/event-stream").setBody(sse))

            val cfg = ProviderConfig("gem", "Gemini", ProviderType.GEMINI, server.url("/v1beta").toString().trimEnd('/'), "gemini-2.5-flash")
            val provider = GeminiProvider(client, json)
            val body = provider.buildRequestBody(cfg, "Sys", listOf(ChatMessage(role = Role.USER, text = "Check")), sampleTools(), RequestOptions())
            val funcDecl = body["tools"]!!.jsonArray[0].jsonObject["functionDeclarations"]!!.jsonArray[0].jsonObject
            assertNotNull(funcDecl["parametersJsonSchema"])

            val events = provider.streamChat(cfg, "gem-key", "Sys", listOf(ChatMessage(role = Role.USER, text = "Check")), sampleTools(), RequestOptions()).toList().flatMap {
                if (it is StreamEvent.Batch) it.events else listOf(it)
            }
            val req = server.takeRequest()
            assertEquals("/v1beta/models/gemini-2.5-flash:streamGenerateContent?alt=sse", req.path)
            assertEquals("gem-key", req.getHeader("x-goog-api-key"))

            assertEquals("Thinking...", events.filterIsInstance<StreamEvent.ThinkingDelta>().single().text)
            assertEquals("Done!", events.filterIsInstance<StreamEvent.TextDelta>().single().text)
            val call = events.filterIsInstance<StreamEvent.ToolCallReady>().single().call
            assertEquals("read_file", call.name)
            val usage = events.filterIsInstance<StreamEvent.Usage>().single()
            assertEquals(100, usage.inputTokens)
            // Gemini outputTokens = candidates(18) + thoughts(12)
            assertEquals(30, usage.outputTokens)
            assertEquals(40, usage.cachedInputTokens)
            assertEquals(12, usage.reasoningTokens)
            assertEquals("STOP", events.filterIsInstance<StreamEvent.Done>().single().finishReason)
        } finally {
            server.shutdown()
        }
    }

    // ---- ProviderRetryAfter, effectiveApiKey, RotatingKeyProvider, FallbackPolicy & FallbackProvider ----

    @Test
    fun retryAfter_and_effectiveApiKey_coverHeaderBodyAndLocalHosts() {
        assertEquals(15L, retryAfterHeaderSeconds("15"))
        assertEquals(2L, providerRetryAfterSeconds(Json.parseToJsonElement("""{"error":{"details":{"retry_after_seconds":"1.2"}}}""")))
        assertNull(providerRetryAfterSeconds(JsonPrimitive("bad")))

        val localCfg = ProviderConfig("loc", "Ollama", ProviderType.OPENAI_COMPAT, "http://127.0.0.1:11434/v1", "qwen3")
        assertEquals(OpenAiCompatProvider.LOCAL_KEY, localCfg.effectiveApiKey(null))
        assertEquals("typed-key", localCfg.effectiveApiKey("typed-key"))
        val remoteCfg = ProviderConfig("rem", "OpenAI", ProviderType.OPENAI_COMPAT, "https://api.openai.com/v1", "gpt-4o")
        assertEquals("", remoteCfg.effectiveApiKey(""))
    }

    @Test
    fun rotatingKeyProvider_rotatesOn429_stopsAfterPartialOutput_andRedactsKeys() = runTest {
        val pool = ProviderKeyPool(
            keys = listOf(
                ProviderApiKey(id = "k1", label = "Primary", value = "secret-key-one"),
                ProviderApiKey(id = "k2", label = "Backup", value = "secret-key-two"),
            ),
            rotate = true,
        )
        val seenKeys = mutableListOf<String>()
        val delegate = object : LlmProvider {
            override fun streamChat(config: ProviderConfig, apiKey: String, systemPrompt: String, messages: List<ChatMessage>, tools: List<ToolSchema>, options: RequestOptions): Flow<StreamEvent> = flow {
                seenKeys += apiKey
                if (apiKey == "secret-key-one") {
                    emit(StreamEvent.Failure("rejected $apiKey", code = 429))
                } else {
                    emit(StreamEvent.TextDelta("ok"))
                    emit(StreamEvent.Done("stop"))
                }
            }
        }
        val cfg = ProviderConfig("p", "Test", ProviderType.OPENAI_COMPAT, "https://api.example.com/v1", "m")
        val events = RotatingKeyProvider(delegate, { pool }).streamChat(
            cfg, "", "sys", listOf(ChatMessage(role = Role.USER, text = "hi")), emptyList(), RequestOptions()
        ).toList()
        assertEquals(listOf("secret-key-one", "secret-key-two"), seenKeys)
        assertTrue(events.any { it is StreamEvent.Retrying })
        assertEquals("ok", events.filterIsInstance<StreamEvent.TextDelta>().single().text)

        // When output already started before failure, must NOT rotate and MUST redact secret
        val partialDelegate = object : LlmProvider {
            override fun streamChat(config: ProviderConfig, apiKey: String, systemPrompt: String, messages: List<ChatMessage>, tools: List<ToolSchema>, options: RequestOptions): Flow<StreamEvent> = flow {
                emit(StreamEvent.TextDelta("partial "))
                emit(StreamEvent.Failure("bad $apiKey", code = 429))
            }
        }
        val partialEvents = RotatingKeyProvider(partialDelegate, { pool }).streamChat(
            cfg, "", "sys", listOf(ChatMessage(role = Role.USER, text = "hi")), emptyList(), RequestOptions()
        ).toList()
        val failure = partialEvents.filterIsInstance<StreamEvent.Failure>().single()
        assertFalse(failure.message.contains("secret-key"))
        assertTrue(failure.message.contains("[redacted]"))
    }

    @Test
    fun fallbackProvider_and_policy_switchOnQuotaAndRespectConsentRevocation() = runTest {
        val primary = ProviderConfig("p1", "Primary", ProviderType.OPENAI_COMPAT, "https://primary.example/v1", "m1")
        val backup = ProviderConfig("p2", "Backup", ProviderType.OPENAI_COMPAT, "https://backup.example/v1", "m2")
        val policy = FallbackPolicy(enabled = true, targets = listOf(FallbackTarget("p2", "m2")), retries = 1)
        assertEquals(policy, FallbackPolicy.decode(FallbackPolicy.encode(policy)))

        var activePolicy: FallbackPolicy? = policy
        val attempts = mutableListOf<String>()
        val fakeFactory: (ProviderConfig) -> LlmProvider = { cfg ->
            object : LlmProvider {
                override fun streamChat(config: ProviderConfig, apiKey: String, systemPrompt: String, messages: List<ChatMessage>, tools: List<ToolSchema>, options: RequestOptions): Flow<StreamEvent> = flow {
                    attempts += config.id
                    if (config.id == "p1") {
                        emit(StreamEvent.Failure("Quota exceeded", code = 429, errorCode = "insufficient_quota"))
                    } else {
                        emit(StreamEvent.TextDelta("served by backup"))
                        emit(StreamEvent.Done("stop"))
                    }
                }
            }
        }
        val fallback = FallbackProvider(
            factory = fakeFactory,
            resolve = { target -> if (target.providerId == "p2") backup else null },
            keyFor = { "key-${it.id}" },
            sleep = {},
        )

        val events = withContext(FallbackRun(primary) { activePolicy }) {
            fallback.streamChat(primary, "key-p1", "sys", listOf(ChatMessage(role = Role.USER, text = "hi")), emptyList(), RequestOptions()).toList()
        }
        assertEquals(listOf("p1", "p2"), attempts)
        assertTrue(events.any { it is StreamEvent.ProviderChanged && it.config.id == "p2" })
        assertEquals("served by backup", events.filterIsInstance<StreamEvent.TextDelta>().single().text)

        // Revoking consent mid-flight prevents fallback hop
        attempts.clear()
        val revokedFallback = FallbackProvider(
            factory = { cfg ->
                object : LlmProvider {
                    override fun streamChat(config: ProviderConfig, apiKey: String, systemPrompt: String, messages: List<ChatMessage>, tools: List<ToolSchema>, options: RequestOptions): Flow<StreamEvent> = flow {
                        activePolicy = null
                        emit(StreamEvent.Failure("Quota exceeded", code = 429, errorCode = "insufficient_quota"))
                    }
                }
            },
            resolve = { backup },
            keyFor = { "key-${it.id}" },
            sleep = {},
        )
        val blockedEvents = withContext(FallbackRun(primary) { activePolicy }) {
            revokedFallback.streamChat(primary, "key-p1", "sys", listOf(ChatMessage(role = Role.USER, text = "hi")), emptyList(), RequestOptions()).toList()
        }
        assertTrue(blockedEvents.any { it is StreamEvent.Failure && it.retryable == false })
        assertFalse(blockedEvents.any { it is StreamEvent.ProviderChanged })
    }
}
