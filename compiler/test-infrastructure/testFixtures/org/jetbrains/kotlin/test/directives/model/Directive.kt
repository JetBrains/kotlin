/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.directives.model

import org.jetbrains.kotlin.test.testInfraError
import org.jetbrains.kotlin.test.util.joinToArrayString

// --------------------------- Directive declaration ---------------------------

enum class DirectiveApplicability(
    val forGlobal: Boolean = false,
    val forModule: Boolean = false,
    val forFile: Boolean = false
) {
    Any(forGlobal = true, forModule = true, forFile = true),
    Global(forGlobal = true, forModule = true),
    Module(forModule = true),
    File(forFile = true)
}

/**
 * What a directive does for the test as a whole, which the test infrastructure takes into account regardless of the
 * directive's own semantics: for example, a grouping test isolator keeps a test with a [Dump] directive out of a batch.
 */
enum class DirectiveTrait {
    /** The directive makes a handler dump the test and compare the dump with the file expected next to its test data. */
    Dump,
}

sealed class Directive(
    val name: String,
    val description: String,
    val applicability: DirectiveApplicability,
    val traits: Set<DirectiveTrait>,
) {
    override fun toString(): String {
        return name
    }
}

class SimpleDirective(
    name: String,
    description: String,
    applicability: DirectiveApplicability,
    traits: Set<DirectiveTrait> = emptySet(),
) : Directive(name, description, applicability, traits)

class StringDirective(
    name: String,
    description: String,
    applicability: DirectiveApplicability,
    val multiLine: Boolean,
    traits: Set<DirectiveTrait> = emptySet(),
) : Directive(name, description, applicability, traits)

class ValueDirective<T : Any>(
    name: String,
    description: String,
    applicability: DirectiveApplicability,
    val parser: (String) -> T?,
    val splitValuesOnSpaces: Boolean,
    traits: Set<DirectiveTrait> = emptySet(),
) : Directive(name, description, applicability, traits)

// --------------------------- Registered directive ---------------------------

abstract class RegisteredDirectives : Iterable<Directive> {
    companion object {
        // Made lazy to break a class initialization cycle (similar to KT-82886)
        val Empty by lazy { RegisteredDirectivesImpl(emptyList(), emptyMap(), emptyMap()) }
    }

    abstract operator fun contains(directive: Directive): Boolean
    abstract operator fun get(directive: StringDirective): List<String>
    abstract operator fun <T : Any> get(directive: ValueDirective<T>): List<T>

    abstract fun isEmpty(): Boolean
}

class RegisteredDirectivesImpl(
    private val simpleDirectives: List<SimpleDirective>,
    private val stringDirectives: Map<StringDirective, List<String>>,
    private val valueDirectives: Map<ValueDirective<*>, List<Any>>
) : RegisteredDirectives() {
    override operator fun contains(directive: Directive): Boolean {
        return when (directive) {
            is SimpleDirective -> directive in simpleDirectives
            is StringDirective -> directive in stringDirectives
            is ValueDirective<*> -> directive in valueDirectives
        }
    }

    override operator fun get(directive: StringDirective): List<String> {
        return stringDirectives[directive] ?: emptyList()
    }

    override fun <T : Any> get(directive: ValueDirective<T>): List<T> {
        @Suppress("UNCHECKED_CAST")
        return valueDirectives[directive] as List<T>? ?: emptyList()
    }

    override fun isEmpty(): Boolean {
        return simpleDirectives.isEmpty() && stringDirectives.isEmpty() && valueDirectives.isEmpty()
    }

    override fun toString(): String {
        return buildString {
            simpleDirectives.forEach { appendLine("  $it") }
            stringDirectives.forEach { [d, v] -> appendLine("  $d: ${v.joinToArrayString()}") }
            valueDirectives.forEach { [d, v] -> appendLine("  $d: ${v.joinToArrayString()}") }
        }
    }

    @OptIn(ExperimentalStdlibApi::class)
    override fun iterator(): Iterator<Directive> {
        return buildList {
            addAll(simpleDirectives)
            addAll(stringDirectives.keys)
            addAll(valueDirectives.keys)
        }.iterator()
    }
}

class ComposedRegisteredDirectives private constructor(
    private val containers: List<RegisteredDirectives>
) : RegisteredDirectives() {
    companion object {
        operator fun invoke(containers: Iterable<RegisteredDirectives>): RegisteredDirectives {
            val notEmptyContainers = containers.filterNot { it.isEmpty() }
            return when (notEmptyContainers.size) {
                0 -> Empty
                1 -> notEmptyContainers.single()
                else -> ComposedRegisteredDirectives(notEmptyContainers)
            }
        }

        operator fun invoke(vararg containers: RegisteredDirectives): RegisteredDirectives = invoke(containers.asIterable())
    }

    override fun contains(directive: Directive): Boolean {
        return containers.any { directive in it }
    }

    override fun get(directive: StringDirective): List<String> {
        return containers.flatMap { it[directive] }
    }

    override fun <T : Any> get(directive: ValueDirective<T>): List<T> {
        return containers.flatMap { it[directive] }
    }

    override fun isEmpty(): Boolean {
        return containers.all { it.isEmpty() }
    }

    override fun iterator(): Iterator<Directive> {
        return containers.flatten().iterator()
    }
}

// --------------------------- Utils ---------------------------

fun RegisteredDirectives.suppressIf(suppressionDirective: Directive, filter: (Throwable) -> Boolean, action: () -> Unit) {
    val hasSuppressionDirective = suppressionDirective in this
    var exception: Throwable? = null
    try {
        action()
    } catch (e: Throwable) {
        exception = e
    }

    if (exception != null) {
        if (!filter(exception) || !hasSuppressionDirective) {
            throw exception
        }

        return
    } else if (hasSuppressionDirective) {
        throw AssertionError("'${suppressionDirective.name}' directive present but no exception thrown. Please remove directive")
    }
}

fun RegisteredDirectives.singleValue(directive: StringDirective): String {
    return singleOrZeroValue(directive) ?: testInfraError("No values passed to $directive")
}

fun RegisteredDirectives.singleOrZeroValue(directive: StringDirective): String? {
    val values = this[directive]
    return when (values.size) {
        0 -> null
        1 -> values.single()
        else -> testInfraError("Too many values passed to $directive")
    }
}

fun RegisteredDirectives.notEmptyValues(directive: StringDirective): List<String> = this[directive].ifEmpty {
    testInfraError("No values passed to $directive")
}

fun <T : Any> RegisteredDirectives.singleValue(directive: ValueDirective<T>): T {
    return singleOrZeroValue(directive) ?: testInfraError("No values passed to $directive")
}

fun <T : Any> RegisteredDirectives.singleOrZeroValue(directive: ValueDirective<T>): T? {
    val values = this[directive].distinct()
    return when (values.size) {
        0 -> null
        1 -> values.single()
        else -> testInfraError("Too many values passed to $directive: ${values.joinToArrayString()}")
    }
}

fun <T : Any> RegisteredDirectives.notEmptyValues(directive: ValueDirective<T>): List<T> = this[directive].ifEmpty {
    testInfraError("No values passed to $directive")
}
