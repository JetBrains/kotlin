/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target.generator

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import java.nio.file.Path
import kotlin.io.path.readText

/**
 * Reads `kotlin-native-targets.yaml`.
 *
 * The parser is strict: an unknown key, a value that is not a string, or a reference to an unknown target fails with a message
 * that names the place in the file. A mistake in the file must break generation, not produce a table that differs silently.
 */
object NativeTargetsParser {
    private const val GROUP_PREFIX = "@"

    fun parse(file: Path): NativeTargets = parse(file.readText(), file.toString())

    fun parse(text: String, fileName: String = "kotlin-native-targets.yaml"): NativeTargets {
        val root = ObjectMapper(YAMLFactory()).readTree(text)
            ?: throw NativeTargetsFormatException("$fileName is empty")
        return Reader(fileName).read(root)
    }

    private class Reader(private val fileName: String) {
        fun read(root: JsonNode): NativeTargets {
            root.requireKeys(path = "", required = setOf("targets", "groups", "hosts"))

            val targets = root.requireObject("targets").properties().map { [name, node] -> readTarget(name, node) }
            val targetsByName = targets.associateBy { it.name }
            if (targetsByName.size != targets.size) fail("targets", "a target is listed twice")

            val groups = root.requireObject("groups").properties().associate { [name, node] ->
                name to node.requireStringList("groups.$name").map { targetName -> targetsByName.require("groups.$name", targetName) }
            }

            val hosts = root.requireObject("hosts").properties().map { [name, node] -> readHost(name, node, targetsByName, groups) }
            return NativeTargets(targets, hosts)
        }

        private fun readTarget(name: String, node: JsonNode): NativeTarget {
            val path = "targets.$name"
            node.requireKeys(path, required = setOf("family", "architecture", "tests"), optional = setOf("deprecation"))
            return NativeTarget(
                name = name,
                family = node.requireString(path, "family").uppercase(),
                architecture = node.requireString(path, "architecture").uppercase(),
                tests = node.requireEnum<TestKind>(path, "tests"),
                deprecation = if (node.has("deprecation")) node.requireEnum<DeprecationLevel>(path, "deprecation") else null,
            )
        }

        private fun readHost(
            name: String,
            node: JsonNode,
            targetsByName: Map<String, NativeTarget>,
            groups: Map<String, List<NativeTarget>>,
        ): NativeHost {
            val path = "hosts.$name"
            node.requireKeys(path, required = setOf("os", "architecture", "links"))
            val hostTarget = targetsByName.require(path, name)

            val linkableTargets = LinkedHashSet<NativeTarget>()
            for (entry in node.get("links").requireStringList("$path.links")) {
                if (entry.startsWith(GROUP_PREFIX)) {
                    val groupName = entry.removePrefix(GROUP_PREFIX)
                    linkableTargets += groups[groupName] ?: fail("$path.links", "unknown group '$entry'")
                } else {
                    linkableTargets += targetsByName.require("$path.links", entry)
                }
            }
            if (hostTarget !in linkableTargets) fail("$path.links", "a host must link its own target '$name'")

            return NativeHost(
                target = hostTarget,
                os = node.requireString(path, "os"),
                architecture = node.requireString(path, "architecture"),
                linkableTargets = linkableTargets.toList(),
            )
        }

        private fun JsonNode.requireKeys(path: String, required: Set<String>, optional: Set<String> = emptySet()) {
            if (!isObject) fail(path, "expected a mapping")
            val keys = properties().map { it.key }.toSet()
            (required - keys).firstOrNull()?.let { fail(path, "missing key '$it'") }
            (keys - required - optional).firstOrNull()?.let { fail(path, "unknown key '$it'") }
        }

        private fun JsonNode.requireObject(key: String): JsonNode =
            get(key)?.takeIf { it.isObject } ?: fail(key, "expected a mapping")

        private fun JsonNode.requireString(path: String, key: String): String =
            get(key)?.takeIf { it.isTextual }?.textValue() ?: fail("$path.$key", "expected a string, found '${get(key)}'")

        private fun JsonNode.requireStringList(path: String): List<String> {
            if (!isArray) fail(path, "expected a list")
            return map { item -> item.takeIf { it.isTextual }?.textValue() ?: fail(path, "expected a string, found '$item'") }
        }

        private inline fun <reified E : Enum<E>> JsonNode.requireEnum(path: String, key: String): E {
            val value = requireString(path, key)
            return enumValues<E>().firstOrNull { it.name.equals(value, ignoreCase = true) }
                ?: fail("$path.$key", "expected one of ${enumValues<E>().joinToString { it.name.lowercase() }}, found '$value'")
        }

        private fun Map<String, NativeTarget>.require(path: String, name: String): NativeTarget =
            get(name) ?: fail(path, "unknown target '$name'")

        private fun fail(path: String, message: String): Nothing =
            throw NativeTargetsFormatException("$fileName: ${path.ifEmpty { "<root>" }}: $message")
    }
}

class NativeTargetsFormatException(message: String) : IllegalArgumentException(message)
