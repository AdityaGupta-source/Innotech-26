package com.scamurai.app.core.network

import com.scamurai.app.BuildConfig
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.URL
import java.net.UnknownHostException

class BackendException(message: String, cause: Throwable? = null) : Exception(message, cause)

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

    /** Blocking call: run it off the main thread. */
    fun postJson(path: String, body: String): String {
        var lastError: Exception? = null
        for (base in baseUrls()) {
            try {
                return post("$base$path", body)
            } catch (e: BackendException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (!isUnreachable(e)) break
            }
        }
        if (lastError != null && !isUnreachable(lastError)) {
            throw BackendException("The server took too long to respond. It may be waking up — try again in a minute.", lastError)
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

    private fun post(endpoint: String, body: String): String {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 60_000
            readTimeout = 120_000
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            if (code == 422) throw BackendException("Some trip details are not valid. Check the form and try again.")
            if (code !in 200..299) throw BackendException("The server returned an error (HTTP $code). Please try again.")
            return text
        } finally {
            connection.disconnect()
        }
    }
}
