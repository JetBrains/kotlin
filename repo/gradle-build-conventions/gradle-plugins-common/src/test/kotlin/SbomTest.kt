/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

import org.gradle.api.Project
import org.gradle.kotlin.dsl.getByType
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test
import org.spdx.sbom.gradle.SpdxSbomExtension
import kotlin.test.assertEquals

class SbomTest {

    @Test
    fun `document namespaces are reproducible and distinct`() {
        val namespaces = documentNamespaces("1.0")

        assertEquals(namespaces, documentNamespaces("1.0"))

        val allNamespaces = namespaces + documentNamespaces("2.0")
        assertEquals(allNamespaces.distinct(), allNamespaces)
    }

    private fun documentNamespaces(version: String): List<String> {
        val root = ProjectBuilder.builder().build()
        return listOf("a", "b").flatMap { projectName ->
            val project = ProjectBuilder.builder().withName(projectName).withParent(root).build()
            project.version = version
            listOf("Main", "Js").map { target -> project.documentNamespace(target) }
        }
    }

    private fun Project.documentNamespace(target: String): String {
        configureSbom(target)
        return extensions.getByType<SpdxSbomExtension>().targets.getByName(target).document.namespace.get()
    }
}
