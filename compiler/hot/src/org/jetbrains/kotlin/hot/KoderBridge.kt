/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors to the Kotlin Programming Language.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt.
 */

package org.jetbrains.kotlin.hot

import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The outcome of pushing a green KIR artifact to a running KoDeR instance:
 * [pushMs] is the wall time of the HTTP push (the application applies the reload
 * as part of the same request), and [reloadMs]/[functionsSwapped]/[classesReshaped]/
 * [instancesMigrated] are parsed from the reload report the application returns —
 * the pieces a build tool needs to log the compile, the reload and the total
 * round trip of one hot reload transaction.
 */
class PushOutcome(
    val ok: Boolean,
    val pushMs: Long,
    val reloadMs: Long? = null,
    val functionsSwapped: Int? = null,
    val classesReshaped: Int? = null,
    val instancesMigrated: Int? = null,
) {
    /** JSON fragment (no braces) for the daemon status document; "" when the push failed. */
    fun toJsonFragment(): String {
        if (!ok) return ""
        return buildString {
            append("\"pushMs\":").append(pushMs)
            if (reloadMs != null) append(",\"reloadMs\":").append(reloadMs)
            if (functionsSwapped != null) append(",\"swapped\":").append(functionsSwapped)
            if (classesReshaped != null) append(",\"reshaped\":").append(classesReshaped)
            if (instancesMigrated != null) append(",\"migrated\":").append(instancesMigrated)
        }
    }
}

/**
 * Pushes a green KIR artifact to a running KoDeR instance via its REST control API
 * (`POST /api/reload`, body `{"path": ...}` — the server reads and rebases the artifact,
 * migrating live instances) and captures the reload report the instance returns.
 * Failures never fail the transaction: the compile is still green, only the delivery
 * failed, and the artifact on disk remains for the next push or a manual reload.
 */
class KoderBridge(private val baseUrl: String) {
    fun push(artifact: File): PushOutcome {
        return try {
            val started = System.currentTimeMillis()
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
            connection.disconnect()
            System.err.println("[hot] koder: $body")
            PushOutcome(
                ok = true,
                pushMs = System.currentTimeMillis() - started,
                reloadMs = longField(body, "durationMs"),
                functionsSwapped = longField(body, "functionsSwapped")?.toInt(),
                classesReshaped = longField(body, "classesReshaped")?.toInt(),
                instancesMigrated = longField(body, "instancesMigrated")?.toInt(),
            )
        } catch (t: Throwable) {
            System.err.println("[hot] push to $baseUrl failed: $t")
            PushOutcome(ok = false, pushMs = 0)
        }
    }

    /** Extracts a numeric field from the flat reload report JSON (never throws). */
    private fun longField(body: String, name: String): Long? =
        Regex("\"$name\":(-?\\d+)").find(body)?.groupValues?.get(1)?.toLongOrNull()
}
