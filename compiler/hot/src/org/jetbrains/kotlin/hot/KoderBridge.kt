/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Pushes a green KIR artifact to a running KoDeR instance via its REST control API
 * (`POST /api/reload`, body `{"path": ...}` — the server reads and rebases the artifact,
 * migrating live instances). Failures here never fail the transaction: the compile is still
 * green, only the delivery failed, and the artifact on disk remains for the next push or a
 * manual reload.
 */
class KoderBridge(private val baseUrl: String) {
    fun push(artifact: File): Boolean {
        return try {
            val connection = URL("$baseUrl/api/reload").openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.connectTimeout = 2000
            connection.readTimeout = 5000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use {
                it.write("""{"path":"${artifact.absolutePath.replace("\\", "\\\\").replace("\"", "\\\"")}"}""".toByteArray())
            }
            val body = connection.inputStream.bufferedReader().readText()
            System.err.println("[hot] koder: $body")
            connection.disconnect()
            true
        } catch (t: Throwable) {
            System.err.println("[hot] push to $baseUrl failed: $t")
            false
        }
    }
}
