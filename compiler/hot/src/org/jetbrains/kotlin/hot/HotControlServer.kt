/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * A tiny HTTP control surface for the hot compiler daemon, so build tools (and AI agents)
 * can manage a long-lived daemon process without scraping logs:
 *
 *   GET  /hot/status   — the daemon status document (JSON)
 *   POST /hot/compile  — run one transaction now (synchronous)
 *   POST /hot/target    — set the KoDeR push URL, e.g. {"url":"http://localhost:8090"}
 *   POST /hot/exit      — stop watching and exit the daemon cleanly
 *
 * The daemon binds an ephemeral port on 127.0.0.1 and writes it (plus the PID) into the
 * file named by `--hot-control=<file>`; the tooling that spawned the daemon reads that file
 * to reconnect, which is how one hot session survives many CLI invocations.
 *
 * The [compileNow] callback must serialize transactions with the watch loop (the daemon's
 * main guards both with one lock) — the control server itself is stateless about compiles.
 */
class HotControlServer(
    private val status: () -> String,
    private val compileNow: () -> HotResult,
    private val pushTarget: HotPushTarget,
    private val onExit: () -> Unit,
) {
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    val port: Int get() = server.address.port

    init {
        server.executor = Executors.newFixedThreadPool(2)
        server.createContext("/hot/status") { exchange -> handle(exchange) { status() } }
        server.createContext("/hot/compile") { exchange ->
            handle(exchange) { compileNow().toJson(pushTarget.url) }
        }
        server.createContext("/hot/target") { exchange ->
            handle(exchange) {
                val body = exchange.requestBody.bufferedReader().readText()
                val url = body.substringAfter("\"url\"", "").substringAfter(':').trim()
                    .removePrefix("\"").substringBefore('"')
                if (!url.startsWith("http")) {
                    val error = """{"error":"expected {"url":"http://host:port"}"}""".toByteArray()
                    exchange.responseHeaders.add("Content-Type", "application/json")
                    exchange.sendResponseHeaders(400, error.size.toLong())
                    exchange.responseBody.use { it.write(error) }
                    ""
                } else {
                    pushTarget.url = url
                    """{"ok":true,"url":"$url"}"""
                }
            }
        }
        server.createContext("/hot/exit") { exchange ->
            handle(exchange) {
                thread(name = "hot-exit") {
                    Thread.sleep(100) // let the response flush
                    onExit()
                }
                """{"ok":true}"""
            }
        }
        server.start()
    }

    private fun handle(exchange: HttpExchange, body: () -> String) {
        try {
            val response = body()
            if (response.isEmpty()) return // the handler already responded (e.g. 400)
            val bytes = response.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        } catch (t: Throwable) {
            System.err.println("[hot] control: $t")
            try {
                exchange.sendResponseHeaders(500, 0)
            } catch (_: Throwable) {
            }
            exchange.close()
        }
    }

    companion object {
        /** Starts the control server and writes the handshake file tooling reconnects by. */
        fun start(
            status: () -> String,
            compileNow: () -> HotResult,
            pushTarget: HotPushTarget,
            portFile: File,
            onExit: () -> Unit,
        ): HotControlServer? {
            return try {
                val server = HotControlServer(status, compileNow, pushTarget, onExit)
                portFile.parentFile?.mkdirs()
                portFile.writeText("""{"port":${server.port}}""" + "\n")
                System.err.println("[hot] control on 127.0.0.1:${server.port} (handshake: $portFile)")
                server
            } catch (t: Throwable) {
                System.err.println("[hot] control server failed to start: $t (continuing without it)")
                null
            }
        }
    }
}

/**
 * The mutable push target shared by the watch loop and the control server: the KoDeR
 * application's URL changes between CLI invocations (fresh app processes), and the daemon
 * must be retargetable without losing its warm compiler state.
 */
class HotPushTarget(initialUrl: String?) {
    @Volatile
    var url: String? = initialUrl
}
