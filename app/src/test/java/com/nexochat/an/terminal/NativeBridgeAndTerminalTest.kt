package com.nexochat.an.terminal

import com.nexochat.an.data.env.adb.AdbPairingClient
import com.nexochat.an.data.env.adb.PairingContext
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NativeBridgeAndTerminalTest {

    @Test
    fun `KeyEncoder encodes arrow keys across normal, application cursor, and xterm modifier modes`() {
        assertEquals("\u001b[A", KeyEncoder.keyText(TermKey.UP))
        assertEquals("\u001bOB", KeyEncoder.keyText(TermKey.DOWN, applicationCursor = true))
        // Shift(1) + Ctrl(4) => modifier param 6
        assertEquals(
            "\u001b[1;6C",
            KeyEncoder.keyText(TermKey.RIGHT, mods = KeyModifiers(ctrl = true, shift = true)),
        )
        assertEquals("\u001bOP", KeyEncoder.keyText(TermKey.F1))
        assertEquals("\u001b[24~", KeyEncoder.keyText(TermKey.F12))
        assertEquals("\u001b[Z", KeyEncoder.keyText(TermKey.TAB, mods = KeyModifiers(shift = true)))
        assertEquals("\u001b\r", KeyEncoder.keyText(TermKey.ENTER, mods = KeyModifiers(alt = true)))
    }

    @Test
    fun `KeyEncoder encodes ctrl characters and sanitizes bracketed paste`() {
        assertEquals(3, KeyEncoder.controlCode('c'.code))
        assertEquals(3, KeyEncoder.controlCode('C'.code))
        assertNull(KeyEncoder.controlCode(0x0100))

        assertArrayEquals(byteArrayOf(3), KeyEncoder.char('c'.code, KeyModifiers(ctrl = true)))
        assertArrayEquals(
            "\u001b\u0003".toByteArray(Charsets.UTF_8),
            KeyEncoder.char('c'.code, KeyModifiers(ctrl = true, alt = true)),
        )

        val pasted = KeyEncoder.paste("echo 1\r\necho \u001b[201~evil\nend", bracketed = true).toString(Charsets.UTF_8)
        assertTrue(pasted.startsWith("\u001b[200~"))
        assertTrue(pasted.endsWith("\u001b[201~"))
        val inner = pasted.removePrefix("\u001b[200~").removeSuffix("\u001b[201~")
        assertFalse(inner.contains("\u001b[201~"))
        assertEquals("echo 1\recho evil\rend", inner)
    }

    @Test
    fun `TerminalEmulator renders text, erases screen, switches alt screen, and tracks scrollback`() {
        val term = TerminalEmulator(rows = 4, cols = 10, maxHistory = 3)
        term.append("line1\r\nline2\r\nline3\r\nline4\r\nline5")

        assertEquals(1, term.historySize)
        assertEquals("line1", term.lineAt(-1)?.text())
        assertEquals("line2", term.lineAt(0)?.text())
        assertEquals("line5", term.lineAt(3)?.text())

        // Overflow scrollback beyond maxHistory = 3
        term.append("\r\nline6\r\nline7\r\nline8")
        assertEquals(3, term.historySize)
        assertEquals("line4", term.lineAt(-3)?.text())

        // Alt screen preserves main screen & clears alt screen
        term.append("\u001b[?1049halt-view")
        assertTrue(term.isAltScreen)
        assertEquals(0, term.historySize)
        assertNull(term.lineAt(-1))
        assertTrue(term.screenText().contains("alt-view"))

        term.append("\u001b[?1049l")
        assertFalse(term.isAltScreen)
        assertTrue(term.screenText().contains("line8"))
        assertFalse(term.screenText().contains("alt-view"))

        // CSI 2 J clears visible screen
        term.append("\u001b[2J")
        assertTrue(term.screenText().trim().isEmpty())
    }

    @Test
    fun `TerminalEmulator handles OSC title, OSC 7 workingDirectory, DSR reply, and resize`() {
        val replies = mutableListOf<String>()
        val term = TerminalEmulator(rows = 3, cols = 20)
        term.onReply = { bytes -> replies += bytes.toString(Charsets.UTF_8) }

        term.append("\u001b]0;Nexo Shell\u0007")
        term.append("\u001b]7;file://localhost/tmp/project\u001b\\")
        term.append("\u001b[2;5H")
        term.append("\u001b[6n")

        assertEquals("Nexo Shell", term.title)
        assertEquals("/tmp/project", term.workingDirectory)
        assertEquals(1, term.cursorRow)
        assertEquals(4, term.cursorCol)
        assertEquals(listOf("\u001b[2;5R"), replies)

        term.resize(newRows = 6, newCols = 40)
        assertEquals(6, term.rows)
        assertEquals(40, term.cols)
    }

    @Test
    fun `native PTY and ADB bridges degrade gracefully when NDK libraries are unbundled`() {
        assertFalse(Pty.available)
        try {
            Pty.start(command = arrayOf("/system/bin/sh"), env = emptyArray(), cwd = null, rows = 24, cols = 80)
            fail("Expected Pty.start to throw IllegalStateException when libharness_pty.so is absent")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message!!.contains("terminal support", ignoreCase = true))
        }

        assertFalse(AdbPairingClient.available())
    }

    @Test
    fun `PairingContext JNI contract matches adb_pairing_cpp and CMake 16KB page-size flags`() {
        assertEquals("com.nexochat.an.data.env.adb.PairingContext", PairingContext::class.java.name)
        val nativeMethodNames = PairingContext::class.java.declaredMethods
            .filter { java.lang.reflect.Modifier.isNative(it.modifiers) }
            .map { it.name }
            .toSet()
        assertEquals(
            setOf("nativeConstructor", "nativeMsg", "nativeInitCipher", "nativeEncrypt", "nativeDecrypt", "nativeDestroy"),
            nativeMethodNames,
        )

        val cppDir = findCppDir()
        assertNotNull("Expected src/main/cpp directory to exist in project tree", cppDir)
        val adbPairingCpp = File(cppDir, "adb_pairing.cpp").readText()
        assertTrue(adbPairingCpp.contains("FindClass(\"com/nexochat/an/data/env/adb/PairingContext\")"))
        assertFalse(adbPairingCpp.contains("com/androidharness/app"))

        val cmake = File(cppDir, "CMakeLists.txt").readText()
        assertTrue(cmake.contains("harness_device"))
        assertTrue(cmake.contains("harness_pty"))
        assertTrue(cmake.contains("harness_adb"))
        assertTrue(cmake.contains("max-page-size=16384"))
    }

    private fun findCppDir(): File? {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(4) {
            val candidateA = File(dir, "app/src/main/cpp")
            if (candidateA.isDirectory) return candidateA
            val candidateB = File(dir, "src/main/cpp")
            if (candidateB.isDirectory) return candidateB
            dir = dir?.parentFile
        }
        return null
    }
}
