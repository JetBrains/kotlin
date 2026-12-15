/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.ir

import org.gradle.api.Action
import org.gradle.api.DefaultTask
import org.gradle.api.tasks.TaskProvider

class GenericJsEnvironmentConfigurator(subTarget: KotlinJsIrSubTarget) :
    JsEnvironmentConfigurator<DefaultTask>(subTarget) {

    override fun setupRun(compilation: KotlinJsIrCompilation) {
    }

    override fun configureRun(body: Action<DefaultTask>) {
    }

    override fun configureBinaryRun(binary: JsIrBinary): TaskProvider<DefaultTask> {
        throw UnsupportedOperationException("Cannot configure binary run for a generic target")
    }

}
