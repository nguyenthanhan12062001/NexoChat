package com.nexochat.an.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nexochat.an.core.ChatMessage
import com.nexochat.an.core.Role
import com.nexochat.an.data.db.AppDatabase
import com.nexochat.an.data.db.MemoryEntity
import com.nexochat.an.data.db.MemoryFolderEntity
import com.nexochat.an.data.db.MessageEntity
import com.nexochat.an.data.db.SavedAnswerEntity
import com.nexochat.an.data.db.SessionEntity
import com.nexochat.an.data.db.UsageEventEntity
import com.nexochat.an.data.storage.CleanupKind
import com.nexochat.an.data.storage.CleanupPlanner
import com.nexochat.an.data.storage.KeepReason
import com.nexochat.an.data.storage.PackageBlock
import com.nexochat.an.data.storage.PackageProtection
import com.nexochat.an.data.storage.StorageGuard
import com.nexochat.an.data.storage.StorageItem
import com.nexochat.an.data.storage.StorageLayout
import com.nexochat.an.data.storage.StorageLinuxLayout
import com.nexochat.an.data.storage.StorageRole
import com.nexochat.an.data.storage.StorageScanner
import com.nexochat.an.llm.ProviderConfig
import com.nexochat.an.llm.ProviderType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PersistenceBackupAndStorageIntegrationTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempDir = File(context.cacheDir, "storage-test-${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        db.close()
        tempDir.deleteRecursively()
    }

    // ---- Room Database, DAO, FTS4, Usage, Memories, SessionRepository ----

    @Test
    fun roomDatabase_and_sessionRepository_persistMessagesFtsUsageAndMemories() = runTest {
        val dao = db.dao()
        dao.insertSession(SessionEntity("s1", "Alpha Session", 100L, 100L, projectId = "proj-1"))
        dao.insertMessage(
            MessageEntity(
                id = "m1",
                sessionId = "s1",
                role = "USER",
                text = "Explain Jetpack Compose recomposition",
                toolCallsJson = "[]",
                toolCallId = null,
                toolName = null,
                isError = false,
                createdAt = 101L,
            )
        )
        dao.insertMessage(
            MessageEntity(
                id = "m2",
                sessionId = "s1",
                role = "ASSISTANT",
                text = "Compose skips unchanged scopes cleanly.",
                toolCallsJson = "[]",
                toolCallId = null,
                toolName = null,
                isError = false,
                createdAt = 102L,
            )
        )

        val repo = SessionRepository(db)
        val flowMsgs = repo.messagesFlow("s1").first()
        assertEquals(2, flowMsgs.size)
        assertEquals(Role.USER, flowMsgs[0].role)
        assertEquals("Explain Jetpack Compose recomposition", flowMsgs[0].text)

        // FTS4 search matches indexed text globally and per-session
        val ftsHits = dao.searchFts("recomposition", 10)
        assertEquals(1, ftsHits.size)
        assertEquals("m1", ftsHits.single().id)
        val scopedHits = dao.searchFtsInSession("Compose", "s1", 10)
        assertEquals(2, scopedHits.size)

        // Saved answers bookmarking & pruning
        dao.saveAnswer(SavedAnswerEntity("m2", "s1", "Compose skips unchanged scopes cleanly.", 102L, 103L))
        assertNotNull(dao.savedAnswer("m2"))
        assertEquals(1, dao.savedAnswers().first().size)

        // Usage attribution per model
        dao.insertUsageEvents(
            listOf(
                UsageEventEntity(sessionId = "s1", providerName = "Mock", model = "m-fast", inputTokens = 100, outputTokens = 20, cachedTokens = 40, createdAt = 200L),
                UsageEventEntity(sessionId = "s1", providerName = "Mock", model = "m-fast", inputTokens = 50, outputTokens = 10, cachedTokens = 10, createdAt = 210L),
            )
        )
        val modelUsage = dao.usageByModelSince(150L).first()
        assertEquals(1, modelUsage.size)
        assertEquals(150L, modelUsage.single().inputTokens)
        assertEquals(30L, modelUsage.single().outputTokens)
        assertEquals(50L, modelUsage.single().cachedTokens)

        // Memories + folders
        dao.insertMemoryFolder(MemoryFolderEntity("architecture", createdAt = 50L))
        dao.upsertMemory(
            MemoryEntity(
                id = "mem-1",
                text = "Always run Room tests on JVM with Robolectric.",
                scope = "GLOBAL",
                pinned = true,
                enabled = true,
                createdAt = 10L,
                updatedAt = 10L,
            )
        )
        dao.upsertMemory(
            MemoryEntity(
                id = "mem-2",
                text = "Project specific rule",
                scope = "PROJECT",
                projectId = "proj-2",
                pinned = false,
                enabled = true,
                createdAt = 11L,
                updatedAt = 11L,
            )
        )
        val activeForProj1 = dao.activeMemories("proj-1")
        assertEquals(listOf("mem-1"), activeForProj1.map { it.id })

        // Field safety clamp
        val huge = "x".repeat(300_000)
        val clamped = clampForStorage(huge)
        assertTrue(clamped.length < huge.length)
        assertTrue(clamped.endsWith("[truncated for storage safety]"))
    }

    // ---- BackupEncryption ----

    @Test
    fun backupEncryption_roundTripsAndRejectsBadPasswordOrCorruptedPayload() {
        val secret = """{"token":"very-secret-1234"}""".toByteArray(Charsets.UTF_8)
        val cipher = BackupEncryption.encrypt(secret, "strongpass".toCharArray())
        assertFalse(cipher.toString(Charsets.UTF_8).contains("very-secret-1234"))

        val decrypted = BackupEncryption.decrypt(cipher, "strongpass".toCharArray())
        assertArrayEquals(secret, decrypted)

        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt(cipher, "wrongpass".toCharArray())
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.encrypt(secret, "123".toCharArray())
        }
        val tampered = cipher.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 0xFF).toByte() }
        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt(tampered, "strongpass".toCharArray())
        }
    }

    // ---- ChatBackupArchive & ChatBackupMerge ----

    @Test
    fun chatBackupArchive_writesReadsStreamsAndBlocksUnsafeNames() = runTest {
        assertTrue(ChatBackupArchive.safeName("img_01.png"))
        assertFalse(ChatBackupArchive.safeName("../escape.png"))
        assertFalse(ChatBackupArchive.safeName(".hidden.png"))
        assertFalse(ChatBackupArchive.safeName("dir/file.png"))

        val bytes = ByteArrayOutputStream().use { out ->
            ChatBackupArchive.Writer(out).use { writer ->
                writer.manifest(
                    BackupManifest(
                        exportedAt = 1234L,
                        chats = listOf(BackupChatInfo("s1", "Chat 1", 10L, 20L, 1)),
                        memories = 1,
                    )
                )
                writer.chat(
                    BackupSession(
                        id = "s1",
                        title = "Chat 1",
                        createdAt = 10L,
                        updatedAt = 20L,
                        messages = listOf(BackupMessage("m1", "USER", "Hello", createdAt = 10L)),
                    )
                )
                writer.memories(listOf(BackupMemory("mem1", "Remember X", createdAt = 1L, updatedAt = 1L)))
                writer.snippets(listOf(BackupSnippet("sn1", "Greet", "Hi there")))
                writer.image("img1.png", original = false, input = ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)))
            }
            out.toByteArray()
        }

        assertTrue(ChatBackupArchive.isArchive(bytes))
        val preview = ChatBackupArchive.readManifest(ByteArrayInputStream(bytes))
        assertEquals(1, preview.chats.size)
        assertEquals("Chat 1", preview.chats.single().title)

        val readChats = mutableListOf<BackupSession>()
        val readImages = mutableListOf<Pair<String, Int>>()
        ChatBackupArchive.read(
            ByteArrayInputStream(bytes),
            object : ChatBackupArchive.Visitor {
                override suspend fun chat(session: BackupSession) { readChats += session }
                override suspend fun image(name: String, original: Boolean, input: java.io.InputStream) {
                    readImages += name to input.readBytes().size
                }
            },
        )
        assertEquals(1, readChats.size)
        assertEquals("Hello", readChats.single().messages.single().text)
        assertEquals(listOf("img1.png" to 4), readImages)

        val mergePlan = ChatBackupMerge.plan(setOf("s1"), readChats + readChats.single().copy(id = "s2"))
        assertEquals(1, mergePlan.skipped)
        assertEquals(listOf("s2"), mergePlan.toImport.map { it.id })
    }

    // ---- SettingsBackupPolicy & SettingsBackupValidation ----

    @Test
    fun settingsBackupPolicy_and_validation_stripLocalModelsAndCatchInvalidPayloads() {
        val remoteProvider = ProviderConfig("p-remote", "OpenAI", ProviderType.OPENAI_COMPAT, "https://api.openai.com/v1", "gpt-4o")
        val localProvider = ProviderConfig("p-local", "Local", ProviderType.OPENAI_COMPAT, "local://gguf", "qwen")
        assertTrue(SettingsBackupPolicy.canExport(remoteProvider))
        assertFalse(SettingsBackupPolicy.canExport(localProvider))

        val fileWithLocal = SettingsBackupFile(
            settings = AppSettings(
                activeProviderId = "p-local",
                activeModel = "qwen",
                providerOrder = listOf("p-local", "p-remote"),
                localModelExperimental = true,
            ),
            providers = listOf(BackupProvider(localProvider), BackupProvider(remoteProvider)),
        )
        val cleaned = SettingsBackupPolicy.withoutLocalModels(fileWithLocal)
        assertEquals(listOf("p-remote"), cleaned.providers.map { it.config.id })
        assertEquals(null, cleaned.settings.activeProviderId)
        assertFalse(cleaned.settings.localModelExperimental)
        SettingsBackupValidation.validate(cleaned)

        // Invalid provider URL with userInfo is rejected cleanly
        val badUrlBackup = cleaned.copy(
            providers = listOf(
                BackupProvider(
                    ProviderConfig("bad", "Bad", ProviderType.OPENAI_COMPAT, "https://user:pass@evil.example/v1", "m")
                )
            )
        )
        val err = assertThrows(SettingsBackupValidationException::class.java) {
            SettingsBackupValidation.validate(badUrlBackup)
        }
        assertEquals(SettingsBackupProblem.PROVIDER_URL, err.problem)

        val errMsg = settingsBackupExportError(err)
        assertTrue(errMsg.startsWith("Export failed."))
        assertFalse(errMsg.contains("pass@"))
    }

    // ---- StorageScanner, CleanupPlanner & StorageGuard ----

    @Test
    fun storageScanner_cleanupPlanner_and_storageGuard_enforceProtectedRoots() = runTest {
        val dataDir = File(tempDir, "data").apply { mkdirs() }
        val filesDir = File(dataDir, "files").apply { mkdirs() }
        val cacheDir = File(dataDir, "cache").apply { mkdirs() }
        val noBackupDir = File(dataDir, "no_backup").apply { mkdirs() }
        val linuxPrefix = File(filesDir, "linux").apply { mkdirs() }
        val sharedCache = File(filesDir, "package-cache").apply { mkdirs() }
        val toolRecords = File(filesDir, "shared-tools").apply { mkdirs() }
        val npmCache = File(linuxPrefix, "root/.npm").apply { mkdirs() }
        File(npmCache, "tarball.tgz").writeBytes(ByteArray(1024))
        File(filesDir, "9router/db.json").apply { parentFile!!.mkdirs(); writeText("{}") }

        val layout = StorageLayout(
            dataDir = dataDir,
            filesDir = filesDir,
            cacheDir = cacheDir,
            noBackupDir = noBackupDir,
            linux = StorageLinuxLayout(linuxPrefix, sharedCache, toolRecords),
            models = emptyMap(),
        )
        assertTrue(layout.models.isEmpty())

        val report = StorageScanner(layout).scan()
        assertTrue(report.items.any { it.role == StorageRole.ROUTER })
        assertTrue(report.items.any { it.role == StorageRole.CACHE_NPM && (it.bytes ?: 0) >= 1024 })

        val plan = CleanupPlanner.plan(
            report,
            mapOf(
                "busybox" to PackageProtection(PackageBlock.CORE),
                "cowsay" to null,
            ),
        )
        // Kept items always include SECRETS and ROUTER, never offered for deletion
        assertTrue(plan.kept.any { it.reason == KeepReason.SECRETS })
        assertTrue(plan.kept.any { it.reason == KeepReason.ROUTER })
        val defaults = plan.defaultSelection()
        assertTrue(defaults.all { id -> plan.entries.first { it.id == id }.kind in setOf(CleanupKind.CACHE, CleanupKind.DOWNLOADS) })

        val linuxTmpException = File(linuxPrefix, "tmp")
        val guard = StorageGuard(
            protectedRoots = listOf(linuxPrefix, filesDir),
            exceptions = listOf(npmCache, linuxTmpException),
        )
        assertFalse(guard.allows(linuxPrefix))
        assertFalse(guard.allows(File(linuxPrefix, "bin/bash")))
        assertFalse(guard.allows(dataDir)) // ancestor of protected root blocked
        assertTrue(guard.allows(npmCache))
        assertTrue(guard.allows(File(npmCache, "tarball.tgz")))
    }
}
