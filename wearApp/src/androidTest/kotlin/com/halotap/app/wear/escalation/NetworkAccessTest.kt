package com.halotap.app.wear.escalation

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.test.Test
import kotlin.test.assertTrue

/** The webhook and Twilio channel posts from the watch, and without INTERNET no socket opens. */
@RunWith(AndroidJUnit4::class)
class NetworkAccessTest {

    @Test
    fun theWatchAppCanOpenASocket() {
        val loopback = InetAddress.getLoopbackAddress()
        ServerSocket(0, 1, loopback).use { server ->
            Socket(loopback, server.localPort).use { client ->
                assertTrue(client.isConnected)
            }
        }
    }
}
