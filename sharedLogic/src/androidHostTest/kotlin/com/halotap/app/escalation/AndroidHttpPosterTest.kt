package com.halotap.app.escalation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlin.test.Test

class AndroidHttpPosterTest {

    @Test
    fun cancelingAPostClosesItsConnection(): Unit = runBlocking {
        ServerSocket(0).use { server ->
            val accepted = CompletableDeferred<Socket>()
            thread { accepted.complete(server.accept()) }

            val post = launch(Dispatchers.Default) {
                AndroidHttpPoster(timeoutMillis = 60_000)
                    .post("http://127.0.0.1:${server.localPort}/", emptyMap(), "{}")
            }
            withTimeout(5_000) { accepted.await() }.use { socket ->
                post.cancel()
                withTimeout(5_000) { post.join() }

                // The server never answers, so the stream ends only if the poster closed its side.
                socket.soTimeout = 5_000
                socket.getInputStream().readBytes()
            }
        }
    }
}
