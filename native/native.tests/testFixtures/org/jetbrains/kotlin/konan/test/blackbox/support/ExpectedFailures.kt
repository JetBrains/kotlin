/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox.support

import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.CompilationToolException
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.OptimizationMode
import org.jetbrains.kotlin.konan.test.blackbox.support.util.getAbsoluteFile
import org.jetbrains.kotlin.test.TestMetadata
import org.opentest4j.TestAbortedException
import java.io.File

/** The file belongs to the port. It must not change the test data or the results for other targets. */
internal class ExpectedFailures private constructor(private val entries: Collection<Entry>) {
    enum class Action { FAIL, SKIP }

    class Entry(val id: String, val mode: OptimizationMode, val action: Action, val reason: String) {
        val className = id.substringBefore('#')
        val testName = id.substringAfter('#')

        fun skipIfRequested() {
            if (action == Action.SKIP) abort("SKIP")
        }

        fun run(compileOnly: Boolean, block: () -> Unit) {
            skipIfRequested()
            try {
                block()
            } catch (failure: AssertionError) {
                abort("XFAIL", failure)
            } catch (failure: CompilationToolException) {
                abort("XFAIL", failure)
            }
            // A successful compilation does not disprove an expected runtime failure.
            if (compileOnly) abort("Compiled without running")
            throw AssertionError("XPASS $id ${mode.name} ($reason). Remove this entry from the expected failures file.")
        }

        private fun abort(status: String, failure: Throwable? = null): Nothing {
            val message = "$status $id ${mode.name} ($reason)"
            // Some Gradle XML writers omit the reason for an aborted test.
            println(message)
            throw TestAbortedException(message, failure)
        }
    }

    fun forClass(enclosingClass: Class<*>, mode: OptimizationMode): ClassExpectations =
        ClassExpectations(
            enclosingClass,
            entries.filter {
                it.mode == mode && (it.className == enclosingClass.name || it.className.startsWith(enclosingClass.name + '$'))
            },
        )

    companion object {
        fun read(file: File?): ExpectedFailures {
            if (file == null) return ExpectedFailures(emptyList())
            val entries = mutableMapOf<Pair<String, OptimizationMode>, Entry>()
            for ([index, line] in file.readLines().withIndex()) {
                if (line.isBlank() || line.trimStart().startsWith('#')) continue
                fun invalid(detail: String): Nothing = throw IllegalArgumentException("$file:${index + 1} $detail")
                val fields = line.split('\t')
                if (fields.size != 4) invalid("Expected four tab-separated columns (class#test, mode, FAIL or SKIP, reason).")
                val [id, modeName, actionName, reason] = fields
                val className = id.substringBefore('#')
                if (className.split('.').any { it.isBlank() } || className.any { it.isWhitespace() } ||
                    id.substringAfter('#', "").isBlank() || id != id.trim()
                ) {
                    invalid("Expected a JVM class name followed by # and a test name.")
                }
                val mode = OptimizationMode.entries.singleOrNull { it.name == modeName }
                    ?: invalid("Expected DEBUG, OPT or NO, got '$modeName'.")
                val action = Action.entries.singleOrNull { it.name == actionName }
                    ?: invalid("Expected FAIL or SKIP, got '$actionName'.")
                if (reason.isBlank()) invalid("Specify a reason for $id.")
                val key = id to mode
                if (key in entries) invalid("Duplicate entry for $id in $modeName.")
                entries[key] = Entry(id, mode, action, reason)
            }
            return ExpectedFailures(entries.values)
        }
    }
}

/** Resolve generated methods before compiling a group, even if a different method runs first. */
internal class ClassExpectations(private val enclosing: Class<*>, entries: List<ExpectedFailures.Entry>) {
    private val byId = entries.associateBy { it.id }

    operator fun get(testClass: Class<*>, name: String): ExpectedFailures.Entry? =
        if (byId.isEmpty()) null else byId["${testClass.name}#$name"]

    private val byFile by lazy {
        buildMap {
            for (entry in byId.values) {
                val testClass = Class.forName(entry.className, false, enclosing.classLoader)
                val directory = testClass.getAnnotation(TestMetadata::class.java)?.value ?: continue
                val method = testClass.declaredMethods.singleOrNull { it.name == entry.testName } ?: continue
                val file = method.getAnnotation(TestMetadata::class.java)?.value ?: continue
                put(getAbsoluteFile("$directory/$file").normalize(), entry)
            }
        }
    }

    operator fun get(file: File): ExpectedFailures.Entry? = if (byId.isEmpty()) null else byFile[file.absoluteFile.normalize()]
}
