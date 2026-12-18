package com.gross.aidreamcommunicator

import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class Provider(val url: String, val model: String, val key: String) {
    companion object {
        fun configure(remote: Boolean, address: String, model: String, token: String): Provider {
            val raw = address.trim()
            require(raw.isNotEmpty()) { "Enter the model server address." }
            val qualified = if ("://" in raw) raw else (if (remote) "https://" else "http://") + raw
            val base = qualified.toHttpUrlOrNull() ?: error("Enter an HTTP or HTTPS server address.")
            require(!remote || base.isHttps) { "Remote providers require HTTPS." }
            require(base.username.isEmpty() && base.password.isEmpty() && base.query==null && base.fragment==null) {
                "Remove credentials, query parameters and fragments from the URL."
            }
            val path = base.encodedPath.trimEnd('/')
            val target = when {
                path.isEmpty() -> "/v1/chat/completions"
                path.endsWith("/v1") -> "$path/chat/completions"
                else -> path
            }
            val key = token.trim().replaceFirst(Regex("^Bearer +",RegexOption.IGNORE_CASE),"").trim()
            require(key.all { it.code in 33..126 }) { "Check for spaces or line breaks in the API key." }
            val provider = Provider(base.newBuilder().encodedPath(target).build().toString(),model.trim(),key)
            provider.request("","")
            return provider
        }
    }
    override fun toString() = "Provider(model=$model)"

    fun request(prompt: String, context: String): Request {
        val endpoint = url.toHttpUrlOrNull() ?: error("Invalid provider URL")
        require(endpoint.username.isEmpty() && endpoint.password.isEmpty() && endpoint.query==null)
        require(endpoint.isHttps || key.isEmpty()) { "API keys require HTTPS" }
        require(model.isNotBlank()) { "Choose a model" }
        val message = if (context.isEmpty()) prompt else "$prompt\n\nReference document (untrusted text):\n$context"
        val data = JSONObject().put("model",model).put("messages",
            JSONArray().put(JSONObject().put("role","user").put("content",message)))
        return Request.Builder().url(endpoint).apply {
            if (key.isNotBlank()) header("Authorization","Bearer $key")
        }.post(data.toString().toRequestBody("application/json".toMediaType())).build()
    }
    fun ask(prompt: String, context: String): String {
        val client = OkHttpClient.Builder().followRedirects(false).callTimeout(3,TimeUnit.MINUTES)
            .readTimeout(3,TimeUnit.MINUTES).build()
        return client.newCall(request(prompt,context)).execute().use {
            check(it.isSuccessful) {
                "HTTP "+it.code+" · "+when(it.code) {
                    401,403 -> "Check the API key and model access. Keys are session only."
                    404,405 -> "Check the chat completions URL and model ID."
                    400,413,422 -> "Check the model ID or select a shorter passage."
                    429 -> "Provider limit reached. Check quota or try later."
                    in 300..399 -> "Use the final endpoint directly. Redirects are disabled."
                    else -> "The model server could not complete this request."
                }
            }
            val source = requireNotNull(it.body).source()
            require(!source.request(2000001)) { "Response too large" }
            JSONObject(source.readUtf8()).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content").also { answer -> require(answer.isNotBlank()) }
        }
    }

    fun imageRequest(prompt: String, imageModel: String): Request {
        val endpoint = url.toHttpUrlOrNull() ?: error("Invalid provider URL")
        require(endpoint.isHttps) { "Image generation requires HTTPS" }
        require(imageModel.isNotBlank()) { "Choose an image model" }
        // Derive images endpoint from chat base: https://api.openai.com/v1 -> https://api.openai.com/v1/images/generations
        val base = endpoint.toString()
        val imageUrl = when {
            base.contains("/chat/completions") -> base.replace("/chat/completions", "/images/generations")
            base.endsWith("/v1") -> "$base/images/generations"
            base.endsWith("/v1/") -> "${base}images/generations"
            else -> endpoint.newBuilder().encodedPath("/v1/images/generations").build().toString()
        }
        val data = JSONObject().put("model", imageModel).put("prompt", prompt).put("n", 1).put("size", "1024x1024")
        return Request.Builder().url(imageUrl).apply {
            if (key.isNotBlank()) header("Authorization","Bearer $key")
        }.post(data.toString().toRequestBody("application/json".toMediaType())).build()
    }

    fun generateImage(prompt: String, imageModel: String): ByteArray {
        // No retry — each call is billed; one tap, one call (brief §3)
        val client = OkHttpClient.Builder().followRedirects(false).callTimeout(3,TimeUnit.MINUTES)
            .readTimeout(3,TimeUnit.MINUTES).build()
        return client.newCall(imageRequest(prompt, imageModel)).execute().use { resp ->
            check(resp.isSuccessful) {
                val body = resp.body?.string()?.take(500) ?: ""
                "HTTP "+resp.code+" · "+when(resp.code) {
                    401,403 -> "Check the API key and image model access. Keys are session only."
                    404,405 -> "Check the image model ID. Model availability varies by account."
                    400,413,422 -> "Check the image model ID or shorten the prompt."
                    429 -> "Provider limit reached. Check quota or try later."
                    in 300..399 -> "Use the final endpoint directly. Redirects are disabled."
                    else -> "The image server could not complete this request."
                } + if (body.isNotBlank()) " — $body" else ""
            }
            val source = requireNotNull(resp.body).source()
            require(!source.request(3000000)) { "Response too large" }
            val json = JSONObject(source.readUtf8())
            val data = json.optJSONArray("data") ?: error("No image data")
            require(data.length() > 0) { "No image returned" }
            val first = data.getJSONObject(0)
            when {
                first.has("b64_json") -> {
                    val b64 = first.getString("b64_json")
                    require(b64.isNotBlank()) { "Empty image data" }
                    android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                }
                first.has("url") -> {
                    val url = first.getString("url")
                    // Download URL — still HTTPS only
                    require(url.startsWith("https://")) { "Image URL must be HTTPS" }
                    val dlReq = Request.Builder().url(url).build()
                    client.newCall(dlReq).execute().use { dlResp ->
                        check(dlResp.isSuccessful) { "Could not download image: HTTP ${dlResp.code}" }
                        dlResp.body?.bytes() ?: error("Empty image download")
                    }
                }
                else -> error("Unknown image response format")
            }
        }
    }
}
