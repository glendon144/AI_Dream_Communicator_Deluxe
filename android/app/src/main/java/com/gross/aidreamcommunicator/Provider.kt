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
}
