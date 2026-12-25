package com.example.overbolt.obd

import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Plain TCP link to an ELM327-style Wi-Fi adapter (written for a WiCAN on port 35000).
 * No Android classes in here, so it can be tested on a normal computer.
 */
object WifiElmLink {
    const val DEFAULT_PORT = 35000

    /** Accepts "192.168.1.50", "192.168.1.50:35000" or "wican.local:3333". Null if it makes no sense. */
    fun parseEndpoint(text: String): Pair<String, Int>? {
        val clean = text.trim().removePrefix("tcp://").removePrefix("http://").trimEnd('/')
        val parts = clean.split(":")
        if (parts.size > 2) return null
        val host = parts[0].trim()
        if (host.isEmpty() || !host.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }) return null
        val port = if (parts.size == 2) (parts[1].trim().toIntOrNull() ?: return null) else DEFAULT_PORT
        return if (port in 1..65535) host to port else null
    }

    /** Opens the socket. [prepare] runs before connecting (used to pin it to Wi-Fi). Throws if it fails. */
    fun open(host: String, port: Int, timeoutMs: Int = 6000, prepare: (Socket) -> Unit = {}): Socket {
        val socket = Socket()
        try {
            socket.tcpNoDelay = true
            socket.keepAlive = true
            prepare(socket)
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            return socket
        } catch (t: Throwable) {
            runCatching { socket.close() }
            throw t
        }
    }

    /** Sends one command and reads up to the '>' prompt. Returns "" on timeout. Blocking. */
    fun exchange(input: InputStream, output: OutputStream, command: String, timeoutMs: Long): String {
        while (input.available() > 0) input.read()
        output.write("$command\r".toByteArray(Charsets.US_ASCII))
        output.flush()
        val reply = StringBuilder()
        val buf = ByteArray(512)
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (System.nanoTime() < deadline) {
            if (input.available() > 0) {
                val n = input.read(buf)
                if (n > 0) reply.append(String(buf, 0, n, Charsets.US_ASCII))
                if (reply.contains(">")) return reply.toString()
            } else {
                Thread.sleep(8L)
            }
        }
        return reply.toString()
    }
}
