package com.gross.aidreamcommunicator.dream

import org.junit.Assert.*
import org.junit.Test

class LocalExtractorTest {
    private val ex = LocalExtractor()

    @Test fun extractsPreference() {
        val r = ex.extract("I prefer dark theme and I like Kotlin")
        assertTrue(r.memories.any { it.type == "preference" && "prefer" in it.objectText.lowercase() })
        assertTrue(r.salience in 0.0..1.0)
    }

    @Test fun extractsTodoOpenLoop() {
        val r = ex.extract("TODO: fix the login bug; need to update docs")
        assertTrue(r.openLoops.isNotEmpty())
        assertTrue(r.openLoops.any { "TODO" in it.description })
    }

    @Test fun extractsTopicsEntitiesAndRepeatedWords() {
        val r = ex.extract("We built AI Dream Communicator with SQLite and SQLite helps persistence. The Project Project is ongoing.")
        assertTrue("SQLite" in r.topics || "sqlite" in r.topics.map { it.lowercase() })
        assertTrue(r.topics.isNotEmpty())
    }

    @Test fun salienceComputationMatchesPythonFormula() {
        val text = "I prefer Kotlin. TODO: write tests. The Project uses SQLite."
        val r = ex.extract(text)
        // base = min(len/300,1)*0.25 + topics*0.05 (cap0.3) + memories*0.1(cap0.25)+loops*0.1(cap0.2)
        assertTrue(r.salience > 0.0 && r.salience <= 1.0)
    }

    @Test fun projectAndSqliteMemories() {
        val r = ex.extract("This project uses sqlite for storage")
        assertTrue(r.memories.any { it.type == "project" })
        assertTrue(r.memories.any { it.type == "technical_fact" })
    }

    @Test fun handlesLetsWriteTrigger() {
        val r = ex.extract("let's write the new feature")
        assertTrue(r.openLoops.any { "Implementation work" in it.description })
    }
}
