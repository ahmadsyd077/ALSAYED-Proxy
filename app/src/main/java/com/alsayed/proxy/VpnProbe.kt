package com.alsayed.proxy

import java.io.DataInputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** Manual verification of the selected upstream, independent of the Android tunnel. */
internal object VpnProbe {
    fun test(p: ProfileLink): String = Socket(java.net.Proxy.NO_PROXY).use { socket ->
        val start = System.nanoTime()
        socket.soTimeout = 10000
        socket.connect(InetSocketAddress(p.host, p.port.toInt()), 10000)
        val tcp = (System.nanoTime() - start) / 1000000
        val input = DataInputStream(socket.getInputStream())
        val output = socket.getOutputStream()
        val auth = if (p.username.isBlank()) 0 else 2
        output.write(byteArrayOf(5, 1, auth.toByte()))
        check(input.readUnsignedByte() == 5 && input.readUnsignedByte() == auth)
        if (auth == 2) {
            val u = p.username.toByteArray()
            val pw = p.password.toByteArray()
            require(u.size in 1..255 && pw.size in 1..255)
            output.write(byteArrayOf(1, u.size.toByte()) + u + byteArrayOf(pw.size.toByte()) + pw)
            check(input.readUnsignedByte() == 1 && input.readUnsignedByte() == 0)
        }
        output.write(byteArrayOf(5, 1, 0, 1, 1, 1, 1, 1, 1, 0xbb.toByte()))
        check(input.readUnsignedByte() == 5 && input.readUnsignedByte() == 0 && input.readUnsignedByte() == 0)
        val size = when (input.readUnsignedByte()) {
            1 -> 4
            3 -> input.readUnsignedByte()
            4 -> 16
            else -> error("SOCKS reply")
        }
        input.readFully(ByteArray(size + 2))
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        (factory.createSocket(socket, "1.1.1.1", 443, true) as SSLSocket).use { tls ->
            tls.soTimeout = 10000
            tls.sslParameters = tls.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            tls.startHandshake()
            tls.outputStream.write("GET /cdn-cgi/trace HTTP/1.0\r\nHost: 1.1.1.1\r\nConnection: close\r\n\r\n".toByteArray())
            val response = tls.inputStream.bufferedReader().use { it.readText() }
            require(response.lineSequence().first().contains(" 200 "))
            val fields = response.substringAfter("\r\n\r\n").lines()
            val ip = fields.single { it.startsWith("ip=") }.drop(3)
            val loc = fields.singleOrNull { it.startsWith("loc=") }?.drop(4).orEmpty()
            val ms = (System.nanoTime() - start) / 1000000
            "EXIT_IP=$ip\nEXIT_COUNTRY=$loc\nTCP_MS=$tcp\nLATENCY_MS=$ms\n"
        }
    }
}
