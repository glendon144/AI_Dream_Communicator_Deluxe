package com.gross.aidreamcommunicator

import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject
import okio.Buffer

class SidecarTest {
    @Test fun desktopBaseAndFullUrlAreEquivalent() {
        val full = "https://inference.baseten.co/v1/chat/completions"
        for (address in listOf("https://inference.baseten.co/v1/",full,full+"/","inference.baseten.co")) {
            val p = Provider.configure(true," $address "," openai/gpt-oss-120b "," Bearer test-key ")
            assertEquals(full,p.url)
            assertEquals("openai/gpt-oss-120b",p.model)
            assertEquals("Bearer test-key",p.request("test","").header("Authorization"))
            assertFalse(p.toString().contains("test-key"))
        }
    }
    @Test fun localModelAndCustomRouting() {
        assertEquals("http://m6:8080/v1/chat/completions",Provider.configure(false,"m6:8080","Quinn","").url)
        assertEquals("https://example.org/api/v1/chat/completions",
            Provider.configure(true,"https://example.org/api/v1","model","").url)
        assertEquals("https://example.org/custom",Provider.configure(true,"https://example.org/custom","model","").url)
    }
    @Test fun rejectBadConfiguration() {
        for (address in listOf("","http://example.org","https://user:pw@example.org","https://example.org/?token=x")) {
            assertTrue(runCatching { Provider.configure(true,address,"m","") }.isFailure)
        }
        assertTrue(runCatching { Provider.configure(false,"m6:8080","m","secret") }.isFailure)
        assertTrue(runCatching { Provider.configure(false,"m6:8080"," ","") }.isFailure)
    }
    @Test fun normalizedLocalAskPreservesSelectionAndReportsAuthFailure() {
        okhttp3.mockwebserver.MockWebServer().use { server ->
            server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(401))
            server.enqueue(okhttp3.mockwebserver.MockResponse().setBody("""{"choices":[{"message":{"content":"B flat"}}]}"""))
            server.start()
            val p = Provider.configure(false,server.url("/v1/").toString(),"quinn","")
            val error = runCatching { p.ask("Key?","selected text") }.exceptionOrNull()
            assertTrue(error?.message?.contains("API key")==true)
            assertEquals("B flat",p.ask("Key?","selected text"))
            repeat(2) {
                val req = server.takeRequest()
                assertEquals("/v1/chat/completions",req.path)
                val content = JSONObject(req.body.readUtf8()).getJSONArray("messages").getJSONObject(0).getString("content")
                assertTrue(content.startsWith("Key?"))
                assertTrue(content.endsWith("selected text"))
            }
        }
    }
    @Test fun localChatAndRedirect() {
        okhttp3.mockwebserver.MockWebServer().use { server ->
            server.enqueue(okhttp3.mockwebserver.MockResponse().setBody("""{"choices":[{"message":{"content":"Answer: jazz"}}]}"""))
            server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(302).addHeader("Location","/redirected"))
            server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(400))
            server.start()
            val provider = Provider(server.url("/v1/chat/completions").toString(),"test","")
            assertEquals("Answer: jazz",provider.ask("jazz",""))
            assertEquals("/v1/chat/completions",server.takeRequest().path)
            assertTrue(runCatching { provider.ask("private","") }.isFailure)
            assertEquals(2,server.requestCount)
        }
    }
    @Test fun localDreamPass() {
        val text = Dream.capsule(5,"I prefer Jazz\nTODO: practice Jazz")
        assertTrue(text.contains("Jazz (2)"))
        assertTrue(text.contains("I prefer Jazz"))
        assertTrue(text.contains("TODO: practice Jazz"))
    }
    @Test fun preservesHierarchyAndMetadata() {
        val entries = listOf(Entry(0,mapOf("text" to "A & B")),
            Entry(1,mapOf("_href" to "https://example.org/?a=1&b=2","_proto" to "https","text" to "\"Music\"\n<notes>")),
            Entry(2,mapOf("text" to "Deep")),Entry(0,mapOf("text" to "Next")))
        assertEquals(entries, Outline.parse(Outline.write("Glen & friends",entries)))
    }
    @Test fun markdownLinksAndHeadings() {
        val entries=Outline.fromText("# Music\n- [Jazz](https://example.org)\n  - Rhythm\n- Scales\n# Other")
        assertEquals(listOf(0,1,2,1,0),entries.map { it.depth })
        assertEquals("https://example.org",entries[1].link)
    }
    @Test(expected=IllegalArgumentException::class) fun blocksDoctype() {
        Outline.parse("<!DOCTYPE opml><opml><outline text='no'/></opml>")
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsCleartextKey() {
        Provider("http://localhost:8080/v1/chat/completions","local","token").request("ask","")
    }
    @Test fun compatibleRequest() {
        val req = Provider("https://example.org/v1/chat/completions","quinn","secret").request("Help","selected")
        val buffer=Buffer()
        req.body!!.writeTo(buffer)
        val payload=JSONObject(buffer.readUtf8())
        assertEquals("quinn",payload.getString("model"))
        assertEquals("Bearer secret",req.header("Authorization"))
        assertTrue(payload.getJSONArray("messages").getJSONObject(0).getString("content").endsWith("selected"))
        assertFalse(payload.toString().contains("secret"))
    }
}
