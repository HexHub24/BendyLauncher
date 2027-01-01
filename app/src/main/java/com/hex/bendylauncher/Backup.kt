package com.hex.bendylauncher

import android.content.Context
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.atomic.AtomicReference

/**
 * Copies settings between two TVs on the same home network. One TV shares for a few minutes behind a
 * 4-digit code; the other downloads from it. Nothing leaves the local network.
 */
object Backup {
    const val PORT = 8765
    private const val SHARE_MILLIS = 5 * 60_000L

    private val current = AtomicReference<ServerSocket?>(null)

    /** This TV's address on the home network, or "" if it can't be worked out. */
    fun localAddress(): String {
        try {
            for (nic in NetworkInterface.getNetworkInterfaces()) {
                for (addr in nic.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        return addr.hostAddress ?: ""
                    }
                }
            }
        } catch (e: Exception) {
            // fall through
        }
        return ""
    }

    /** Starts sharing in the background. Returns false if the port couldn't be opened. */
    fun startSharing(json: String, pin: String): Boolean {
        stopSharing()
        val server = try {
            ServerSocket(PORT)
        } catch (e: Exception) {
            return false
        }
        current.set(server)
        Thread {
            val deadline = System.currentTimeMillis() + SHARE_MILLIS
            server.soTimeout = 2_000
            try {
                while (System.currentTimeMillis() < deadline && !server.isClosed) {
                    val client = try {
                        server.accept()
                    } catch (e: java.net.SocketTimeoutException) {
                        continue
                    }
                    handle(client, json, pin)
                }
            } catch (e: Exception) {
                // closed or failed: just stop
            } finally {
                try {
                    server.close()
                } catch (e: Exception) {
                }
                current.compareAndSet(server, null)
            }
        }.start()
        return true
    }

    fun stopSharing() {
        try {
            current.getAndSet(null)?.close()
        } catch (e: Exception) {
        }
    }

    private fun handle(client: Socket, json: String, pin: String) {
        try {
            client.soTimeout = 5_000
            val reader = client.getInputStream().bufferedReader()
            val requestLine = reader.readLine() ?: return
            val ok = requestLine.startsWith("GET ") && requestLine.contains("pin=$pin")
            val body = if (ok) json else "wrong code"
            val bytes = body.toByteArray()
            val head = "HTTP/1.1 ${if (ok) "200 OK" else "403 Forbidden"}\r\n" +
                "Content-Type: application/json; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
            client.getOutputStream().apply {
                write(head.toByteArray())
                write(bytes)
                flush()
            }
        } catch (e: Exception) {
            // ignore a bad request
        } finally {
            try {
                client.close()
            } catch (e: Exception) {
            }
        }
    }

    /** Blocking. Returns the other TV's settings, or null if it couldn't be reached / wrong code. */
    fun fetch(host: String, pin: String): String? {
        return try {
            val conn = URL("http://${host.trim()}:$PORT/backup.json?pin=${pin.trim()}")
                .openConnection() as HttpURLConnection
            conn.connectTimeout = 6_000
            conn.readTimeout = 10_000
            try {
                if (conn.responseCode != 200) null else conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Re-downloads any picture backgrounds after an import (blocking). */
    fun fetchBackgroundImages(context: Context, store: Store) {
        for (profile in store.profiles) {
            val bg = store.background(profile)
            if (bg.startsWith("url:")) Backgrounds.download(context, bg.removePrefix("url:"), profile)
        }
    }
}
