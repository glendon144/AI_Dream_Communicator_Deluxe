package com.gross.aidreamcommunicator.ai

import org.junit.Assert.*
import org.junit.Test

class TextSanitizerTest {
    @Test fun leavesCompleteSentence() {
        assertEquals("Hello world.", TextSanitizer.sanitize("Hello world."))
        assertEquals("Done!", TextSanitizer.sanitize("Done!"))
    }

    @Test fun truncatesIncomplete() {
        // Ensure last complete sentence ends after 80 chars so minLen passes and tail is cut
        val incomplete = "Hello world. This is a second complete sentence that is intentionally made very long to exceed eighty characters total. Then an incomplete fragment without punctuation"
        val out = TextSanitizer.sanitize(incomplete)
        assertTrue(out.endsWith("\n"))
        assertTrue(out.contains("Hello world."))
        assertFalse(out.contains("incomplete"))
    }

    @Test fun skipsCodeBlocks() {
        val code = "```kotlin\nval x = 1\n``` incomplete"
        assertEquals(code, TextSanitizer.sanitize(code))
    }

    @Test fun respectsMinLen() {
        // very short incomplete should not be truncated aggressively
        val short = "Hi incomplete"
        val out = TextSanitizer.sanitize(short, minLen = 80)
        // cut would be <80 so returned unchanged? Actually falls back to newline search which also <80, so returns original
        assertEquals(short, out)
    }

    @Test fun handlesLengthCap() {
        val txt = "First sentence. Second incomplete"
        val out = TextSanitizer.sanitize(txt, finishReason = "length")
        assertTrue(out.contains("First sentence."))
    }
}
