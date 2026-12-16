package com.nexochat.an.core

import com.nexochat.an.config.ConfigDocument
import com.nexochat.an.config.ConfigValidation
import com.nexochat.an.config.HarnessConfigException
import com.nexochat.an.llm.debug.DebugRedact
import com.nexochat.an.skills.SkillParseException
import com.nexochat.an.skills.SkillParser
import com.nexochat.an.skills.buildSlashSkillMessage
import com.nexochat.an.skills.slashInvokedSkillName
import com.nexochat.an.skills.slashSkillInstruction
import com.nexochat.an.tools.FuzzyEdit
import com.nexochat.an.tools.SecretRedactor
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreAlgorithmsAndConfigTest {

    // ---- Diff & Myers O(ND) ----

    @Test
    fun diff_unified_and_parseUnified_preservePathsHunksAndLineNumbers() = runTest {
        val oldText = "line1\nline2\nline3\nline4\n"
        val newText = "line1\nline2-edited\nline3\nline4\nline5\n"

        val unified = Diff.unified(oldText, newText, "src/Main.kt")
        assertTrue(unified.startsWith("--- a/src/Main.kt\n+++ b/src/Main.kt\n"))
        assertTrue(unified.contains("-line2\n+line2-edited\n"))
        assertTrue(unified.contains("+line5\n"))

        val parsed = Diff.parseUnified(unified)
        assertEquals("src/Main.kt", parsed.oldPath)
        assertEquals("src/Main.kt", parsed.newPath)
        assertEquals(2, parsed.totalAdded)
        assertEquals(1, parsed.totalRemoved)
        assertFalse(parsed.isTruncated)
    }

    @Test
    fun diff_lineCounts_and_exactLineCounts_handleTrailingNewlineAndIdentity() {
        assertEquals(0 to 0, Diff.lineCounts("", ""))
        assertEquals(0 to 0, Diff.exactLineCounts("alpha\nbeta\n", "alpha\nbeta\n"))
        assertEquals(2 to 1, Diff.lineCounts("a\nb\n", "a\nx\ny\n"))
        assertEquals(2 to 1, Diff.exactLineCounts("a\nb\n", "a\nx\ny\n"))
        // Adding from empty yields only additions
        assertEquals(3 to 0, Diff.exactLineCounts("", "one\ntwo\nthree\n"))
        // Deleting all yields only removals
        assertEquals(0 to 2, Diff.exactLineCounts("one\ntwo\n", ""))
    }

    @Test
    fun diff_undoSections_and_undoSection_revertSingleHunkAndGuardStaleFile() {
        val base = "header\r\noldOne\r\nkeep1\r\nkeep2\r\noldTwo\r\nfooter\r\n"
        val edited = "header\r\nnewOne\r\nkeep1\r\nkeep2\r\nnewTwo\r\nfooter\r\n"

        val sections = Diff.undoSections(base, edited)
        assertEquals(2, sections.size)
        assertEquals("oldOne\r\n", sections[0].before)
        assertEquals("newOne\r\n", sections[0].after)

        val revertedFirstOnly = Diff.undoSection(edited, edited, sections[0])
        assertEquals("header\r\noldOne\r\nkeep1\r\nkeep2\r\nnewTwo\r\nfooter\r\n", revertedFirstOnly)

        assertThrows(IllegalArgumentException::class.java) {
            Diff.undoSection(revertedFirstOnly, edited, sections[1])
        }
    }

    // ---- ConfigValidation ----

    private fun validateConfig(raw: String, jsonc: Boolean = false, complete: Boolean = true) {
        val sourceId = if (jsonc) "harness.jsonc" else "harness.json"
        val parsed = ConfigDocument.parse(raw, sourceId, jsonc = jsonc)
        ConfigValidation.validate(parsed, mapOf(sourceId to raw), complete = complete)
    }

    @Test
    fun configValidation_acceptsValidJsonAndJsoncWithAllSections() {
        val jsonc = """
            // Project config comment
            {
              "instructions": ["docs/guide.md"],
              "references": [{ "title": "API", "path": "docs/api.md", "glob": false }],
              "skills": { "paths": [".harness/skills"], "disable": ["unused-*"] },
              "plugins": { "enable": ["core"] },
              "mcp": {
                "local-db": { "type": "stdio", "command": ["npx", "-y", "db-mcp"], "enabled": true },
                "remote-docs": { "type": "http", "url": "https://example.com/mcp" }
              },
              "permissions": { "shell": "ask", "edit": "allow", "delete": "deny" },
              "agents": {
                "reviewer": {
                  "description": "Reviews diffs",
                  "tools": { "read_file": true, "shell": false }
                }
              },
              "default_agent": "reviewer",
              "memory": { "file": ".harness/memory.md", "topics_dir": ".harness/memory", "auto_recall": true, "max_core_lines": 120 }
            }
        """.trimIndent()

        validateConfig(jsonc, jsonc = true, complete = true)
    }

    @Test
    fun configValidation_rejectsUnknownPropertyInvalidMcpCollisionInvalidDefaultAgentAndUnsafeMemoryPath() {
        assertThrows(HarnessConfigException::class.java) {
            validateConfig("""{"unknown_key": 123}""")
        }
        // Normalized MCP collision: foo-bar vs foo_bar
        assertThrows(HarnessConfigException::class.java) {
            validateConfig("""{"mcp":{"foo-bar":{"command":"a"},"foo_bar":{"command":"b"}}}""")
        }
        // Both command and url
        assertThrows(HarnessConfigException::class.java) {
            validateConfig("""{"mcp":{"srv":{"command":"echo","url":"https://example.com"}}}""")
        }
        // Missing referenced default_agent when complete = true
        assertThrows(HarnessConfigException::class.java) {
            validateConfig("""{"default_agent":"ghost","agents":{}}""", complete = true)
        }
        // Memory path traversal or absolute path
        assertThrows(HarnessConfigException::class.java) {
            validateConfig("""{"memory":{"file":"../escape.md"}}""")
        }
        assertThrows(HarnessConfigException::class.java) {
            validateConfig("""{"memory":{"file":"/etc/passwd"}}""")
        }
        // Out of range max_core_lines
        assertThrows(HarnessConfigException::class.java) {
            validateConfig("""{"memory":{"max_core_lines":999}}""")
        }
    }

    // ---- SkillParser ----

    @Test
    fun skillParser_strictParse_supportsBlockScalarsQuotedValuesAndRejectsBadFrontmatter() {
        val raw = """
            ---
            name: android-triage
            description: |
              Multi-line description
              with folded detail
            category: mobile
            ---
            # Instructions
            Run diagnostics carefully.
        """.trimIndent()
        val parsed = SkillParser.parse(raw)
        assertEquals("android-triage", parsed.name)
        assertEquals("mobile", parsed.category)
        assertTrue(parsed.description.contains("Multi-line description"))
        assertTrue(parsed.body.contains("Run diagnostics carefully."))

        assertThrows(SkillParseException::class.java) { SkillParser.parse("No frontmatter") }
        assertThrows(SkillParseException::class.java) {
            SkillParser.parse("---\nname: bad/name\ndescription: x\n---\nBody")
        }
        assertThrows(SkillParseException::class.java) {
            SkillParser.parse("---\nname: empty-body\ndescription: ok\n---\n   ")
        }
    }

    @Test
    fun skillParser_lenientNormalizesThirdPartySkillAndSlashHelpersParse() {
        val raw = "<h1>Review Checklist</h1>\n\nCheck edge cases before shipping.\n"
        val normalized = SkillParser.lenient(raw, "My Custom_Skill")
        assertEquals("my-custom-skill", normalized.name)
        assertEquals("Check edge cases before shipping.", normalized.description)

        val msg = buildSlashSkillMessage("android-triage", "# Steps\nDo step 1", "focus on Gradle")
        assertEquals("android-triage", slashInvokedSkillName(msg))
        assertEquals("focus on Gradle", slashSkillInstruction(msg))
    }

    // ---- FuzzyEdit ----

    @Test
    fun fuzzyEdit_handlesExactLineEndingsIndentationAmbiguousAndNotFound() {
        val crlfText = "fun demo() {\r\n    val a = 1  \r\n    val b = 2\r\n}\r\n"

        // L0 Exact
        val exact = FuzzyEdit.replace("hello world", "world", "Nexo", replaceAll = false)
        assertEquals(FuzzyEdit.Result.Ok("hello Nexo", 1, FuzzyEdit.Level.EXACT), exact)

        // L1 Line endings & trailing spaces tolerance, preserving CRLF in output
        val l1 = FuzzyEdit.replace(crlfText, "    val a = 1\n    val b = 2", "    val a = 10\n    val b = 20", replaceAll = false)
        assertTrue(l1 is FuzzyEdit.Result.Ok && l1.level == FuzzyEdit.Level.LINE_ENDINGS)
        assertEquals("fun demo() {\r\n    val a = 10\r\n    val b = 20\r\n}\r\n", (l1 as FuzzyEdit.Result.Ok).newText)

        // L2 Indentation tolerance rebasing
        val indented = "class A {\n        val x = 1\n        val y = 2\n}\n"
        val l2 = FuzzyEdit.replace(indented, "val x = 1\nval y = 2", "val x = 99\nval y = 2", replaceAll = false)
        assertTrue(l2 is FuzzyEdit.Result.Ok && l2.level == FuzzyEdit.Level.INDENTATION)
        assertTrue((l2 as FuzzyEdit.Result.Ok).newText.contains("        val x = 99"))

        // Ambiguous without replaceAll
        val dup = FuzzyEdit.replace("dup\ndup\n", "dup", "one", replaceAll = false)
        assertEquals(FuzzyEdit.Result.Ambiguous(2), dup)

        // ReplaceAll applies to both
        val all = FuzzyEdit.replace("dup\ndup\n", "dup", "one", replaceAll = true)
        assertEquals(FuzzyEdit.Result.Ok("one\none\n", 2, FuzzyEdit.Level.EXACT), all)

        // NotFound
        assertTrue(FuzzyEdit.replace("abc", "zzz", "123", replaceAll = false) is FuzzyEdit.Result.NotFound)
        assertTrue(FuzzyEdit.lineEquals("  foo  ", "foo", FuzzyEdit.Level.INDENTATION))
        assertFalse(FuzzyEdit.lineEquals("  foo  ", "foo", FuzzyEdit.Level.EXACT))
    }

    // ---- SecretRedactor & DebugRedact ----

    @Test
    fun secretRedactor_scrubsKnownVendorKeysAndCredentialsWithoutBreakingSafeWords() {
        val sample = """
            openai=sk-proj-abc123def456ghi789
            anthropic=sk-ant-api03-xyz9876543210abcdef
            google=AIzaSyDummyKey1234567890abcd
            github=ghp_1234567890abcdef123456
            url=https://alice:supersecret99@git.example.com/repo.git
            auth=Bearer eyJhbGciOiJIUzI1NiJ9.payload123.sig456
            API_TOKEN=my_long_private_token_987654
            PWD=/home/user/workspace
            keyboard=mechanical
        """.trimIndent()

        val scrubbed = SecretRedactor.redact(sample)
        assertFalse(scrubbed.contains("sk-proj-"))
        assertFalse(scrubbed.contains("sk-ant-"))
        assertFalse(scrubbed.contains("AIzaSyDummy"))
        assertFalse(scrubbed.contains("ghp_123456"))
        assertFalse(scrubbed.contains("supersecret99"))
        assertFalse(scrubbed.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(scrubbed.contains("my_long_private_token_987654"))
        assertTrue(scrubbed.contains("https://[redacted]@git.example.com/repo.git"))
        assertTrue(scrubbed.contains("PWD=/home/user/workspace"))
        assertTrue(scrubbed.contains("keyboard=mechanical"))
    }

    @Test
    fun debugRedact_masksHeadersBodySecretsDevicePathsAndQueryTokens() {
        val headers = listOf(
            "Authorization" to "Bearer sk-1234567890abcdef",
            "x-api-key" to "custom_arbitrary_secret_value",
            "Content-Type" to "application/json",
        )
        val redactedHeaders = DebugRedact.headers(headers).toMap()
        assertNotNull(redactedHeaders["Authorization"])
        assertFalse(redactedHeaders["Authorization"]!!.contains("567890abcdef"))
        assertFalse(redactedHeaders["x-api-key"]!!.contains("arbitrary_secret_value"))
        assertEquals("application/json", redactedHeaders["Content-Type"])

        val secrets = DebugRedact.secretsOf(headers)
        val body = """
            Echo custom_arbitrary_secret_value
            from /storage/emulated/0/Documents/project/secret.txt
            and /data/user/0/com.nexochat.an/files/key
        """.trimIndent()
        val redactedBody = DebugRedact.body(body, secrets)
        assertFalse(redactedBody.contains("custom_arbitrary_secret_value"))
        assertFalse(redactedBody.contains("/storage/emulated/0"))
        assertFalse(redactedBody.contains("/data/user/0"))
        assertTrue(redactedBody.contains("<storage path>"))
        assertTrue(redactedBody.contains("<app data path>"))

        val cleanedUrl = DebugRedact.url("https://api.example.com/v1/stream?alt=sse&api_key=my_secret_12345&token=abc12345")
        assertTrue(cleanedUrl.contains("alt=sse"))
        assertTrue(cleanedUrl.contains("api_key=[redacted]"))
        assertTrue(cleanedUrl.contains("token=[redacted]"))
        assertFalse(cleanedUrl.contains("my_secret_12345"))
    }
}
