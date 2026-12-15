/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven

import org.apache.maven.model.Dependency
import org.apache.maven.model.Model
import org.apache.maven.model.Plugin
import org.apache.maven.project.MavenProject
import org.codehaus.plexus.util.xml.Xpp3Dom
import kotlin.test.*

class KotlinLifecycleParticipantPowerAssertTest {

    private val kotlinGroupId = "org.jetbrains.kotlin"
    private val runtimeArtifactId = "kotlin-power-assert-runtime"
    private val jvmRuntimeArtifactId = "kotlin-power-assert-runtime-jvm"

    // -------------------------------------------------------------------------
    // isPowerAssertEnabled
    // -------------------------------------------------------------------------

    @Test
    fun `isPowerAssertEnabled - true via legacy compilerPlugins list`() {
        val config = config(node("compilerPlugins", node("plugin", "power-assert")))
        assertTrue(KotlinLifecycleParticipant.isPowerAssertEnabled(config))
    }

    @Test
    fun `isPowerAssertEnabled - true via powerAssert DSL tag`() {
        val config = config(node("powerAssert"))
        assertTrue(KotlinLifecycleParticipant.isPowerAssertEnabled(config))
    }

    @Test
    fun `isPowerAssertEnabled - false when another plugin is configured`() {
        val config = config(node("compilerPlugins", node("plugin", "all-open")))
        assertFalse(KotlinLifecycleParticipant.isPowerAssertEnabled(config))
    }

    @Test
    fun `isPowerAssertEnabled - false when no configuration`() {
        assertFalse(KotlinLifecycleParticipant.isPowerAssertEnabled(null))
        assertFalse(KotlinLifecycleParticipant.isPowerAssertEnabled(Xpp3Dom("configuration")))
    }

    // -------------------------------------------------------------------------
    // isAddRuntimeDependencyEnabled
    // -------------------------------------------------------------------------

    @Test
    fun `isAddRuntimeDependencyEnabled - true when powerAssert tag has no flag`() {
        val config = config(node("powerAssert", node("functions", node("function", "kotlin.assert"))))
        assertTrue(KotlinLifecycleParticipant.isAddRuntimeDependencyEnabled(config))
    }

    @Test
    fun `isAddRuntimeDependencyEnabled - true when flag element is empty`() {
        val config = config(node("powerAssert", node("addRuntimeDependency")))
        assertTrue(KotlinLifecycleParticipant.isAddRuntimeDependencyEnabled(config))
    }

    @Test
    fun `isAddRuntimeDependencyEnabled - true when flag value is blank`() {
        val config = config(node("powerAssert", node("addRuntimeDependency", "   ")))
        assertTrue(KotlinLifecycleParticipant.isAddRuntimeDependencyEnabled(config))
    }

    @Test
    fun `isAddRuntimeDependencyEnabled - true when flag is true`() {
        val config = config(node("powerAssert", node("addRuntimeDependency", "true")))
        assertTrue(KotlinLifecycleParticipant.isAddRuntimeDependencyEnabled(config))
    }

    @Test
    fun `isAddRuntimeDependencyEnabled - false when flag is false`() {
        val config = config(node("powerAssert", node("addRuntimeDependency", "false")))
        assertFalse(KotlinLifecycleParticipant.isAddRuntimeDependencyEnabled(config))
    }

    @Test
    fun `isAddRuntimeDependencyEnabled - true when no configuration`() {
        assertTrue(KotlinLifecycleParticipant.isAddRuntimeDependencyEnabled(null))
        assertTrue(KotlinLifecycleParticipant.isAddRuntimeDependencyEnabled(config(node("allOpen"))))
    }

    // -------------------------------------------------------------------------
    // declarePowerAssertRuntimeDependency
    // -------------------------------------------------------------------------

