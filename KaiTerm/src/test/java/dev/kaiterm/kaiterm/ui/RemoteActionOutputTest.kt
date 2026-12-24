package dev.kaiterm.kaiterm.ui

import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import dev.kaiterm.shared.actions.HiddenCommandEcho
import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteActionOutputTest {
    @Test
    fun statusProbeRedrawsOnePromptWithoutMovingToAnotherRow() {
        val marker = "\u001B]1337;KaiTermStatus=test:"
        val prompt = "\u001B[32mroot@host\u001B[0m:~# "
        val probeOutput = "hidden probe\r\n\r\u001B[2K${marker}0\u0007$prompt"
        for (split in 0..probeOutput.length) {
            val emulator = TerminalEmulator(object : TerminalOutput() {
                override fun write(data: ByteArray, offset: Int, count: Int) {}
                override fun titleChanged(oldTitle: String?, newTitle: String?) {}
                override fun onCopyTextToClipboard(text: String?) {}
                override fun onPasteTextFromClipboard() {}
                override fun onBell() {}
                override fun onColorsChanged() {}
            }, 80, 24, 0, 0, 2000, KaiTermSessionClient())
            val initialOutput = "user@host:~$ sudo bash\r\n[sudo] password for user: \r\n$prompt".toByteArray()
            emulator.append(initialOutput, initialOutput.size)
            val filter = HiddenCommandEcho()
            filter.begin("hidden probe", marker)
            for (chunk in listOf(probeOutput.take(split), probeOutput.drop(split))) {
                val visible = filter.filter(chunk.toByteArray())
                emulator.append(visible, visible.size)
            }
            assertEquals("Split $split", "user@host:~$ sudo bash\n[sudo] password for user:\nroot@host:~#",
                emulator.getSelectedText(0, 0, emulator.mColumns, emulator.cursorRow).trimEnd())
            assertEquals("Split $split", 2, emulator.cursorRow)
            assertEquals("Split $split", "root@host:~# ".length, emulator.cursorCol)
        }
    }
}
