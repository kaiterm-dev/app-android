package dev.kaiterm.kaiterm.ui

import dev.kaiterm.shared.actions.ActionPromptType
import dev.kaiterm.shared.actions.detectActionPrompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActionPromptDetectionTest {
    @Test
    fun shellPromptsIncludeBareAndAlternativeCharacters() {
        listOf("user@host:~$ ", "$ ", "# ", "host% ", "% ", "> ", "PS C:\\>").forEach { prompt ->
            assertEquals(prompt, ActionPromptType.Shell, detectActionPrompt(prompt))
        }
    }

    @Test
    fun passwordPromptsAreMatchedBroadly() {
        listOf("[sudo] password for user: ", "Password (root): ", "Enter passphrase for key: ").forEach { prompt ->
            assertEquals(prompt, ActionPromptType.Password, detectActionPrompt(prompt))
        }
        assertEquals(ActionPromptType.Confirmation, detectActionPrompt("Continue [y/n]"))
        assertNull(detectActionPrompt("Loading data..."))
    }
}
