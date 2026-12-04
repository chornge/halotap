package com.halotap.app.escalation

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume

/** HttpURLConnection on [Dispatchers.IO], so this module needs no HTTP library. */
class AndroidHttpPoster(
    private val timeoutMillis: Int = DEFAULT_TIMEOUT_MILLIS,
) : HttpPoster {

    override suspend fun post(
        url: String,
        headers: Map<String, String>,
        body: String,
    ): HttpPostResult = suspendCancellableCoroutine { continuation ->
        val request = Request(url, headers, body)
        // Blocking I/O never sees cancellation, so a stand-down closes the connection under it.
        continuation.invokeOnCancellation { request.cancel() }
        Dispatchers.IO.asExecutor().execute { continuation.resume(request.send()) }
    }

    private inner class Request(
        private val url: String,
        private val headers: Map<String, String>,
        private val body: String,
    ) {
        @Volatile
        private var connection: HttpURLConnection? = null

        @Volatile
        private var canceled = false

        fun cancel() {
            canceled = true
            connection?.disconnect()
        }

        // Any transport failure is a reportable outcome rather than a crash.
        @Suppress("TooGenericExceptionCaught")
        fun send(): HttpPostResult {
            var opened: HttpURLConnection? = null
            return try {
                opened = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = timeoutMillis
                    readTimeout = timeoutMillis
                    doOutput = true
                    headers.forEach { (name, value) -> setRequestProperty(name, value) }
                }
                connection = opened
                if (canceled) return HttpPostResult.TransportFailure("canceled")
                opened.outputStream.use { it.write(body.encodeToByteArray()) }

                val status = opened.responseCode
                // Error responses come from errorStream; reading inputStream for one throws.
                val stream = if (status in HTTP_SUCCESS) opened.inputStream else opened.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                HttpPostResult.Response(status, text)
            } catch (failure: Exception) {
                HttpPostResult.TransportFailure(failure.message ?: "request failed")
            } finally {
                opened?.disconnect()
            }
        }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MILLIS: Int = 10_000
    }
}
