/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.newInstance
import org.gradle.process.CommandLineArgumentProvider

abstract class ConditionalSystemPropertyProvider : CommandLineArgumentProvider {

    @get:Input
    abstract val value: Property<String>

    @get:Input
    abstract val property: Property<String>

    @get:Input
    abstract val condition: Property<Boolean>

    override fun asArguments(): Iterable<String> =
        if (condition.get()) listOf("-D${property.get()}=${value.get()}")
        else emptyList()
}

fun Test.addConditionalStringSystemProperty(value: String, property: String, condition: Provider<Boolean>) {
    val conditionalProvider = project.objects.newInstance<ConditionalSystemPropertyProvider>()
    conditionalProvider.value.set(value)
    conditionalProvider.property.set(property)
    conditionalProvider.condition.set(condition)
    jvmArgumentProviders.add(conditionalProvider)
}
