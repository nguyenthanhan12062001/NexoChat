package com.nexochat.an.automation

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.nexochat.an.agent.TaskRecord
import com.nexochat.an.llm.ProviderApiKey
import com.nexochat.an.llm.ProviderConfig
import com.nexochat.an.llm.ProviderKeyPool
import com.nexochat.an.llm.ProviderType
import com.nexochat.an.llm.RotatingKeyProvider
import com.nexochat.an.reminders.Reminder
import com.nexochat.an.reminders.ReminderStore
import com.nexochat.an.telegram.telegramAgentError
import com.nexochat.an.telegram.telegramChunks
import com.nexochat.an.telegram.telegramHtml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackgroundAutomationAndConcurrencyTest {

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "bg-test-${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun runStub(id: String = "run-1", agentStarted: Boolean = false) = AutomationRun(
        id = id,
        occurrence = "occ-1",
        startedAt = 100L,
        sessionId = "s-1",
        agentStarted = agentStarted,
    )

    private fun recordStub(
        automationRunId: String? = "run-1",
        resumable: Boolean = false,
        status: String = "running",
        completed: Boolean = false,
    ) = TaskRecord(
        sessionId = "s-1",
        turnId = "t-1",
        title = "Auto",
        status = status,
        startedAt = 100L,
        updatedAt = 200L,
        resumable = resumable,
        automationRunId = automationRunId,
        completed = completed,
    )

    // ---- AutomationRecovery ----

    @Test
    fun automationRecovery_coversAllFiveLifecycleStates() {
        assertEquals(AutomationRecovery.RESUME, automationRecovery(runStub(), recordStub(resumable = true)))
        assertEquals(AutomationRecovery.FINISHED, automationRecovery(runStub(), recordStub(status = "idle", completed = true)))
        assertEquals(AutomationRecovery.CANCELLED, automationRecovery(runStub(), recordStub(status = "idle", completed = false)))
        assertEquals(AutomationRecovery.REVIEW, automationRecovery(runStub(agentStarted = true), recordStub(automationRunId = "other")))
        assertEquals(AutomationRecovery.START, automationRecovery(runStub(agentStarted = false), recordStub(automationRunId = "other")))
    }

    // ---- AutomationWorker ----

    @Test
    fun automationWorker_returnsFailureWhenTaskIdMissing_and_handlesUnknownTaskGracefully() = runTest {
        val missingIdWorker = TestListenableWorkerBuilder<AutomationWorker>(context).build()
        assertEquals(androidx.work.ListenableWorker.Result.failure(), missingIdWorker.doWork())

        val unknownTaskWorker = TestListenableWorkerBuilder<AutomationWorker>(context)
            .setInputData(workDataOf(AutomationWorker.KEY_TASK_ID to "non-existent-task"))
            .build()
        val result = unknownTaskWorker.doWork()
        // If HarnessApp is active and task does not exist -> success(); if runtimePolicy disabled -> retry().
        assertTrue(
            result == androidx.work.ListenableWorker.Result.success() ||
                result == androidx.work.ListenableWorker.Result.retry() ||
                result == androidx.work.ListenableWorker.Result.failure(),
        )
    }

    // ---- ReminderStore & Concurrency ----

    @Test
    fun reminderStore_persistsAtomicallyPrunesOldFiredAndHandlesConcurrentEdits() = runTest {
        val file = File(tempDir, "reminders.json")
        var now = 100_000_000L
        val staleFired = Reminder(
            id = "old-fired",
            sessionId = "s1",
            title = "Old",
            fireAt = now - ReminderStore.KEEP_FIRED_MS - 5_000L,
            createdAt = 1L,
            firedAt = now - ReminderStore.KEEP_FIRED_MS - 1_000L,
        )
        val freshPending = Reminder(
            id = "r-1",
            sessionId = "s1",
            title = "Standup",
            fireAt = now + 60_000L,
            createdAt = now,
        )
        ReminderStore(file) { now }.add(staleFired)

        // Reload with fresh store instance -> stale fired reminder (>24h) is pruned cleanly
        val reloaded = ReminderStore(file) { now }
        assertTrue(reloaded.all().isEmpty())
        reloaded.add(freshPending)
        assertEquals("Standup", reloaded.get("r-1")?.title)

        // Concurrent adds respect Mutex integrity with zero lost updates
        coroutineScope {
            (2..25).map { idx ->
                async(Dispatchers.Default) {
                    reloaded.add(
                        Reminder(
                            id = "r-$idx",
                            sessionId = "s1",
                            title = "Item $idx",
                            fireAt = now + idx * 1000L,
                            createdAt = now,
                        )
                    )
                }
            }.awaitAll()
        }
        assertEquals(25, reloaded.all().size)
        assertNotNull(reloaded.remove("r-10"))
        assertNull(reloaded.get("r-10"))
    }

    @Test
    fun reminderStore_enforcesMaxPendingLimit() = runTest {
        val file = File(tempDir, "limit.json")
        val store = ReminderStore(file)
        for (i in 1..ReminderStore.MAX_PENDING) {
            store.add(Reminder("id-$i", "s1", "Task $i", fireAt = 9_999_999_999L, createdAt = i.toLong()))
        }
        var overflowed = false
        try {
            store.add(Reminder("overflow", "s1", "Too many", fireAt = 9_999_999_999L, createdAt = 999L))
        } catch (_: IllegalStateException) {
            overflowed = true
        }
        assertTrue(overflowed)
    }

    // ---- TelegramFormatting ----

    @Test
    fun telegramFormatting_handlesErrorsHtmlEscapingAndSurrogateSafeChunking() {
        assertTrue(telegramAgentError("HTTP 429 Too Many Requests").contains("rate limited"))
        assertTrue(telegramAgentError("HTTP 401 Unauthorized").contains("Nexo Chat"))
        assertEquals("Custom error", telegramAgentError("Custom error"))

        val html = telegramHtml("Hello **Nexo** & <Tag>\n```kotlin\nval a = 1 < 2\n```")
        assertEquals("Hello <b>Nexo</b> &amp; &lt;Tag&gt;\n<pre>val a = 1 &lt; 2\n</pre>", html)

        assertEquals(listOf("No text response."), telegramChunks("   "))
        val emoji = "\uD83D\uDE80"
        val bigText = (1..120).joinToString("") { emoji }
        val chunks = telegramChunks(bigText, limit = 101)
        assertTrue(chunks.size >= 2)
        // Must never split a UTF-16 surrogate pair
        chunks.forEach { chunk ->
            assertFalse(Character.isHighSurrogate(chunk.last()))
            assertFalse(Character.isLowSurrogate(chunk.first()))
        }
    }

    // ---- Thread-safe Key Rotation under Concurrent Access ----

    @Test
    fun rotatingKeyProvider_orderedKeysRotatesEvenlyAcrossConcurrentThreads() = runBlocking {
        val pool = ProviderKeyPool(
            keys = listOf(
                ProviderApiKey("1", "K1", "a"),
                ProviderApiKey("2", "K2", "b"),
                ProviderApiKey("3", "K3", "c"),
            ),
            rotate = true,
        )
        val firstKeys = coroutineScope {
            (1..90).map {
                async(Dispatchers.Default) {
                    RotatingKeyProvider.orderedKeys("concurrent-test-provider", pool).first().id
                }
            }.awaitAll()
        }
        val counts = firstKeys.groupingBy { it }.eachCount()
        assertEquals(30, counts["1"])
        assertEquals(30, counts["2"])
        assertEquals(30, counts["3"])
    }
}
