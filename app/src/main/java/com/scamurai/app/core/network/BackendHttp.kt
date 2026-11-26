package com.scamurai.app.core.network

import com.scamurai.app.BuildConfig
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.URL
import java.net.UnknownHostException

class BackendException(message: String, cause: Throwable? = null, val code: Int? = null) : Exception(message, cause)

/** Minimal JSON POST client for the Scamurai backend (Render in builds, local in development). */
object BackendHttp {
    private fun baseUrls(): List<String> {
        val configured = BuildConfig.AI_BACKEND_URL.trim()
        if (configured.isNotBlank()) {
            return listOf(configured.removeSuffix("/").removeSuffix("/analyze").removeSuffix("/"))
        }
        return listOf(
            "http://127.0.0.1:8000/api/v1",
            "http://localhost:8000/api/v1",
            "http://10.0.2.2:8000/api/v1",
        )
    }

    /**
     * Fire-and-forget GET /health so a sleeping Render instance starts booting while the user
     * is still filling in a form. Failures are ignored; no user data is sent.
     */
    fun warmUp() {
        Thread {
            for (base in baseUrls()) {
                val ok = runCatching {
                    val connection = (URL("$base/health").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 10_000
                        readTimeout = 60_000
                    }
                    try { connection.responseCode in 200..299 } finally { connection.disconnect() }
                }.getOrDefault(false)
                if (ok) break
            }
        }.apply { name = "scamurai-warmup"; isDaemon = true; start() }
    }

    /** Blocking call: run it off the main thread. */
    fun postJson(path: String, body: String, token: String? = null): String = request("POST", path, body, token)

    fun getJson(path: String, token: String? = null): String = request("GET", path, null, token)

    /**
     * Tries each configured base URL until one is reachable. An HTTP error response is final
     * (it is never replayed against another host).
     */
    fun request(method: String, path: String, body: String?, token: String? = null): String {
        var lastError: Exception? = null
        for (base in baseUrls()) {
            try {
                return send(method, "$base$path", body, token)
            } catch (e: BackendException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (!isUnreachable(e)) break
            }
        }
        if (lastError != null && !isUnreachable(lastError)) {
            throw BackendException("The server took too long to respond. It may be waking up, so try again in a minute.", lastError)
        }
        throw BackendException("Could not reach the Scamurai server. Check your internet connection and try again.", lastError)
    }

    private fun isUnreachable(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            if (current is ConnectException || current is NoRouteToHostException || current is UnknownHostException) return true
            current = current.cause
        }
        return false
    }

    private fun send(method: String, endpoint: String, body: String?, token: String?): String {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 60_000
            readTimeout = 120_000
            doOutput = body != null
            setRequestProperty("Accept", "application/json")
            if (body != null) setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            if (code !in 200..299) {
                val detail = runCatching { org.json.JSONObject(text).optString("detail") }.getOrNull()
                    ?.takeIf { it.isNotBlank() && !it.startsWith("[") }
                val message = when (code) {
                    422 -> "Some details are not valid. Check the form and try again."
                    else -> detail ?: "The server returned an error (HTTP $code). Please try again."
                }
                throw BackendException(message, code = code)
            }
            return text
        } finally {
            connection.disconnect()
        }
    }
}
