/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven

import org.jetbrains.kotlin.maven.test.*
import org.junit.jupiter.api.DisplayName
import org.w3c.dom.Document
import org.w3c.dom.Element

@DisplayName("Inferring compiler plugins from adjacent plugins (KT-92496)")
class InferredCompilerPluginsIT : KotlinMavenTestBase() {

    @MavenTest
    @DisplayName("The Spring Boot plugin in the build infers the spring and jpa compiler plugins")
    fun testSpringBootPluginInfersSpringAndJpa(mavenVersion: TestVersions.Maven) {
        testProject("test-spring-boot-inference", mavenVersion) {
            build("test", "-X") {
                assertBuildLogContains("[INFO] Inferred compiler plugins from the Spring Boot plugin: spring, jpa")
                assertPluginApplied("spring")
                assertPluginApplied("jpa")
                assertPluginApplied("all-open")
                assertCompilerArgsContain("-Xplugin=", "kotlin-allopen-compiler-plugin-embeddable")
                assertCompilerArgsContain("-Xplugin=", "kotlin-noarg-compiler-plugin-embeddable")
                assertCompilerArgsContain("plugin:org.jetbrains.kotlin.allopen:preset=spring")
                assertCompilerArgsContain("plugin:org.jetbrains.kotlin.noarg:preset=jpa")
                assertCompilerArgsContain("plugin:org.jetbrains.kotlin.allopen:preset=jpa")
                assertClassFinal("test.MyComponent", isFinal = false)
                assertClassFinal("test.MyEntity", isFinal = false)
                assertClassFinal("test.ClosedClass", isFinal = true)
                assertTestsPassed(4)
            }
        }
    }

    @MavenTest
    @DisplayName("Without the Spring Boot plugin no compiler plugin is inferred")
    fun testNoInferenceWithoutSpringBootPlugin(mavenVersion: TestVersions.Maven) {
        testProject("test-spring-boot-inference", mavenVersion) {
            modifyPomXml { removeSpringBootPlugin() }
            build("compile") {
                assertBuildLogDoesNotContain(
                    "Inferred compiler plugins from the Spring Boot plugin",
                    "Applied plugin: 'spring'",
                    "Applied plugin: 'jpa'",
                    "Applied plugin: 'all-open'",
                )
                assertClassFinal("test.MyComponent", isFinal = true)
                assertClassFinal("test.MyEntity", isFinal = true)
            }
        }
    }

    @MavenTest
    @DisplayName("Explicit DSL configuration is merged with the inferred plugins without duplicates")
    fun testExplicitConfigurationIsMergedWithInferredPlugins(mavenVersion: TestVersions.Maven) {
        testProject("test-spring-boot-inference", mavenVersion) {
            modifyPomXml {
                findKotlinPlugin().getOrCreateChild("configuration").appendXmlFragment("<spring/><jpa/>")
            }
            build("compile", "-X") {
                assertPluginApplied("spring")
                assertPluginApplied("jpa")
                assertPluginApplied("all-open")
                // Inferred plugins must not duplicate the explicitly configured ones: passing the same
                // preset option twice fails the build with "Multiple values are not allowed"
                assertBuildLogLineCount("[INFO] Applied plugin: 'spring'", 1)
                assertBuildLogLineCount("[INFO] Applied plugin: 'jpa'", 1)
                assertBuildLogLineCount("[INFO] Applied plugin: 'all-open'", 1)
                assertClassFinal("test.MyComponent", isFinal = false)
            }
        }
    }
}

/**
 * Removes the `spring-boot-maven-plugin` declaration from the `<build><plugins>` section of pom.xml.
 */
private fun Document.removeSpringBootPlugin() {
    val plugins = getElementsByTagName("plugin")
    for (i in 0 until plugins.length) {
        val plugin = plugins.item(i) as Element
        val artifactId = plugin.getElementsByTagName("artifactId").item(0)?.textContent
        if (artifactId == "spring-boot-maven-plugin") {
            plugin.parentNode.removeChild(plugin)
            return
        }
    }
    error("spring-boot-maven-plugin not found in pom.xml")
}
