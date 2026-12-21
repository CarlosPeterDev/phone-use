package dev.carlospeter.phoneuse

import dev.carlospeter.phoneuse.core.Json
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Requests to the app's own public address. A new tunnel name takes a while to exist, and a resolver asked
 * too early can remember "no such host", which would also affect this phone's browser. As a precaution the
 * name is looked up over DNS-over-HTTPS instead.
 */
object Probe {
    /** Null when the name does not exist yet. Falls back to Android only if no DNS-over-HTTPS server can be reached. */
    private fun lookup(host: String): InetAddress? {
        var answered = false
        for (server in listOf("https://1.1.1.1/dns-query", "https://8.8.8.8/resolve")) {
            val address = runCatching {
                val c = URL("$server?name=$host&type=A").openConnection() as HttpURLConnection
                c.connectTimeout = 8_000
                c.readTimeout = 8_000
                c.setRequestProperty("Accept", "application/dns-json")
                val body = try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
                answered = true
                val answers = Json.obj(body)["Answer"] as? List<*> ?: emptyList<Any>()
                answers.filterIsInstance<Map<*, *>>().firstOrNull { (it["type"] as? Number)?.toInt() == 1 }
                    ?.let { InetAddress.getByName(it["data"] as String) }
            }.getOrNull()
            if (address != null) return address
        }
        return if (answered) null else InetAddress.getByName(host)
    }

    /** The HTTP status of one request to an https address. Throws when it cannot be reached. */
    fun status(url: String, method: String = "GET", headers: Map<String, String> = emptyMap(), body: String = ""): Int {
        val uri = URI(url)
        val host = uri.host
        val address = lookup(host) ?: throw java.io.IOException("The address is not in DNS yet")
        val plain = Socket()
        plain.connect(InetSocketAddress(address, 443), 10_000)
        plain.soTimeout = 15_000
        ((SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(plain, host, 443, true) as SSLSocket).use { socket ->
            socket.sslParameters = socket.sslParameters.apply { serverNames = listOf(SNIHostName(host)) }
            socket.startHandshake()
            if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, socket.session)) {
                throw java.io.IOException("The certificate does not match the address")
            }
            val bytes = body.toByteArray()
            val head = "$method ${uri.rawPath} HTTP/1.1\r\nHost: $host\r\nUser-Agent: PhoneUse\r\nConnection: close\r\n" +
                headers.entries.joinToString("") { "${it.key}: ${it.value}\r\n" } + "Content-Length: ${bytes.size}\r\n\r\n"
            socket.outputStream.write(head.toByteArray() + bytes)
            socket.outputStream.flush()
            val first = socket.inputStream.bufferedReader().readLine() ?: throw java.io.IOException("No answer")
            return first.split(' ').getOrNull(1)?.toIntOrNull() ?: throw java.io.IOException("Unreadable answer")
        }
    }
}