    @Test
    fun `declarePowerAssertRuntimeDependency - injects runtime for DSL-enabled plugin`() {
        val project = emptyProject()
        val plugin = kotlinPlugin(config(node("powerAssert", node("functions", node("function", "kotlin.assert")))))

        KotlinLifecycleParticipant().declarePowerAssertRuntimeDependency(project, plugin)

        val runtime = project.singleDependency()
        assertEquals(kotlinGroupId, runtime.groupId)
        assertEquals(jvmRuntimeArtifactId, runtime.artifactId)
        assertEquals("2.5.255-SNAPSHOT", runtime.version)
        assertEquals("test", runtime.scope)
    }

    @Test
    fun `declarePowerAssertRuntimeDependency - injects runtime for legacy compilerPlugins syntax`() {
        val project = emptyProject()
        val plugin = kotlinPlugin(config(node("compilerPlugins", node("plugin", "power-assert"))))

        KotlinLifecycleParticipant().declarePowerAssertRuntimeDependency(project, plugin)

        assertEquals(jvmRuntimeArtifactId, project.singleDependency().artifactId)
    }

    @Test
    fun `declarePowerAssertRuntimeDependency - skips when addRuntimeDependency is false`() {
        val project = emptyProject()
        val plugin = kotlinPlugin(config(node("powerAssert", node("addRuntimeDependency", "false"))))

        KotlinLifecycleParticipant().declarePowerAssertRuntimeDependency(project, plugin)

        assertTrue(project.dependencies.isEmpty())
    }

    @Test
    fun `declarePowerAssertRuntimeDependency - skips when power-assert is not enabled`() {
        val project = emptyProject()
        val plugin = kotlinPlugin(config(node("allOpen", node("annotations", node("annotation", "test.AllOpen")))))

        KotlinLifecycleParticipant().declarePowerAssertRuntimeDependency(project, plugin)

        assertTrue(project.dependencies.isEmpty())
    }

    @Test
    fun `declarePowerAssertRuntimeDependency - skips when runtime already declared in test scope via common artifact`() {
        val project = emptyProject()
        project.dependencies.add(dependency(runtimeArtifactId, "1.9.0", "test"))
        val plugin = kotlinPlugin(config(node("powerAssert")))

        KotlinLifecycleParticipant().declarePowerAssertRuntimeDependency(project, plugin)

        assertEquals(1, project.dependencies.size)
        // The user's explicit test-scoped declaration must win, whatever its version
        assertEquals("1.9.0", project.singleDependency().version)
        assertEquals("test", project.singleDependency().scope)
    }

    @Test
    fun `declarePowerAssertRuntimeDependency - skips when runtime already declared in test scope via JVM artifact`() {
        val project = emptyProject()
        project.dependencies.add(dependency(jvmRuntimeArtifactId, "1.9.0", "test"))
        val plugin = kotlinPlugin(config(node("powerAssert")))

        KotlinLifecycleParticipant().declarePowerAssertRuntimeDependency(project, plugin)

        assertEquals(1, project.dependencies.size)
        // The user's explicit test-scoped declaration must win, whatever its version
        assertEquals("1.9.0", project.singleDependency().version)
        assertEquals("test", project.singleDependency().scope)
    }

    @Test
    fun `declarePowerAssertRuntimeDependency - replaces runtime declared in compile scope`() {
        val project = emptyProject()
        project.dependencies.add(dependency(jvmRuntimeArtifactId, "1.9.0", "compile"))
        val plugin = kotlinPlugin(config(node("powerAssert")))

        KotlinLifecycleParticipant().declarePowerAssertRuntimeDependency(project, plugin)

        val runtime = project.singleDependency()
        assertEquals(jvmRuntimeArtifactId, runtime.artifactId)
        assertEquals("2.5.255-SNAPSHOT", runtime.version)
        assertEquals("test", runtime.scope)
    }

