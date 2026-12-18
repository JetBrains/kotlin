/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven

import org.apache.maven.model.Build
import org.apache.maven.model.Model
import org.apache.maven.model.Plugin
import org.apache.maven.project.MavenProject
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals

class KotlinCompilerPluginInferenceTest {

    @Test
    fun `Spring Boot plugin infers the spring and jpa compiler plugins`() {
        val project = mavenProjectWithPlugins("org.springframework.boot:spring-boot-maven-plugin")

        assertEquals(listOf("spring", "jpa"), KotlinCompilerPlugin.inferredPluginNames(project))
    }

    @Test
    fun `no compiler plugin is inferred without the Spring Boot plugin`() {
        val project = mavenProjectWithPlugins(
            "org.jetbrains.kotlin:kotlin-maven-plugin",
            "org.apache.maven.plugins:maven-compiler-plugin",
        )

        assertEquals(emptyList(), KotlinCompilerPlugin.inferredPluginNames(project))
    }

    @Test
    fun `a plugin from another group with the spring-boot-maven-plugin artifact id infers nothing`() {
        val project = mavenProjectWithPlugins("com.example:spring-boot-maven-plugin")

        assertEquals(emptyList(), KotlinCompilerPlugin.inferredPluginNames(project))
    }

    private fun mavenProjectWithPlugins(vararg pluginKeys: String): MavenProject {
        val project = MavenProject(Model())
        project.build = Build().apply {
            plugins = pluginKeys.map { pluginKey ->
                val coordinates = pluginKey.split(':', limit = 2)
                Plugin().apply {
                    groupId = coordinates[0]
                    artifactId = coordinates[1]
                }
            }
        }
        project.model.properties = Properties()
        return project
    }
}
