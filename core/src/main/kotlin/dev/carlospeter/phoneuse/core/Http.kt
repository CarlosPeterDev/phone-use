package dev.carlospeter.phoneuse.core

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

class Request(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>, val body: ByteArray) {
    fun header(name: String) = headers[name.lowercase()]
    val text get() = String(body, Charsets.UTF_8)
}

class Response(val status: Int, val body: ByteArray = ByteArray(0), val headers: Map<String, String> = emptyMap()) {
    companion object {
        fun json(status: Int, value: Any?, headers: Map<String, String> = emptyMap()) =
            Response(status, Json.write(value).toByteArray(), mapOf("Content-Type" to "application/json; charset=utf-8") + headers)
        fun html(status: Int, page: String, headers: Map<String, String> = emptyMap()) =
            Response(status, page.toByteArray(), mapOf("Content-Type" to "text/html; charset=utf-8") + headers)
        fun error(status: Int, code: String, description: String, headers: Map<String, String> = emptyMap()) =
            json(status, mapOf("error" to code, "error_description" to description), headers)
    }
}

/** Parses a query string or a form body. */
fun form(text: String): Map<String, String> = text.split('&').filter { it.isNotEmpty() }.associate {
    val (k, v) = if ('=' in it) it.substringBefore('=') to it.substringAfter('=') else it to ""
    decode(k) to decode(v)
}

private fun decode(s: String) = runCatching { java.net.URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

/**
 * A small HTTP/1.1 server bound to the loopback address only, so a network change never exposes it to the
 * local network. The whole body is always read before answering, which keeps a kept-alive connection from
 * the tunnel in step even when the answer is an error.
 */
class HttpServer(private val handler: (Request) -> Response) {
    private var server: ServerSocket? = null
    private val pool = ThreadPoolExecutor(16, 16, 30, TimeUnit.SECONDS, LinkedBlockingQueue(64)).apply { allowCoreThreadTimeOut(true) }
    private val open = java.util.concurrent.ConcurrentHashMap.newKeySet<Socket>()

    val port: Int get() = server?.localPort ?: 0

    /** Takes the first free port of [ports]; 0 means any port. */
    fun start(ports: List<Int>): Int {
        var failure: Exception? = null
        for (p in ports) {
            try {
                server = ServerSocket(p, 50, InetAddress.getByName("127.0.0.1"))
                break
            } catch (e: Exception) {
                failure = e
            }
        }
        val s = server ?: throw IllegalStateException("No free local port: ${failure?.message}")
        Thread({
            while (!s.isClosed) {
                val socket = try { s.accept() } catch (e: Exception) { break }
                try {
                    pool.execute { serve(socket) }
                } catch (e: Exception) {
                    socket.close()
                }
            }
        }, "phoneuse-http").apply { isDaemon = true }.start()
        return s.localPort
    }

    fun stop() {
        server?.close()
        server = null
        open.forEach { runCatching { it.close() } }
        pool.shutdownNow()
    }

    private fun serve(socket: Socket) {
        open.add(socket)
        try {
            socket.soTimeout = 60_000
            val input = BufferedInputStream(socket.getInputStream())
            val out = socket.getOutputStream()
            while (true) {
                val request = try {
                    read(input, out) ?: break
                } catch (e: IllegalArgumentException) {
                    write(out, "GET", Response.error(400, "invalid_request", e.message ?: "Bad request"), false)
                    break
                }
                val response = try {
                    handler(request)
                } catch (e: Exception) {
                    Response.error(500, "server_error", "Internal error")
                }
                val keep = !request.header("connection").equals("close", ignoreCase = true)
                write(out, request.method, response, keep)
                if (!keep) break
            }
        } catch (_: Exception) {
            // The other side went away.
        } finally {
            open.remove(socket)
            runCatching { socket.close() }
        }
    }

    private fun line(input: InputStream): String? {
        val buffer = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (buffer.size() == 0) null else buffer.toString("ISO-8859-1")
            if (b == '\n'.code) return buffer.toString("ISO-8859-1").trimEnd('\r')
            require(buffer.size() < 16_384) { "Header line too long" }
            buffer.write(b)
        }
    }

    private fun exactly(input: InputStream, length: Int, into: ByteArrayOutputStream) {
        val buffer = ByteArray(8192)
        var left = length
        while (left > 0) {
            val n = input.read(buffer, 0, minOf(left, buffer.size))
            require(n > 0) { "Body ended early" }
            into.write(buffer, 0, n)
            left -= n
        }
    }

    private fun read(input: InputStream, out: java.io.OutputStream): Request? {
        val first = line(input) ?: return null
        val parts = first.split(' ')
        require(parts.size == 3) { "Bad request line" }
        val headers = HashMap<String, String>()
        while (true) {
            val h = line(input) ?: break
            if (h.isEmpty()) break
            require(headers.size < 100) { "Too many headers" }
            headers[h.substringBefore(':').trim().lowercase()] = h.substringAfter(':').trim()
        }
        if (headers["expect"].equals("100-continue", true)) out.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray())
        val body = ByteArrayOutputStream()
        if (headers["transfer-encoding"]?.contains("chunked", true) == true) {
            while (true) {
                val size = line(input)?.substringBefore(';')?.trim()?.toIntOrNull(16) ?: throw IllegalArgumentException("Bad chunk")
                if (size == 0) {
                    while (!line(input).isNullOrEmpty()) Unit
                    break
                }
                require(size > 0 && body.size() + size <= MAX_BODY) { "Body too large" }
                exactly(input, size, body)
                line(input)
            }
        } else {
            val length = headers["content-length"]?.toIntOrNull() ?: 0
            require(length in 0..MAX_BODY) { "Body too large" }
            exactly(input, length, body)
        }
        val target = parts[1]
        return Request(parts[0].uppercase(), target.substringBefore('?'), form(target.substringAfter('?', "")), headers, body.toByteArray())
    }

    private fun write(out: java.io.OutputStream, method: String, r: Response, keep: Boolean) {
        val head = StringBuilder("HTTP/1.1 ${r.status} ${reason(r.status)}\r\n")
        r.headers.forEach { (k, v) -> head.append(k).append(": ").append(v.replace("\r", "").replace("\n", "")).append("\r\n") }
        head.append("Content-Length: ${r.body.size}\r\n")
        head.append("Cache-Control: no-store\r\n")
        head.append("Connection: ${if (keep) "keep-alive" else "close"}\r\n\r\n")
        out.write(head.toString().toByteArray(Charsets.ISO_8859_1))
        if (method != "HEAD") out.write(r.body)
        out.flush()
    }

    private fun reason(status: Int) = when (status) {
        200 -> "OK"; 201 -> "Created"; 202 -> "Accepted"; 204 -> "No Content"; 302 -> "Found"; 400 -> "Bad Request"
        401 -> "Unauthorized"; 403 -> "Forbidden"; 404 -> "Not Found"; 405 -> "Method Not Allowed"; 429 -> "Too Many Requests"
        else -> "Error"
    }

    companion object { const val MAX_BODY = 4 * 1024 * 1024 }
}
