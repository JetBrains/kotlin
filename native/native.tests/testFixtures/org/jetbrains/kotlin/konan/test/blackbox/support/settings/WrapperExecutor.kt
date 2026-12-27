/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox.support.settings

import org.jetbrains.kotlin.native.executors.ExecuteRequest
import org.jetbrains.kotlin.native.executors.ExecuteResponse
import org.jetbrains.kotlin.native.executors.Executor
import org.jetbrains.kotlin.native.executors.HostExecutor
import org.jetbrains.kotlin.test.TestInfrastructureException
import java.io.File
import java.io.IOException

/** Runs test programs with [wrapper]. Its arguments are the path to the program and the arguments of the program. */
internal class WrapperExecutor(private val wrapper: File) : Executor {
    private val host = HostExecutor()

    init {
        require(wrapper.isFile && wrapper.canExecute()) { "Expected an executable file for -Pkn.executor: '$wrapper'." }
    }

    override fun execute(request: ExecuteRequest): ExecuteResponse = try {
        host.execute(
            request.copy(
                executableAbsolutePath = wrapper.absolutePath,
                args = (listOf(request.executableAbsolutePath) + request.args).toMutableList(),
                workingDirectory = request.workingDirectory ?: File(request.executableAbsolutePath).parentFile,
            )
        )
    } catch (e: IOException) {
        throw TestInfrastructureException("Failed to run test executor '$wrapper'.", e)
    }
}