    @Test
    fun `declarePowerAssertRuntimeDependency - replaces runtime declared without scope`() {
        val project = emptyProject()
        project.dependencies.add(dependency(jvmRuntimeArtifactId, "1.9.0", "compile").apply { scope = null })
        val plugin = kotlinPlugin(config(node("powerAssert")))

        KotlinLifecycleParticipant().declarePowerAssertRuntimeDependency(project, plugin)

        val runtime = project.singleDependency()
        assertEquals(jvmRuntimeArtifactId, runtime.artifactId)
        assertEquals("2.5.255-SNAPSHOT", runtime.version)
        assertEquals("test", runtime.scope)
    }

    @Test
    fun `declarePowerAssertRuntimeDependency - replaces common artifact declared outside test scope with JVM runtime`() {
        val project = emptyProject()
        project.dependencies.add(dependency(runtimeArtifactId, "1.9.0", "compile"))
        val plugin = kotlinPlugin(config(node("powerAssert")))

        KotlinLifecycleParticipant().declarePowerAssertRuntimeDependency(project, plugin)

        val runtime = project.singleDependency()
        assertEquals(jvmRuntimeArtifactId, runtime.artifactId)
        assertEquals("2.5.255-SNAPSHOT", runtime.version)
        assertEquals("test", runtime.scope)
    }

    @Test
    fun `declarePowerAssertRuntimeDependency - removes non-test declarations even when a test declaration exists`() {
        val project = emptyProject()
        project.dependencies.add(dependency(runtimeArtifactId, "1.9.0", "compile"))
        project.dependencies.add(dependency(jvmRuntimeArtifactId, "1.8.0", "test"))
        val plugin = kotlinPlugin(config(node("powerAssert")))

        KotlinLifecycleParticipant().declarePowerAssertRuntimeDependency(project, plugin)

        val runtime = project.singleDependency()
        // The compile-scoped declaration is removed; the user's test-scoped declaration wins
        assertEquals(jvmRuntimeArtifactId, runtime.artifactId)
        assertEquals("1.8.0", runtime.version)
        assertEquals("test", runtime.scope)
    }

    @Test
    fun `declarePowerAssertRuntimeDependency - keeps user declaration untouched when addRuntimeDependency is false`() {
        val project = emptyProject()
        project.dependencies.add(dependency(jvmRuntimeArtifactId, "1.9.0", "compile"))
        val plugin = kotlinPlugin(config(node("powerAssert", node("addRuntimeDependency", "false"))))

        KotlinLifecycleParticipant().declarePowerAssertRuntimeDependency(project, plugin)

        // With the injection disabled the user manages the runtime manually; nothing is removed or added
        assertEquals(1, project.dependencies.size)
        assertEquals("1.9.0", project.singleDependency().version)
        assertEquals("compile", project.singleDependency().scope)
    }

    // -------------------------------------------------------------------------
    // Helper builders
    // -------------------------------------------------------------------------

    private fun emptyProject(): MavenProject = MavenProject(Model())

    private fun MavenProject.singleDependency(): Dependency =
        dependencies.singleOrNull() ?: error("Expected exactly one dependency, got: $dependencies")

    private fun dependency(artifactId: String, version: String, scope: String): Dependency = Dependency().apply {
        groupId = kotlinGroupId
        this.artifactId = artifactId
        this.version = version
        this.scope = scope
    }

    private fun kotlinPlugin(configuration: Xpp3Dom?): Plugin = Plugin().apply {
        groupId = kotlinGroupId
        artifactId = "kotlin-maven-plugin"
        version = "2.5.255-SNAPSHOT"
        this.configuration = configuration
    }

    private fun config(vararg children: Xpp3Dom): Xpp3Dom {
        val config = Xpp3Dom("configuration")
        children.forEach(config::addChild)
        return config
    }

    private fun node(name: String, value: String? = null, children: List<Xpp3Dom> = emptyList()): Xpp3Dom {
        val dom = Xpp3Dom(name)
        if (value != null) dom.value = value
        children.forEach(dom::addChild)
        return dom
    }

    private fun node(name: String, child: Xpp3Dom): Xpp3Dom = node(name, null, listOf(child))
}
