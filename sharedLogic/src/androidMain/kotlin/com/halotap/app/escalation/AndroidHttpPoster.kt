package com.halotap.app.escalation

import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/** HttpURLConnection on a background thread, keeping this module free of third-party dependencies. */
class AndroidHttpPoster(
    private val timeoutMillis: Int = DEFAULT_TIMEOUT_MILLIS,
) : HttpPoster {

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "halotap-escalation").apply { isDaemon = true }
    }

    override suspend fun post(
        url: String,
        headers: Map<String, String>,
        body: String,
    ): HttpPostResult = suspendCoroutine { continuation ->
        executor.execute {
            continuation.resume(send(url, headers, body))
        }
    }

    // Any transport failure is a reportable outcome rather than a crash.
    @Suppress("TooGenericExceptionCaught")
    private fun send(url: String, headers: Map<String, String>, body: String): HttpPostResult {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = timeoutMillis
                readTimeout = timeoutMillis
                doOutput = true
                headers.forEach { (name, value) -> setRequestProperty(name, value) }
            }
            connection.outputStream.use { it.write(body.encodeToByteArray()) }

            val status = connection.responseCode
            // Error responses come from errorStream; reading inputStream for one throws.
            val stream =
                if (status in HTTP_SUCCESS) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            HttpPostResult.Response(status, text)
        } catch (failure: Exception) {
            HttpPostResult.TransportFailure(failure.message ?: "request failed")
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MILLIS: Int = 10_000
    }
}
