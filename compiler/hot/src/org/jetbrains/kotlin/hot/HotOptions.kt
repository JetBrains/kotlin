/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import java.io.File

/**
 * Daemon-specific options of the hot compiler, passed on the command line interleaved with regular
 * compiler arguments. Every argument with the `--hot-` prefix is consumed by the daemon itself and
 * is not forwarded to [org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments] parsing;
 * everything else is a normal `kotlinc` argument.
 *
 * @property koderUrl base URL of a running KoDeR instance to push green artifacts to
 *   (e.g. `http://localhost:8090`); absent means "compile only, do not push"
 * @property statusFile file to overwrite with a small JSON status document after every
 *   transaction, so tooling can poll the daemon without scraping logs
 * @property controlFile file the daemon writes its control-port handshake into
 *   (`{"port":..,"pid":..}`) once its HTTP control surface ([HotControlServer]) is up;
 *   lets tooling retarget pushes, trigger compiles and stop the daemon over HTTP
 * @property debounceMs quiet period that must pass after a source change before a recompile
 *   transaction starts (editors save in bursts; this coalesces them into one compile)
 * @property pollMs source-watching poll interval
 * @property once compile exactly once (cold start) and exit; used by scripts and tests
 * @property projectFile the multi-unit project descriptor (`--hot-project=<file>`);
 *   present = the daemon runs in multi-unit mode ([HotProjectSession])
 * @property workDir where multi-unit outputs (per-unit class directories) live
 * @property host address the control server binds; default `127.0.0.1` (loopback only)
 */
data class HotOptions(
    val koderUrl: String?,
    val statusFile: File?,
    val controlFile: File?,
    val debounceMs: Long,
    val pollMs: Long,
    val once: Boolean,
    /** The multi-unit project descriptor (`--hot-project=<file>`); single-unit mode leaves it null. */
    val projectFile: File?,
    /** Work directory for multi-unit outputs (`--hot-work=<dir>`); defaults next to the descriptor. */
    val workDir: File?,
    /** Address the control server binds (`--hot-host=<addr>`); default `127.0.0.1`. */
    val host: String?,
) {
    companion object {
        const val ARGUMENT_PREFIX = "--hot-"

        /**
         * Splits raw command-line arguments into daemon options and compiler arguments.
         * Unknown `--hot-*` arguments are a hard error: a typo like `--hot-debounce` silently
         * disabling watching is worse than refusing to start.
         */
        fun parse(args: Array<String>): Pair<HotOptions, List<String>> {
            var koderUrl: String? = null
            var statusFile: File? = null
            var controlFile: File? = null
            var debounceMs = 250L
            var pollMs = 100L
            var once = false
            var projectFile: File? = null
            var workDir: File? = null
            var host: String? = null
            val compilerArgs = mutableListOf<String>()

            for (arg in args) {
                if (!arg.startsWith(ARGUMENT_PREFIX)) {
                    compilerArgs.add(arg)
                    continue
                }
                val value = arg.removePrefix(ARGUMENT_PREFIX)
                val name = value.substringBefore('=')
                val option = value.substringAfter('=', "")
                when (name) {
                    "koder" -> koderUrl = option   // pre-rename spelling, kept for older callers
                    "kodee" -> koderUrl = option
                    "status" -> statusFile = File(option)
                    "control" -> controlFile = File(option)
                    "debounce" -> debounceMs = option.toLongOrNull() ?: error("Invalid $arg")
                    "poll" -> pollMs = option.toLongOrNull() ?: error("Invalid $arg")
                    "once" -> once = true
                    "project" -> projectFile = File(option)
                    "work" -> workDir = File(option)
                    "host" -> host = option
                    else -> error("Unknown hot compiler argument: $arg")
                }
            }
            return HotOptions(
                koderUrl, statusFile, controlFile, debounceMs, pollMs, once, projectFile, workDir, host,
            ) to compilerArgs
        }
    }
}

/**
 * Result of one hot compilation transaction.
 *
 * A transaction either commits (the previous green state is replaced by the new one) or is
 * discarded wholesale (the resident state was only read, never mutated, so "rollback" is simply
 * dropping the new trees). On [HotState.RED] the daemon keeps serving and pushing nothing: the
 * running KoDeR application continues on the last green artifact.
 */
enum class HotState { COLD, GREEN, RED }

data class HotResult(
    val state: HotState,
    val generation: Int,
    val durationMs: Long,
    val artifact: File?,
    val errors: Int,
) {
    val isGreen: Boolean get() = state == HotState.GREEN

    /**
     * The transaction as a JSON status document. [push] carries the artifact
     * delivery when the transaction was green and a KoDeR application was
     * targeted: its `pushMs` plus this result's `durationMs` are the full
     * round trip from source change to live (watch debounce excluded — the
     * daemon cannot timestamp the save itself).
     */
    fun toJson(push: PushOutcome? = null): String = buildString {
        append("{\"generation\":").append(generation)
        append(",\"state\":\"").append(state.name).append('"')
        append(",\"ms\":").append(durationMs)
        append(",\"errors\":").append(errors)
        append(",\"pushed\":").append(push?.ok == true)
        if (push != null) {
            // NB: the fragment is empty when the push failed — skip it entirely,
            // an unconditional comma here produced a malformed status document
            // ("pushed":false,,"artifact") that no client could parse.
            val fragment = push.toJsonFragment()
            if (fragment.isNotEmpty()) {
                append(",").append(fragment)
                if (push.reloadMs != null) {
                    append(",\"roundTripMs\":").append(durationMs + push.pushMs)
                }
            }
        }
        artifact?.let { append(",\"artifact\":\"").append(escape(it.absolutePath)).append('"') }
        append('}')
    }

    private fun escape(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
}
